package com.gabriel.komiunku.ui.ViewModels

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabriel.komiunku.BackEnd.CBZReader
import com.gabriel.komiunku.BackEnd.ComicLibrary
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.BackEnd.MangaCover
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.DisplaySetting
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

data class MangaCatalogueEntry(
    val mangaID: Long,
    val mangaName: String,
    val fileLocation: String,
    val coverLocation: String? = null,
    val mangaFolder: String? = null,
    val coverRevision: Int = 0,
    val chapterCount: Int = 1,
    val lastUpdated: Long = 0L,
)

data class LibraryState(
    val tagsByManga: Map<Long, Set<String>> = emptyMap(),
    val continueReading: List<MangaCardData> = emptyList(),
    val mangas: List<MangaCardData> = emptyList(),
    val catalogue: List<MangaCatalogueEntry> = emptyList(),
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

    suspend fun changeCover(context: Context, mangaID: Long, preview: Bitmap) {
        val root = checkNotNull(loadedFolder)
        val entry = _state.value.catalogue.first { it.mangaID == mangaID }
        val location = withContext(Dispatchers.IO) {
            MangaCover.save(context, root, mangaID, entry.mangaFolder, entry.coverLocation, preview)
        }
        val state = _state.value
        val image = preview.asImageBitmap()
        fun refresh(cards: List<MangaCardData>) = cards.map {
            if (it.mangaID == mangaID) it.copy(cover = image) else it
        }
        _state.value = state.copy(
            catalogue = state.catalogue.map {
                if (it.mangaID == mangaID) {
                    it.copy(coverLocation = location, coverRevision = it.coverRevision + 1)
                } else {
                    it
                }
            },
            mangas = refresh(state.mangas),
            continueReading = refresh(state.continueReading),
        )
    }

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
                    _state.value =
                        loadMangaCards(
                            applicationContext,
                            mainFolder,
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

    suspend fun readingOrder(context: Context, entries: List<MangaCatalogueEntry>): Map<Long, Int> =
        withContext(Dispatchers.IO) {
            val ids = entries.mapTo(mutableSetOf()) { it.mangaID }
            MangaRepository(context).getReadingHistory(ids.size, ids)
                .withIndex().associate { it.value to it.index }
        }

    suspend fun refreshReadingHistory(context: Context) {
        val library = _state.value
        if (library.catalogue.isEmpty()) {
            return
        }

        try {
            val recent =
                withContext(Dispatchers.IO) {
                    val limit =
                        AppSettings.getDisplaySetting(
                            context,
                            DisplaySetting.CONTINUE_READING_LIMIT,
                        )
                    val catalogueIDs = library.catalogue.mapTo(mutableSetOf()) { it.mangaID }
                    val ids = MangaRepository(context).getReadingHistory(limit, catalogueIDs)
                    val cards =
                        (library.continueReading + library.mangas).associateBy { it.mangaID }
                    val missing = ids.toSet() - cards.keys
                    if (missing.isEmpty()) {
                        ids.mapNotNull(cards::get)
                    } else {
                        val entries = library.catalogue.filter { it.mangaID in missing }
                        val loaded = loadPageCards(context, entries).associateBy { it.mangaID }
                        ids.mapNotNull { cards[it] ?: loaded[it] }
                    }
                }
            if (_state.value === library) {
                _state.value = library.copy(continueReading = recent)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w("LibraryViewModel", "Unable to load reading history", exception)
        }
    }

    suspend fun loadPageCards(
        context: Context,
        entries: List<MangaCatalogueEntry>,
        limit: Int = entries.size,
    ): List<MangaCardData> =
        withContext(Dispatchers.IO) {
            val cards = mutableListOf<MangaCardData>()

            for (entry in entries) {
                if (cards.size >= limit) {
                    break
                }
                currentCoroutineContext().ensureActive()

                try {
                    val cover =
                        CBZReader.getCover(
                            context,
                            Uri.parse(entry.fileLocation),
                            entry.coverLocation?.let { Uri.parse(it) },
                        ) ?: continue

                    cards.add(
                        MangaCardData(
                            mangaID = entry.mangaID,
                            mangaName = entry.mangaName,
                            cover = cover.asImageBitmap(),
                        ),
                    )
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    Log.w(
                        "LibraryViewModel",
                        "Unable to load ${entry.mangaName}",
                        exception,
                    )
                }
            }

            cards
        }

    private suspend fun loadMangaCards(
        context: Context,
        mainFolder: Uri,
    ): LibraryState =
        withContext(Dispatchers.IO) {
            val cbzDirectory =
                MainFolderManager.getOrCreateCBZDirectory(
                    context,
                    mainFolder,
                )

            val catalogue = mutableListOf<MangaCatalogueEntry>()
            val repository = MangaRepository(context)
            val covers = MangaCover.standaloneCovers(context, mainFolder)
            for (book in ComicLibrary.scan(context, cbzDirectory)) {
                currentCoroutineContext().ensureActive()
                val id = repository.getOrRegisterManga(book)
                val folder = book.location.takeIf { it != book.chapters.first().location }
                catalogue.add(
                    MangaCatalogueEntry(
                        mangaID = id,
                        mangaName = book.name,
                        fileLocation = book.chapters.first().location,
                        coverLocation = if (folder == null) covers["$id.webp"] else book.cover,
                        mangaFolder = folder,
                        chapterCount = book.chapters.size,
                        lastUpdated = book.lastUpdated,
                    ),
                )
            }

            LibraryState(
                mangas = loadPageCards(context, catalogue, AppSettings.ALLMANGASDisplayLIMIT),
                catalogue = catalogue,
                tagsByManga = repository.getTagsByManga(),
                hasMainFolder = true,
            )
        }
}
