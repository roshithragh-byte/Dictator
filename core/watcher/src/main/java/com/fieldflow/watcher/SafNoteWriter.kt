package com.fieldflow.watcher

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SavedNoteResult(
    val fileName: String,
    val contentUri: String,
    val localFilePath: String
)

interface NoteFileWriter {
    suspend fun writeNote(
        fileName: String,
        content: String,
        treeUriString: String?,
        folderSubdir: String = "Dictator"
    ): SavedNoteResult

    suspend fun deleteNote(contentUriString: String, localFilePath: String): Boolean
}

/**
 * Writes structured Markdown or text notes into the user-picked Storage Access Framework
 * directory (Google Drive, Obsidian vault, or custom folder), falling back to MediaStore
 * Documents/Dictator/ while keeping a canonical app-private copy for instant FTS and editing.
 */
class SafNoteWriter(private val context: Context) : NoteFileWriter {

    override suspend fun writeNote(
        fileName: String,
        content: String,
        treeUriString: String?,
        folderSubdir: String
    ): SavedNoteResult = withContext(Dispatchers.IO) {
        val safeName = sanitizeName(fileName)
        val mimeType = if (safeName.endsWith(".md", ignoreCase = true)) "text/markdown" else "text/plain"

        // Always keep an atomic app-private canonical copy for FTS, offline editing, and recovery
        val privateDir = File(context.filesDir, "recordings/$folderSubdir").apply { mkdirs() }
        val privateFile = uniqueLocalFile(privateDir, safeName)
        val tmpFile = File(privateDir, "${privateFile.name}.tmp")
        tmpFile.writeText(content)
        if (!tmpFile.renameTo(privateFile)) {
            privateFile.writeText(content)
            tmpFile.delete()
        }

        // Write to user-chosen SAF directory if configured and permission still persisted
        val safUri = treeUriString?.takeIf { it.isNotBlank() }?.let { raw ->
            writeToSafTree(Uri.parse(raw), privateFile.name, mimeType, content)
        }

        // Otherwise mirror to public Documents/Dictator/ via MediaStore
        val externalUri = safUri ?: writeToMediaStoreDocuments(privateFile.name, mimeType, content)

        val finalUri = externalUri?.toString() ?: runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", privateFile).toString()
        }.getOrDefault(Uri.fromFile(privateFile).toString())

        SavedNoteResult(
            fileName = privateFile.name,
            contentUri = finalUri,
            localFilePath = privateFile.absolutePath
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

    private fun writeToSafTree(treeUri: Uri, fileName: String, mimeType: String, content: String): Uri? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType,
                fileName
            ) ?: return null
            context.contentResolver.openOutputStream(createdUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
            }
            createdUri
        }.getOrNull()
    }

    private fun writeToMediaStoreDocuments(fileName: String, mimeType: String, content: String): Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val relPath = "${Environment.DIRECTORY_DOCUMENTS}/Dictator"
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

    private fun sanitizeName(raw: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[^A-Za-z0-9._-]"""), "-")
            .trim('-', '.')
        return leaf.ifBlank { "voice-note.md" }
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
