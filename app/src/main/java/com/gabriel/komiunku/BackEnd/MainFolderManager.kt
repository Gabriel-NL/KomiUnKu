package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// ========== MANAGERS ==========

object MainFolderManager {
    // ========== CONSTANTS ==========

    private const val CBZ_DIRECTORY_NAME = "CBZFiles"
    private const val DEBUG_DIRECTORY_NAME = "Debug"

    private val timestampFormat =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")

    // ========== ACTIONS ==========

    // The marker applies to every descendant, including versioned and standalone covers.
    @Synchronized
    internal fun ensureNoMedia(context: Context, root: Uri): String? {
        return try {
            val folder = checkNotNull(DocumentFile.fromTreeUri(context, root))
            val marker = folder.findFile(".nomedia")
                ?: folder.createFile("application/x-nomedia", ".nomedia")
            check(marker != null && marker.isFile && marker.name == ".nomedia")
            null
        } catch (failure: Exception) {
            android.util.Log.w("MainFolder", "Gallery exclusion unavailable", failure)
            "Could not verify .nomedia. Covers may appear in Gallery."
        }
    }

    fun getOrCreateCBZDirectory(
        context: Context,
        mainFolderUri: Uri,
    ): DocumentFile =
        getOrCreateDirectory(
            context,
            mainFolderUri,
            CBZ_DIRECTORY_NAME,
        )

    internal fun getOrCreateDirectory(
        context: Context,
        mainFolderUri: Uri,
        directoryName: String,
    ): DocumentFile {
        val mainFolder =
            DocumentFile.fromTreeUri(
                context,
                mainFolderUri,
            ) ?: error("Unable to access the main folder.")

        val existingDirectory = mainFolder.findFile(directoryName)

        if (existingDirectory != null) {
            if (existingDirectory.isDirectory) {
                return existingDirectory
            } else {
                error("$directoryName exists but is not a directory.")
            }
        } else {
            return mainFolder.createDirectory(directoryName)
                ?: error("Unable to create $directoryName.")
        }
    }

    fun exportDebugPaths(
        context: Context,
        mainFolderUri: Uri,
        content: String,
    ): String {
        val debugDirectory =
            getOrCreateDirectory(
                context,
                mainFolderUri,
                DEBUG_DIRECTORY_NAME,
            )

        val timestamp =
            LocalDateTime
                .now()
                .format(timestampFormat)

        val fileName = "Allpaths [$timestamp].txt"

        val file =
            debugDirectory.createFile(
                "text/plain",
                fileName,
            ) ?: error("Unable to create debug file.")

        try {
            val outputStream =
                context.contentResolver
                    .openOutputStream(file.uri)
                    ?: error("Unable to open debug file.")

            outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(content)
            }
        } catch (exception: Exception) {
            file.delete()
            throw exception
        }

        return file.name ?: fileName
    }

// ========== QUERIES ==========

    fun findCBZFiles(directory: DocumentFile): List<DocumentFile> {
        val cbzFiles = mutableListOf<DocumentFile>()

        scanDirectory(
            directory = directory,
            results = cbzFiles,
        )

        return cbzFiles
    }

// ========== HELPERS ==========

    private fun scanDirectory(
        directory: DocumentFile,
        results: MutableList<DocumentFile>,
    ) {
        for (entry in directory.listFiles()) {
            if (entry.isDirectory) {
                scanDirectory(
                    directory = entry,
                    results = results,
                )
            } else if (entry.isFile) {
                val fileName = entry.name ?: continue

                if (fileName.endsWith(".cbz", ignoreCase = true)) {
                    results.add(entry)
                }
            }
        }
    }
}
