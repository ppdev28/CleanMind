package com.example.cleannotes.sync

import androidx.room.withTransaction
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.model.creationTimestamp
import com.example.cleannotes.study.StudyDao
import com.example.cleannotes.study.StudyNoteLinkEntity
import com.example.cleannotes.study.StudyNotebookEntity
import com.example.cleannotes.study.StudyNotebookWithTopics
import com.example.cleannotes.study.StudyStatus
import com.example.cleannotes.study.StudySyncRevision
import com.example.cleannotes.study.StudyTopicEntity
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject

@Serializable
internal data class StudySyncTopic(
    val id: String,
    val title: String,
    val status: String,
    val noteIds: List<Int>,
)

@Serializable
internal data class StudySyncContents(
    val name: String,
    val description: String,
    val topics: List<StudySyncTopic>,
) {
    fun fingerprint() = SyncEngine.hash(Json.encodeToString(this))
}

@Serializable
internal data class StudySyncRecord(
    val id: String,
    val revision: Long,
    val updatedAt: String,
    val name: String,
    val description: String,
    val topics: List<StudySyncTopic>,
) {
    fun contents() = StudySyncContents(name, description, topics.map { it.copy(noteIds = it.noteIds.sorted()) })
}

@Serializable
internal data class StudySyncChange(
    val id: String,
    val baseRevision: Long,
    val notebook: StudySyncContents? = null,
    val deleted: Boolean = false,
)

@Serializable
internal data class StudySyncRequest(val changes: List<StudySyncChange>, val protocol: Int = 1)

@Serializable
internal data class StudySyncResponse(val notebooks: List<StudySyncRecord>, val conflicts: Int)

internal val StudySyncJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

internal class StudySync(
    private val database: NoteDatabase,
    private val scope: String,
    bindings: JSONObject,
) {
    private val dao = database.studyDao
    private val json = StudySyncJson
    private val noteIdentities = bindings.keys().asSequence().mapNotNull { localId ->
        val binding = bindings.getJSONObject(localId)
        val serverId = binding.optInt("serverId")
        if (serverId <= 0 || !binding.has("createdAt")) null
        else (localId.toInt() to binding.getLong("createdAt")) to serverId
    }.toMap()

    private fun serverId(link: StudyNoteLinkEntity): Int? =
        link.serverId?.takeIf { link.serverScope == scope }
            ?: noteIdentities[link.noteId to link.createdAt]

    private fun contents(book: StudyNotebookWithTopics) = StudySyncContents(
        book.notebook.name,
        book.notebook.objective,
        book.topics.sortedWith(compareBy({ it.topic.position }, { it.topic.id })).map { (topic, links) ->
            StudySyncTopic(
                topic.syncId ?: topic.id,
                topic.title,
                topic.status.name.lowercase(Locale.ROOT),
                links.mapNotNull(::serverId).distinct().sorted(),
            )
        },
    )

    suspend fun exchange(request: (ByteArray) -> ByteArray, canApply: () -> Boolean): Int {
        val (local, revisions) = database.withTransaction {
            dao.syncNotebooks().associateBy { it.notebook.id } to
                dao.syncRevisions(scope).associateBy { it.notebookId }
        }
        val outgoing = local.mapValues { (_, book) -> contents(book) }
        val changes = buildList {
            for ((id, book) in outgoing) {
                val revision = revisions[id]
                if (revision?.fingerprint != book.fingerprint()) {
                    add(StudySyncChange(id, revision?.revision ?: 0, notebook = book))
                }
            }
            for ((id, revision) in revisions) {
                if (id !in local) add(StudySyncChange(id, revision.revision, deleted = true))
            }
        }
        val result = json.decodeFromString<StudySyncResponse>(
            request(json.encodeToString(StudySyncRequest(changes)).toByteArray()).decodeToString()
        )
        val remote = result.notebooks.associateBy { it.id }
        require(remote.size == result.notebooks.size)
        if (!canApply()) return result.conflicts
        database.withTransaction {
            val current = dao.syncNotebooks().associateBy { it.notebook.id }
            val liveNotes = database.noteDao.observeNotes().first().mapNotNull { entity ->
                val note = entity.toNote().takeUnless { it.isReminder } ?: return@mapNotNull null
                val id = note.id ?: return@mapNotNull null
                val reference = id to note.creationTimestamp()
                noteIdentities[reference]?.let { it to reference }
            }.toMap()
            for ((id, record) in remote) {
                val book = record.contents()
                val fingerprint = book.fingerprint()
                val revision = StudySyncRevision(scope, id, record.revision, fingerprint)
                if (current[id] == local[id]) {
                    applyRecord(dao, current[id], record, book, liveNotes)
                    if (revisions[id] != revision) dao.saveSyncRevision(revision)
                } else if (outgoing[id]?.fingerprint() == fingerprint) {
                    // The server accepted our snapshot. Keep the edit made during the request
                    // and send it against the accepted revision on the next exchange.
                    dao.saveSyncRevision(revision)
                }
            }
            for (id in (revisions.keys + outgoing.keys) - remote.keys) {
                if (current[id] == local[id]) {
                    dao.deleteNotebook(id)
                    dao.removeSyncRevision(scope, id)
                }
            }
            check(canApply()) { "Se abrió el editor. Se reintentará después." }
        }
        return result.conflicts
    }

    private suspend fun applyRecord(
        dao: StudyDao,
        local: StudyNotebookWithTopics?,
        record: StudySyncRecord,
        contents: StudySyncContents,
        liveNotes: Map<Int, Pair<Int, Long>>,
    ) {
        val updatedAt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).run {
            timeZone = TimeZone.getTimeZone("UTC")
            checkNotNull(parse(record.updatedAt)).time
        }
        val notebook = StudyNotebookEntity(record.id, contents.name, contents.description, updatedAt)
        if (notebook != local?.notebook) dao.upsertNotebook(notebook)
        val previous = local?.topics.orEmpty().associateBy { it.topic.syncId ?: it.topic.id }
        val remoteTopicIds = contents.topics.mapTo(mutableSetOf()) { it.id }
        for (id in previous.keys - remoteTopicIds) dao.deleteTopic(previous.getValue(id).topic.id)
        contents.topics.forEachIndexed { index, incoming ->
            val old = previous[incoming.id]
            // Web IDs only need to be unique within each notebook. Room uses a global topic key.
            val localId = old?.topic?.id ?: UUID.nameUUIDFromBytes(
                "${record.id}:${incoming.id}".toByteArray()
            ).toString()
            val topic = StudyTopicEntity(
                localId, notebook.id, incoming.title, index,
                StudyStatus.valueOf(incoming.status.uppercase(Locale.ROOT)),
                incoming.id.takeUnless { it == localId },
            )
            if (topic != old?.topic) dao.upsertTopic(topic)
            val oldLinks = old?.links.orEmpty()
            val localOnlyLinks = oldLinks.filter { serverId(it) == null }
            val byIdentity = oldLinks.associateBy { it.noteId to it.createdAt }
            val desired = incoming.noteIds.map { id ->
                require(id > 0)
                // Negative IDs are placeholders when the note never reached this device or was deleted.
                val (noteId, createdAt) = liveNotes[id] ?: (-id to 0L)
                StudyNoteLinkEntity(
                    localId, noteId, createdAt, byIdentity[noteId to createdAt]?.requestId, id, scope,
                )
            } + localOnlyLinks
            if (desired.toSet() != oldLinks.toSet()) {
                dao.clearLinks(localId)
                desired.forEach { dao.insertLink(it) }
            }
        }
    }
}
