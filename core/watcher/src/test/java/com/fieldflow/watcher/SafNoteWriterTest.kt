package com.fieldflow.watcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SafNoteWriterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    class SecurityDeniedDocumentsProvider : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = throw SecurityException("SAF persistable permission revoked")

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? =
            throw SecurityException("SAF persistable permission revoked")

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0

        override fun call(method: String, arg: String?, extras: android.os.Bundle?): android.os.Bundle? {
            throw SecurityException("SAF persistable permission revoked")
        }
    }

    @Test
    fun mirrorAudioRecording_streamsFiveMegabyteFileWithExactByteParity() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val writer = SafNoteWriter(context)

        val sourceFile = tempFolder.newFile("large_capture.m4a")
        val totalSize = 5 * 1024 * 1024 // 5 MB
        val chunk = ByteArray(8192) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        sourceFile.outputStream().use { out ->
            var remaining = totalSize
            while (remaining > 0) {
                val toWrite = minOf(remaining, chunk.size)
                out.write(chunk, 0, toWrite)
                remaining -= toWrite
            }
        }

        val result = writer.mirrorAudioRecording(
            sourceAudioFile = sourceFile,
            treeUriString = null,
            displayName = "large_capture.m4a"
        )

        assertNotNull(result)
        val mirrored = File(result!!.localFilePath)
        assertTrue(mirrored.exists())
        assertEquals(totalSize.toLong(), mirrored.length())
        assertArrayEquals(sha256(sourceFile), sha256(mirrored))
    }

    @Test
    fun writeNote_surfacesSafFallbackWarningWhenSafThrowsSecurityException() = runBlocking {
        Robolectric.buildContentProvider(SecurityDeniedDocumentsProvider::class.java)
            .create("com.fieldflow.test.denieddocs")
            .get()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val writer = SafNoteWriter(context)
        val revokedTreeUri = "content://com.fieldflow.test.denieddocs/tree/primary%3ADictator"

        val result = writer.writeNote(
            fileName = "revoked-saf-note.md",
            content = "# Revoked SAF Test\n\nSaved canonically.",
            treeUriString = revokedTreeUri
        )

        assertEquals(SafNoteWriter.SAF_FALLBACK_WARNING, result.safFallbackWarning)
        val canonical = File(result.localFilePath)
        assertTrue(canonical.exists())
        assertEquals("# Revoked SAF Test\n\nSaved canonically.", canonical.readText())
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest()
    }
}
