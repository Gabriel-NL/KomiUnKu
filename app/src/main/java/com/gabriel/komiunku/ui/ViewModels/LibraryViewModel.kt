package com.gabriel.komiunku.ui.ViewModels

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabriel.komiunku.BackEnd.CBZReader
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.Components.MangaCardData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ========== MODELS ==========

data class LibraryState(
    val mangas: List<MangaCardData> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val hasMainFolder: Boolean = false,
)

// ========== VIEW MODELS ==========

class LibraryViewModel : ViewModel() {
    // ========== STATE ==========

    private val _state = MutableStateFlow(LibraryState())

    val state: StateFlow<LibraryState> = _state.asStateFlow()

    private var loadedFolder: Uri? = null
    private var loadingJob: Job? = null

    // ========== ACTIONS ==========

    fun loadLibrary(
        context: Context,
        forceRefresh: Boolean = false,
    ) {
        val applicationContext = context.applicationContext
        val mainFolder = AppSettings.getMainFolder(applicationContext)

        if (mainFolder == null) {
            loadingJob?.cancel()
            loadedFolder = null
            _state.value = LibraryState()
            return
        }

        if (!forceRefresh && loadedFolder == mainFolder) {
            return
        }

        loadingJob?.cancel()
        loadedFolder = mainFolder

        _state.value =
            LibraryState(
                isLoading = true,
                hasMainFolder = true,
            )

        loadingJob =
            viewModelScope.launch {
                try {
                    val mangas =
                        loadMangaCards(
                            applicationContext,
                            mainFolder,
                        )

                    _state.value =
                        LibraryState(
                            mangas = mangas,
                            hasMainFolder = true,
                        )
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    loadedFolder = null

                    _state.value =
                        LibraryState(
                            hasMainFolder = true,
                            errorMessage =
                                exception.message
                                    ?: "Unable to load library.",
                        )
                }
            }
    }

    // ========== QUERIES ==========

    private suspend fun loadMangaCards(
        context: Context,
        mainFolder: Uri,
    ): List<MangaCardData> =
        withContext(Dispatchers.IO) {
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
                        "LibraryViewModel",
                        "Unable to load ${file.name}",
                        exception,
                    )
                }
            }

            mangas
        }
}
