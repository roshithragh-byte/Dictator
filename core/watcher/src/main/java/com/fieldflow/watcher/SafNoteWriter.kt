package com.fieldflow.watcher

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import com.fieldflow.data.DictatorStoragePaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

data class SavedNoteResult(
    val fileName: String,
    val contentUri: String,
    val localFilePath: String,
    val safFallbackWarning: String? = null
)

data class SavedAudioResult(
    val fileName: String,
    val contentUri: String,
    val localFilePath: String,
    val safFallbackWarning: String? = null
)

interface NoteFileWriter {
    suspend fun writeNote(
        fileName: String,
        content: String,
        treeUriString: String?,
        folderSubdir: String = DictatorStoragePaths.APP_FOLDER_NAME
    ): SavedNoteResult

    suspend fun mirrorAudioRecording(
        sourceAudioFile: File,
        treeUriString: String?,
        displayName: String = sourceAudioFile.name
    ): SavedAudioResult? = null

    suspend fun deleteNote(contentUriString: String, localFilePath: String): Boolean

    suspend fun deleteAudio(contentUriString: String, localFilePath: String): Boolean =
        deleteNote(contentUriString, localFilePath)
}

/**
 * Writes all Dictator transcripts/translated notes AND recorded audio into the app's dedicated folder:
 * - App-private canonical copies:
 *     <filesDir>/Dictator/Transcripts/<folderSubdir>/
 *     <filesDir>/Dictator/Recordings/
 * - User-visible dedicated public folder:
 *     Custom SAF folder (if chosen): <PickedFolder>/Transcripts/ and <PickedFolder>/Recordings/
 *     Default MediaStore fallback:
 *       Documents/Dictator/Transcripts/ (notes & transcripts)
 *       Recordings/Dictator/ (API 31+) or Music/Dictator/ (API 30) (recorded .m4a audio)
 */
class SafNoteWriter(private val context: Context) : NoteFileWriter {

    companion object {
        private const val TAG = "DictatorCapture"
        private const val STREAM_BUFFER_BYTES = 8 * 1024
        const val SAF_FALLBACK_WARNING = "Saved locally; re-select your Dictator folder in Settings."
    }

    override suspend fun writeNote(
        fileName: String,
        content: String,
        treeUriString: String?,
        folderSubdir: String
    ): SavedNoteResult = withContext(Dispatchers.IO) {
        val safeName = sanitizeName(fileName, fallback = "voice-note.md")
        val mimeType = if (safeName.endsWith(".md", ignoreCase = true)) "text/markdown" else "text/plain"

        // Always keep an atomic app-private canonical copy under filesDir/Dictator/Transcripts/
        val privateDir = DictatorStoragePaths.transcriptsDir(context.filesDir, folderSubdir)
        val privateFile = uniqueLocalFile(privateDir, safeName)
        val tmpFile = File(privateDir, "${privateFile.name}.tmp")
        tmpFile.writeText(content)
        if (!tmpFile.renameTo(privateFile)) {
            privateFile.writeText(content)
            tmpFile.delete()
        }

        // Write to user-chosen SAF directory (<PickedFolder>/Transcripts/) if configured
        val hasSafTarget = !treeUriString.isNullOrBlank()
        val safUri = treeUriString?.takeIf { it.isNotBlank() }?.let { raw ->
            writeBytesToSafTree(
                treeUri = Uri.parse(raw),
                subfolderName = DictatorStoragePaths.TRANSCRIPTS_SUBDIR,
                fileName = privateFile.name,
                mimeType = mimeType,
                bytes = content.toByteArray(Charsets.UTF_8)
            )
        }
        val safFallbackWarning = if (hasSafTarget && safUri == null) SAF_FALLBACK_WARNING else null

        // Otherwise mirror to public Documents/Dictator/Transcripts/ via MediaStore
        val externalUri = safUri ?: writeToMediaStoreDocuments(privateFile.name, mimeType, content)

        val finalUri = externalUri?.toString() ?: runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", privateFile).toString()
        }.getOrDefault(Uri.fromFile(privateFile).toString())

        SavedNoteResult(
            fileName = privateFile.name,
            contentUri = finalUri,
            localFilePath = privateFile.absolutePath,
            safFallbackWarning = safFallbackWarning
        )
    }

    override suspend fun mirrorAudioRecording(
        sourceAudioFile: File,
        treeUriString: String?,
        displayName: String
    ): SavedAudioResult? = withContext(Dispatchers.IO) {
        if (!sourceAudioFile.exists() || sourceAudioFile.length() == 0L) return@withContext null

        val safeName = sanitizeName(displayName, fallback = "recording.m4a").let {
            if (it.contains('.')) it else "$it.m4a"
        }

        // Ensure canonical copy exists inside filesDir/Dictator/Recordings/ via streaming copy
        val dedicatedDir = DictatorStoragePaths.recordingsDir(context.filesDir)
        val canonicalFile = if (DictatorStoragePaths.isInsideRecordingsDir(context.filesDir, sourceAudioFile)) {
            sourceAudioFile
        } else {
            val dest = uniqueLocalFile(dedicatedDir, safeName)
            try {
                FileInputStream(sourceAudioFile).use { input ->
                    dest.outputStream().use { out ->
                        input.copyTo(out, STREAM_BUFFER_BYTES)
                    }
                }
            } catch (e: IOException) {
                Log.w(TAG, "Failed to stream audio recording to canonical folder: ${e.message}")
                dest.delete()
                return@withContext null
            }
            dest
        }

        val hasSafTarget = !treeUriString.isNullOrBlank()
        val safUri = treeUriString?.takeIf { it.isNotBlank() }?.let { raw ->
            writeFileToSafTree(
                treeUri = Uri.parse(raw),
                subfolderName = DictatorStoragePaths.RECORDINGS_SUBDIR,
                fileName = canonicalFile.name,
                mimeType = "audio/mp4",
                sourceFile = canonicalFile
            )
        }
        val safFallbackWarning = if (hasSafTarget && safUri == null) SAF_FALLBACK_WARNING else null

        val externalUri = safUri ?: writeAudioFileToMediaStore(canonicalFile.name, canonicalFile)

        val finalUri = externalUri?.toString() ?: runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", canonicalFile).toString()
        }.getOrDefault(Uri.fromFile(canonicalFile).toString())

        SavedAudioResult(
            fileName = canonicalFile.name,
            contentUri = finalUri,
            localFilePath = canonicalFile.absolutePath,
            safFallbackWarning = safFallbackWarning
        )
    }

    override suspend fun deleteNote(contentUriString: String, localFilePath: String): Boolean =
        withContext(Dispatchers.IO) {
            var deletedAny = false
            if (localFilePath.isNotBlank()) {
                val f = File(localFilePath)
                if (f.exists() && f.delete()) {
                    deletedAny = true
                }
            }
            if (contentUriString.isNotBlank()) {
                runCatching {
                    val uri = Uri.parse(contentUriString)
                    if (DocumentsContract.isDocumentUri(context, uri)) {
                        if (DocumentsContract.deleteDocument(context.contentResolver, uri)) {
                            deletedAny = true
                        }
                    } else if (uri.scheme == "content") {
                        if (context.contentResolver.delete(uri, null, null) > 0) {
                            deletedAny = true
                        }
                    }
                }
            }
            deletedAny
        }

    private fun resolveOrCreateSafSubfolder(treeUri: Uri, folderName: String): Uri {
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId)

        runCatching {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: continue
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR &&
                        name.equals(folderName, ignoreCase = true)
                    ) {
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    }
                }
            }
        }

        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                rootDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                folderName
            ) ?: rootDocUri
        }.getOrDefault(rootDocUri)
    }

    private fun writeBytesToSafTree(
        treeUri: Uri,
        subfolderName: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): Uri? {
        return try {
            val parentDocUri = resolveOrCreateSafSubfolder(treeUri, subfolderName)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                fileName
            ) ?: return null
            context.contentResolver.openOutputStream(createdUri, "wt")?.use { out ->
                out.write(bytes)
            } ?: return null
            createdUri
        } catch (e: SecurityException) {
            Log.w(TAG, "SAF permission denied for $subfolderName/$fileName: ${e.message}")
            null
        } catch (e: IOException) {
            Log.w(TAG, "SAF I/O error for $subfolderName/$fileName: ${e.message}")
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid SAF URI for $subfolderName/$fileName: ${e.message}")
            null
        }
    }

    private fun writeFileToSafTree(
        treeUri: Uri,
        subfolderName: String,
        fileName: String,
        mimeType: String,
        sourceFile: File
    ): Uri? {
        return try {
            val parentDocUri = resolveOrCreateSafSubfolder(treeUri, subfolderName)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                fileName
            ) ?: return null
            context.contentResolver.openOutputStream(createdUri, "wt")?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, STREAM_BUFFER_BYTES)
                }
            } ?: return null
            createdUri
        } catch (e: SecurityException) {
            Log.w(TAG, "SAF permission denied streaming $subfolderName/$fileName: ${e.message}")
            null
        } catch (e: IOException) {
            Log.w(TAG, "SAF I/O error streaming $subfolderName/$fileName: ${e.message}")
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid SAF URI streaming $subfolderName/$fileName: ${e.message}")
            null
        }
    }

    private fun writeToMediaStoreDocuments(fileName: String, mimeType: String, content: String): Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val relPath = "${Environment.DIRECTORY_DOCUMENTS}/${DictatorStoragePaths.APP_FOLDER_NAME}/${DictatorStoragePaths.TRANSCRIPTS_SUBDIR}"
            val uri = resolver.insert(
                MediaStore.Files.getContentUri("external"),
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                }
            ) ?: return null
            resolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            uri
        }.getOrNull()
    }

    private fun writeAudioFileToMediaStore(fileName: String, sourceFile: File): Uri? {
        val resolver = context.contentResolver
        val baseDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Environment.DIRECTORY_RECORDINGS
        } else {
            Environment.DIRECTORY_MUSIC
        }
        val relPath = "$baseDir/${DictatorStoragePaths.APP_FOLDER_NAME}"
        var insertedUri: Uri? = null
        return try {
            val uri = resolver.insert(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, relPath)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            ) ?: return null
            insertedUri = uri

            resolver.openOutputStream(uri, "wt")?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, STREAM_BUFFER_BYTES)
                }
            } ?: run {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                null,
                null
            )
            uri
        } catch (e: SecurityException) {
            Log.w(TAG, "MediaStore audio write denied for $fileName: ${e.message}")
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        } catch (e: IOException) {
            Log.w(TAG, "MediaStore audio stream error for $fileName: ${e.message}")
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "MediaStore audio insert rejected for $fileName: ${e.message}")
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            null
        }
    }

    private fun sanitizeName(raw: String, fallback: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[^A-Za-z0-9._-]"""), "-")
            .trim('-', '.')
        return leaf.ifBlank { fallback }
    }

    private fun uniqueLocalFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val stem = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "md")
        var counter = 2
        while (candidate.exists()) {
            candidate = File(dir, "${stem}_$counter.$ext")
            counter++
        }
        return candidate
    }
}
