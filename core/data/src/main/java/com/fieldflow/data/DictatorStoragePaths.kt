package com.fieldflow.data

import java.io.File

/**
 * Single source of truth for Dictator's dedicated on-device folder layout.
 *
 * App-private canonical structure:
 *   <filesDir>/Dictator/Recordings/<folderId>/   -> recorded .m4a audio
 *   <filesDir>/Dictator/Transcripts/<folderId>/  -> transcribed / translated .md and .txt files
 *   <filesDir>/Dictator/Exports/                 -> exported PDF documents
 *
 * User-visible dedicated public folder:
 *   Custom SAF folder chosen in Settings:
 *     <PickedFolder>/Recordings/                 -> recorded .m4a audio
 *     <PickedFolder>/Transcripts/                -> transcribed / translated .md and .txt files
 *   Default MediaStore fallback (when no SAF folder is picked):
 *     Documents/Dictator/Transcripts/            -> transcribed / translated .md and .txt files
 *     Recordings/Dictator/ (API 31+) or Music/Dictator/ (API 30) -> recorded .m4a audio
 */
object DictatorStoragePaths {
    const val APP_FOLDER_NAME = "Dictator"
    const val RECORDINGS_SUBDIR = "Recordings"
    const val TRANSCRIPTS_SUBDIR = "Transcripts"
    const val EXPORTS_SUBDIR = "Exports"

    fun appRootDir(filesDir: File): File = File(filesDir, APP_FOLDER_NAME).apply { mkdirs() }

    /**
     * Sanitizes a folder identifier so untrusted input cannot escape the Dictator sandbox via `../` or path separators.
     */
    fun sanitizeFolderId(folderId: String?): String? {
        if (folderId.isNullOrBlank()) return null
        val cleaned = folderId
            .replace("..", "")
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .trim('.', '_', '-')
        return cleaned.takeIf { it.isNotEmpty() && it != "." && it != ".." }
    }

    fun recordingsDir(filesDir: File, folderId: String? = null): File {
        val base = File(appRootDir(filesDir), RECORDINGS_SUBDIR).apply { mkdirs() }
        val safeFolder = sanitizeFolderId(folderId) ?: return base
        val target = File(base, safeFolder)
        val safeTarget = if (target.canonicalPath.startsWith(base.canonicalPath + File.separator)) target else base
        return safeTarget.apply { mkdirs() }
    }

    fun transcriptsDir(filesDir: File, folderId: String? = null): File {
        val base = File(appRootDir(filesDir), TRANSCRIPTS_SUBDIR).apply { mkdirs() }
        val safeFolder = sanitizeFolderId(folderId) ?: return base
        val target = File(base, safeFolder)
        val safeTarget = if (target.canonicalPath.startsWith(base.canonicalPath + File.separator)) target else base
        return safeTarget.apply { mkdirs() }
    }

    fun exportsDir(filesDir: File): File = File(appRootDir(filesDir), EXPORTS_SUBDIR).apply { mkdirs() }

    fun isInsideRecordingsDir(filesDir: File, candidate: File): Boolean {
        val basePath = runCatching { recordingsDir(filesDir).canonicalPath }.getOrNull() ?: return false
        val candidatePath = runCatching { candidate.canonicalPath }.getOrNull() ?: return false
        return candidatePath.startsWith(basePath + File.separator)
    }
}
