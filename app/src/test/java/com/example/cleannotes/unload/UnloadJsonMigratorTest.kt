package com.example.cleannotes.unload

import android.app.Application
import androidx.room.Room
import com.example.cleannotes.data.source.NoteDatabase
import com.example.cleannotes.sync.SyncOutboxStatus
import com.example.cleannotes.sync.SyncOutboxSubsystem
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class UnloadJsonMigratorTest {
	@get:Rule val folder = TemporaryFolder()
	private val databases = mutableListOf<NoteDatabase>()
	private val scopes = mutableListOf<CoroutineScope>()
	private val context get() = RuntimeEnvironment.getApplication()

	private fun createDb(): NoteDatabase =
		Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java)
			.allowMainThreadQueries()
			.build()
			.also(databases::add)

	@After
	fun tearDown() {
		scopes.forEach { it.cancel() }
		databases.forEach { it.close() }
		databases.clear()
	}

	private fun sampleSnapshot(): UnloadSnapshot {
		val session = UnloadSession(
			id = "sess-1",
			title = "Ideas de migración",
			status = "open",
			source = "android",
			createdAt = "2026-12-30T10:00:00.000Z",
			updatedAt = "2026-12-30T10:05:00.000Z",
			revision = 2,
		)
		val thought1 = UnloadThought(
			id = "th-1",
			sessionId = "sess-1",
			operationId = "op-1",
			text = "Texto editado",
			originalText = "Texto original intacto",
			inputMode = "voice",
			sourceDevice = "Pixel 9",
			status = "captured",
			createdAt = "2026-12-30T10:01:00.000Z",
			updatedAt = "2026-12-30T10:02:00.000Z",
			revision = 2,
			baseRevision = 1,
		)
		val thought2 = UnloadThought(
			id = "th-2",
			sessionId = "sess-1",
			operationId = "op-2",
			text = "Sincronizado ya",
			originalText = "Sincronizado ya",
			inputMode = "text",
			status = "grouped",
			createdAt = "2026-12-30T10:03:00.000Z",
			updatedAt = "2026-12-30T10:03:00.000Z",
			revision = 1,
		)
		val analysis = UnloadAnalysis(
			id = "an-1",
			sessionId = "sess-1",
			provider = "gemini",
			model = "gemini-3.5-flash-lite",
			summary = "Resumen completo",
			clusters = listOf(UnloadCluster("c1", "Bloque", "Tema", listOf("th-1", "th-2"), "note")),
			connections = listOf(UnloadConnection("conn1", "th-1", "th-2", "Relación")),
			proposals = listOf(
				UnloadProposal(
					id = "prop-1",
					kind = "note",
					title = "Propuesta migrada",
					body = "Cuerpo",
					thoughtIds = listOf("th-1"),
					folderName = "Trabajo",
					status = "accepted",
					targetRef = UnloadTargetRef(type = "note", id = "16", title = "Propuesta migrada"),
				)
			),
			clarifications = listOf("¿Fecha?"),
			createdAt = "2026-12-30T10:04:00.000Z",
		)
		return UnloadSnapshot(
			revision = 7,
			pendingCount = 1,
			sessions = listOf(session),
			thoughts = listOf(thought1, thought2),
			analyses = listOf(analysis),
			ai = UnloadAiInfo(configured = true, enabled = true, model = "gemini-3.5-flash-lite", provider = "gemini"),
			activeSessionId = "sess-1",
			dirtySessionIds = setOf("sess-1"),
			dirtyThoughtIds = setOf("th-1"),
			lastSyncedAt = "2026-12-30T10:05:00.000Z",
		)
	}

	@Test
	fun migratesFullLegacyJsonCreatesVerifiedBackupAndSeedsOutbox() = runBlocking {
		val db = createDb()
		val legacyFile = File(folder.root, "unload.json")
		val rawJson = UnloadJson.encodeToString(sampleSnapshot())
		legacyFile.writeText(rawJson)
		val expectedSha = UnloadJsonMigrator.sha256Hex(rawJson.toByteArray(Charsets.UTF_8))

		val result = UnloadJsonMigrator.migrateIfNeeded(db, legacyFile, now = 123456L)
		assertTrue(result is UnloadMigrationResult.Migrated)
		val migrated = result as UnloadMigrationResult.Migrated

		assertEquals(expectedSha, migrated.sha256)
		assertTrue(migrated.backupFile.exists())
		assertEquals("unload.json.pre-room.bak", migrated.backupFile.name)
		assertEquals(expectedSha, UnloadJsonMigrator.sha256Hex(migrated.backupFile.readBytes()))
		assertTrue(migrated.migratedFile.exists())
		assertEquals("unload.json.migrated", migrated.migratedFile.name)
		assertFalse("Original unload.json must be renamed after commit", legacyFile.exists())

		assertEquals(1, migrated.sessions)
		assertEquals(2, migrated.thoughts)
		assertEquals(1, migrated.analyses)
		assertEquals(1, migrated.proposals)
		assertEquals(2, migrated.outboxEntries)

		val loaded = UnloadJsonMigrator.readSnapshotFromRoom(db)
		assertEquals(7, loaded.revision)
		assertEquals("sess-1", loaded.activeSessionId)
		assertEquals(setOf("sess-1"), loaded.dirtySessionIds)
		assertEquals(setOf("th-1"), loaded.dirtyThoughtIds)
		assertEquals("Texto original intacto", loaded.thoughts.first { it.id == "th-1" }.originalText)
		assertEquals("16", loaded.analyses.single().proposals.single().targetRef?.id)
		assertTrue(loaded.ai.configured && loaded.ai.enabled)

		val outbox = db.syncOutboxDao.getAll()
		assertEquals(2, outbox.size)
		assertTrue(outbox.all { it.status == SyncOutboxStatus.PENDING })
		assertTrue(outbox.any { it.subsystem == SyncOutboxSubsystem.UNLOAD_SESSION && it.entityId == "sess-1" })
		assertTrue(outbox.any { it.subsystem == SyncOutboxSubsystem.UNLOAD_THOUGHT && it.operationId == "op-1" })
	}

	@Test
	fun migrationIsIdempotentOnReopen() = runBlocking {
		val db = createDb()
		val legacyFile = File(folder.root, "unload.json")
		legacyFile.writeText(UnloadJson.encodeToString(sampleSnapshot()))

		assertTrue(UnloadJsonMigrator.migrateIfNeeded(db, legacyFile) is UnloadMigrationResult.Migrated)

		// Even if a legacy file reappears later, migratedFromJson = true prevents re-import/duplication.
		legacyFile.writeText(UnloadJson.encodeToString(sampleSnapshot()))
		val second = UnloadJsonMigrator.migrateIfNeeded(db, legacyFile)
		assertEquals(UnloadMigrationResult.AlreadyMigrated, second)
		assertEquals(1, db.unloadDao.countSessions())
		assertEquals(2, db.unloadDao.countThoughts())
	}

	@Test
	fun corruptLegacyJsonIsQuarantinedWithoutTouchingRoom() = runBlocking {
		val db = createDb()
		val legacyFile = File(folder.root, "unload.json")
		legacyFile.writeText("{not valid json!!!")

		val result = UnloadJsonMigrator.migrateIfNeeded(db, legacyFile)
		assertTrue(result is UnloadMigrationResult.Corrupt)
		val damaged = (result as UnloadMigrationResult.Corrupt).damagedFile
		assertTrue(damaged.exists())
		assertTrue(damaged.name.endsWith(".damaged"))
		assertEquals(0, db.unloadDao.countSessions())
		assertEquals(0, db.unloadDao.countThoughts())
		assertNull(db.unloadDao.getMeta())
	}

	@Test
	fun transactionFailureRollsBackRoomAndLeavesLegacyFileIntact() = runBlocking {
		val db = createDb()
		val legacyFile = File(folder.root, "unload.json")
		legacyFile.writeText(UnloadJson.encodeToString(sampleSnapshot()))

		val failure = runCatching {
			UnloadJsonMigrator.migrateIfNeeded(db, legacyFile, verifyHook = {
				error("Simulated verification failure")
			})
		}.exceptionOrNull()

		assertNotNull(failure)
		assertTrue("Original unload.json must remain untouched on rollback", legacyFile.exists())
		assertFalse(UnloadJsonMigrator.migratedFileFor(legacyFile).exists())
		assertTrue("Backup file was safely created before transaction", UnloadJsonMigrator.backupFileFor(legacyFile).exists())
		assertEquals(0, db.unloadDao.countSessions())
		assertEquals(0, db.unloadDao.countThoughts())
		assertEquals(0, db.syncOutboxDao.getAll().size)
		assertNull(db.unloadDao.getMeta())
	}

	@Test
	fun exportSnapshotForRollbackWritesRecoverableJsonFromRoom() = runBlocking {
		val db = createDb()
		val scope = CoroutineScope(Job() + Dispatchers.IO).also(scopes::add)
		val store = UnloadStore(db, File(folder.root, "nonexistent.json"), scope)
		val session = store.createSession("Rollback")
		val thought = store.addThought("Guardar copia de seguridad", sessionId = session.id).thought
		store.editThought(thought.id, "Guardar copia verificada")

		val rollbackFile = File(folder.root, "unload.rollback.json")
		val exported = store.exportSnapshotForRollback(rollbackFile)

		assertTrue(rollbackFile.exists())
		val decoded = UnloadJson.decodeFromString<UnloadSnapshot>(rollbackFile.readText())
		assertEquals(exported.sessions, decoded.sessions)
		assertEquals(exported.thoughts, decoded.thoughts)
		assertEquals("Guardar copia de seguridad", decoded.thoughts.single().originalText)
		assertTrue(thought.id in decoded.dirtyThoughtIds)
	}
}
