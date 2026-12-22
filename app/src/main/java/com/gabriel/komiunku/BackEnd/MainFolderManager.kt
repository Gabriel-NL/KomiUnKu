package com.gabriel.komiunku.BackEnd

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

// ========== MANAGERS ==========

object MainFolderManager {
    // ========== CONSTANTS ==========

    private const val CBZ_DIRECTORY_NAME = "CBZFiles"

    // ========== ACTIONS ==========

    fun getOrCreateCBZDirectory(
        context: Context,
        mainFolderUri: Uri,
    ): DocumentFile {
        val mainFolder =
            DocumentFile.fromTreeUri(
                context,
                mainFolderUri,
            ) ?: error("Unable to access the main folder.")

        val existingDirectory =
            mainFolder.findFile(
                CBZ_DIRECTORY_NAME,
            )

        if (existingDirectory != null) {
            if (existingDirectory.isDirectory) {
                return existingDirectory
            } else {
                error("CBZFiles exists but is not a directory.")
            }
        } else {
            return mainFolder.createDirectory(
                CBZ_DIRECTORY_NAME,
            ) ?: error("Unable to create CBZFiles.")
        }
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
