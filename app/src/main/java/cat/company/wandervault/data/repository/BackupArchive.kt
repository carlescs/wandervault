package cat.company.wandervault.data.repository

import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Folder holding trip cover images, both inside `filesDir` and inside a backup archive. */
internal const val BACKUP_IMAGES_DIR = "images"

/** Folder holding trip documents, both inside `filesDir` and inside a backup archive. */
internal const val BACKUP_DOCUMENTS_DIR = "documents"

/** Writes [file] to the archive under [entryName]. */
internal fun ZipOutputStream.putFile(entryName: String, file: File) {
    putNextEntry(ZipEntry(entryName))
    file.inputStream().use { it.copyTo(this) }
    closeEntry()
}

/**
 * Writes every file directly inside [directory] to the archive under `[entryName]/`.
 *
 * The folder entry itself is always written, even when [directory] is empty or missing, so that a
 * restore can tell "no files" apart from "backup made by a version that did not include them".
 */
internal fun ZipOutputStream.putDirectory(entryName: String, directory: File) {
    putNextEntry(ZipEntry("$entryName/"))
    closeEntry()
    directory.listFiles().orEmpty().filter { it.isFile }.forEach { file ->
        putFile("$entryName/${file.name}", file)
    }
}

/**
 * Extracts the known entries of a backup archive into [stageDir]; anything else is ignored.
 *
 * Known entries are the files named in [rootFiles] and the direct children of the
 * [BACKUP_IMAGES_DIR] and [BACKUP_DOCUMENTS_DIR] folders. Those folders are only created in
 * [stageDir] when the archive contains them.
 */
internal fun extractBackupArchive(input: InputStream, stageDir: File, rootFiles: Set<String>) {
    ZipInputStream(input).use { zip ->
        generateSequence { zip.nextEntry }.forEach { entry ->
            val folder = entry.name.substringBefore('/', missingDelimiterValue = "")
            val fileName = entry.name.substringAfter('/')
            when {
                entry.name in rootFiles ->
                    File(stageDir, entry.name).outputStream().use { zip.copyTo(it) }

                folder == BACKUP_IMAGES_DIR || folder == BACKUP_DOCUMENTS_DIR -> {
                    val folderStage = File(stageDir, folder).apply { mkdirs() }
                    // Guard against zip-slip: only plain file names are accepted.
                    val isPlainName = fileName.isNotEmpty() && fileName != ".." && fileName != "." &&
                        '/' !in fileName && '\\' !in fileName
                    if (isPlainName) {
                        File(folderStage, fileName).outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            zip.closeEntry()
        }
    }
}
