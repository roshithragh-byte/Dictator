package com.fieldflow.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FieldFlowMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FieldFlowDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrateAllVersions_1To4_preservesRecordingsAndCreatesNewTables() {
        val dbName = "migration-test-1-to-4"
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                """
                INSERT INTO recordings (id, folderId, title, audioPath, txtPath, durationMs, createdAtEpochMs, status)
                VALUES ('rec-v1', 'A_Field_Logs', 'V1 Note', '/tmp/v1.m4a', '/tmp/v1.txt', 12000, 1700000000000, 'TRANSCRIBED')
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            4,
            true,
            FieldFlowDatabase.MIGRATION_1_2,
            FieldFlowDatabase.MIGRATION_2_3,
            FieldFlowDatabase.MIGRATION_3_4
        )

        migrated.query("SELECT id, title, status FROM recordings WHERE id = 'rec-v1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("rec-v1", c.getString(0))
            assertEquals("V1 Note", c.getString(1))
            assertEquals("TRANSCRIBED", c.getString(2))
        }

        // Verify track_marks and capture_actions tables are queryable
        migrated.query("SELECT count(*) FROM track_marks").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.query("SELECT count(*) FROM capture_actions").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun migrate3To4_populatesAudioDefaultsAndMapsIsUndoneToUndoState() {
        val dbName = "migration-test-3-to-4"
        helper.createDatabase(dbName, 3).apply {
            execSQL(
                """
                INSERT INTO capture_actions (
                    id, recordingId, routeType, cleanedTranscript, summaryText,
                    reminderCount, reminderTitles, calendarEventIdsCsv, reminderWorkIdsCsv,
                    savedFileUri, savedFileName, localFilePath, markdownBody, createdAtEpochMs, isUndone
                ) VALUES (
                    'act-active', 'rec-1', 'NOTE_ONLY', 'hello', 'Saved note',
                    0, '', '', '', 'content://a', 'a.md', '/tmp/a.md', '# A', 1700000001000, 0
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO capture_actions (
                    id, recordingId, routeType, cleanedTranscript, summaryText,
                    reminderCount, reminderTitles, calendarEventIdsCsv, reminderWorkIdsCsv,
                    savedFileUri, savedFileName, localFilePath, markdownBody, createdAtEpochMs, isUndone
                ) VALUES (
                    'act-undone', 'rec-2', 'NOTE_ONLY', 'bye', 'Saved b',
                    0, '', '', '', 'content://b', 'b.md', '/tmp/b.md', '# B', 1700000002000, 1
                )
                """.trimIndent()
            )
            close()
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            4,
            true,
            FieldFlowDatabase.MIGRATION_3_4
        )

        migrated.query("SELECT savedAudioUri, localAudioPath, audioOwnedByAction, undoState FROM capture_actions WHERE id = 'act-active'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("", c.getString(0))
            assertEquals("", c.getString(1))
            assertEquals(0, c.getInt(2))
            assertEquals(UndoState.ACTIVE, c.getString(3))
        }
        migrated.query("SELECT undoState FROM capture_actions WHERE id = 'act-undone'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(UndoState.UNDONE, c.getString(0))
        }
        migrated.close()
    }

    @Test
    fun dictatorStoragePaths_blocksTraversalAndChecksOwnership() {
        val root = tempFolder.newFolder("filesDir")
        val recordingsBase = DictatorStoragePaths.recordingsDir(root)

        val traversalDir = DictatorStoragePaths.recordingsDir(root, "../../etc/passwd")
        assertTrue(traversalDir.canonicalPath.startsWith(recordingsBase.canonicalPath))

        val transcriptTraversal = DictatorStoragePaths.transcriptsDir(root, "../escape/dir")
        val transcriptsBase = DictatorStoragePaths.transcriptsDir(root)
        assertTrue(transcriptTraversal.canonicalPath.startsWith(transcriptsBase.canonicalPath))

        assertNull(DictatorStoragePaths.sanitizeFolderId(".."))
        assertNull(DictatorStoragePaths.sanitizeFolderId("   "))

        val ownedFile = File(DictatorStoragePaths.recordingsDir(root, "Capture"), "clip.m4a").apply { writeBytes(byteArrayOf(1)) }
        val externalFile = File(root, "other_app_audio.m4a").apply { writeBytes(byteArrayOf(2)) }
        assertTrue(DictatorStoragePaths.isInsideRecordingsDir(root, ownedFile))
        assertFalse(DictatorStoragePaths.isInsideRecordingsDir(root, externalFile))
    }
}
