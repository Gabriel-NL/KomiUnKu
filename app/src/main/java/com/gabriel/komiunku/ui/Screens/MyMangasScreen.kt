package com.gabriel.komiunku.ui.Screens

import android.content.Context
import android.util.Log
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.gabriel.komiunku.BackEnd.CBZReader
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.Components.MangaCardData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// ========== SCREENS ==========

@Composable
fun MyMangasScreen() {
    // ========== STATE ==========

    val context = LocalContext.current
    val mainFolder = AppSettings.getMainFolder(context)

    var mangas by remember(mainFolder) {
        mutableStateOf<List<MangaCardData>>(emptyList())
    }

    var isLoading by remember(mainFolder) {
        mutableStateOf(true)
    }

    var errorMessage by remember(mainFolder) {
        mutableStateOf<String?>(null)
    }

    // ========== INITIALIZATION ==========

    LaunchedEffect(mainFolder) {
        if (mainFolder != null) {
            try {
                mangas = loadMangaCards(context)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                errorMessage = exception.message
                    ?: "Unable to load library."
            } finally {
                isLoading = false
            }
        } else {
            isLoading = false
        }
    }

    // ========== LAYOUT ==========

    when {
        mainFolder == null -> {
            Text("Select a main folder in Settings.")
        }

        isLoading -> {
            CircularProgressIndicator()
        }

        errorMessage != null -> {
            Text(errorMessage.orEmpty())
        }

        mangas.isEmpty() -> {
            Text("No readable manga found.")
        }

        else -> {
            LibraryScreen(
                allMangas = mangas,
            )
        }
    }
}

// ========== QUERIES ==========

private suspend fun loadMangaCards(context: Context): List<MangaCardData> {
    return withContext(Dispatchers.IO) {
        val mainFolder =
            AppSettings.getMainFolder(context)
                ?: return@withContext emptyList<MangaCardData>()

        val cbzDirectory =
            MainFolderManager.getOrCreateCBZDirectory(
                context,
                mainFolder,
            )

        val files =
            MainFolderManager.findCBZFiles(
                cbzDirectory,
            )

        val mangas = mutableListOf<MangaCardData>()

        val repository = MangaRepository(context)

        for (file in files) {
            currentCoroutineContext().ensureActive()

            val mangaName =
                file.name
                    ?.substringBeforeLast('.')
                    ?: "Unknown"

            val mangaID =
                repository.getOrRegisterManga(
                    mangaName = mangaName,
                    fileLocation = file.uri.toString(),
                )

            if (mangas.size >= AppSettings.ALLMANGASDisplayLIMIT) {
                continue
            }

            try {
                val cover =
                    CBZReader.getCover(
                        context,
                        file.uri,
                    ) ?: continue

                mangas.add(
                    MangaCardData(
                        mangaID = mangaID,
                        mangaName = mangaName,
                        cover = cover.asImageBitmap(),
                    ),
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(
                    "MyMangasScreen",
                    "Unable to load ${file.name}",
                    exception,
                )
            }
        }

        mangas
    }
}
