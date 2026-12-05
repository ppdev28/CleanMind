package com.example.cleannotes.data.source

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.cleannotes.study.StudyDao
import com.example.cleannotes.study.StudyNotebookEntity
import com.example.cleannotes.study.StudyTopicEntity
import com.example.cleannotes.study.StudyNoteLinkEntity

@Database(entities = [NoteEntity::class, FolderEntity::class, StudyNotebookEntity::class,
	StudyTopicEntity::class, StudyNoteLinkEntity::class], version = 5, exportSchema = true)
abstract class NoteDatabase : RoomDatabase() {
	abstract val noteDao: NoteDao
	abstract val studyDao: StudyDao

	companion object {
		const val DATABASE_NAME = "notes_db"
		val MIGRATION_4_5 = object : Migration(4, 5) {
			override fun migrate(db: SupportSQLiteDatabase) {
				db.execSQL("CREATE TABLE IF NOT EXISTS study_notebook (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, objective TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
				db.execSQL("CREATE TABLE IF NOT EXISTS study_topic (id TEXT NOT NULL PRIMARY KEY, notebookId TEXT NOT NULL, title TEXT NOT NULL, position INTEGER NOT NULL, status TEXT NOT NULL, FOREIGN KEY(notebookId) REFERENCES study_notebook(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
				db.execSQL("CREATE INDEX IF NOT EXISTS index_study_topic_notebookId ON study_topic(notebookId)")
				db.execSQL("CREATE TABLE IF NOT EXISTS study_note_link (topicId TEXT NOT NULL, noteId INTEGER NOT NULL, createdAt INTEGER NOT NULL, requestId TEXT, PRIMARY KEY(topicId, noteId, createdAt), FOREIGN KEY(topicId) REFERENCES study_topic(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
				db.execSQL("CREATE INDEX IF NOT EXISTS index_study_note_link_noteId ON study_note_link(noteId)")
				db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_study_note_link_requestId ON study_note_link(requestId)")
			}
		}
		val MIGRATION_3_4 =
			object : Migration(3, 4) {
				override fun migrate(db: SupportSQLiteDatabase) {
					db.execSQL(
						"CREATE TABLE IF NOT EXISTS folder (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, nameKey TEXT NOT NULL)"
					)
					db.execSQL(
						"CREATE UNIQUE INDEX IF NOT EXISTS index_folder_nameKey ON folder (nameKey)"
					)
					db.execSQL(
						"CREATE TABLE note_new (id INTEGER, title TEXT NOT NULL, content TEXT NOT NULL, timestamp INTEGER NOT NULL, isReminder INTEGER NOT NULL DEFAULT 0, folderId INTEGER, PRIMARY KEY(id), FOREIGN KEY(folderId) REFERENCES folder(id) ON UPDATE NO ACTION ON DELETE SET NULL)"
					)
					db.execSQL(
						"INSERT INTO note_new (id, title, content, timestamp, isReminder) SELECT id, title, content, timestamp, isReminder FROM note"
					)
					db.execSQL("DROP TABLE note")
					db.execSQL("ALTER TABLE note_new RENAME TO note")
					db.execSQL("CREATE INDEX index_note_folderId ON note (folderId)")
				}
			}

		val MIGRATION_2_3 =
			object : Migration(2, 3) {
				override fun migrate(db: SupportSQLiteDatabase) {
					db.execSQL("ALTER TABLE note ADD COLUMN isReminder INTEGER NOT NULL DEFAULT 0")
					// Preserve the meaning of reminders created by the previous app version.
					db.execSQL(
						"UPDATE note SET isReminder = 1, content = '' WHERE content = 'Remember'"
					)
				}
			}
	}
}
