package com.gabriel.komiunku.ui.ViewModels

import android.content.Context
import com.gabriel.komiunku.BackEnd.MangaMerge
import com.gabriel.komiunku.BackEnd.MergeJournal
import com.gabriel.komiunku.BackEnd.MergeOptions
import com.gabriel.komiunku.BackEnd.MergePreview
import android.graphics.Bitmap
import com.gabriel.komiunku.BackEnd.LibraryBook
import com.gabriel.komiunku.BackEnd.PackageConversion
import com.gabriel.komiunku.BackEnd.PublicationInfo
import com.gabriel.komiunku.BackEnd.Versioning.*
import kotlinx.coroutines.sync.withLock
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gabriel.komiunku.BackEnd.CBZReader
import com.gabriel.komiunku.BackEnd.ComicLibrary
import com.gabriel.komiunku.BackEnd.ComicInfoManager
import com.gabriel.komiunku.BackEnd.normalizeTags
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.BackEnd.MangaCover
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.DisplaySetting
import com.gabriel.komiunku.ui.Components.MangaCardData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
    val description: String? = null,
    val comicInfoLocation: String? = null,
    val parent: String? = null,
    val info: PublicationInfo = PublicationInfo(),
)

data class LibraryState(
    val aliasesByManga: Map<Long, List<String>> = emptyMap(),
    val tagsByManga: Map<Long, Set<String>> = emptyMap(),
    val continueReading: List<MangaCardData> = emptyList(),
    val mangas: List<MangaCardData> = emptyList(),
    val longestUnread: List<MangaCardData> = emptyList(),
    val oldestUpdates: List<MangaCardData> = emptyList(),
    val catalogue: List<MangaCatalogueEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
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

    private val lock = VersionStore.lock
    private val coversCache = object : android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    internal suspend fun <T> storage(
        context: Context, refresh: Boolean = false,
        action: com.gabriel.komiunku.BackEnd.BinOperations.() -> T,
    ): T = withContext(Dispatchers.IO + NonCancellable) {
        val app = context.applicationContext
        val root = checkNotNull(AppSettings.getMainFolder(app)) { "Choose a main folder first." }
        lock.withLock {
            MergeJournal(app, root).recover()
            val result = com.gabriel.komiunku.BackEnd.BinOperations(app, root).action()
            if (refresh && root == loadedFolder) {
                coversCache.evictAll()
                _state.value = loadMangaCards(app, root)
            }
            result
        }
    }

    internal suspend fun previewMerge(context: Context, destination: Long, source: Long): MergePreview =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val catalogue = state.value.catalogue
                MangaMerge(context.applicationContext, checkNotNull(loadedFolder)).preview(
                    catalogue.single { it.mangaID == destination }, catalogue.single { it.mangaID == source },
                )
            }
        }

    internal suspend fun merge(context: Context, preview: MergePreview, options: MergeOptions) =
        withContext(NonCancellable) {
            val app = context.applicationContext
            lock.withLock {
                val root = checkNotNull(loadedFolder)
                val catalogue = state.value.catalogue
                withContext(Dispatchers.IO) {
                    MangaMerge(app, root).execute(
                        catalogue.single { it.mangaID == preview.destination.id },
                        catalogue.single { it.mangaID == preview.source.id }, preview, options,
                    )
                }
                coversCache.evictAll()
                val updated = loadMangaCards(app, root)
                if (loadedFolder == root) { _state.value = updated }
            }
        }

    suspend fun changeMangaTags(context: Context, mangaID: Long, tags: Set<String>) {
        refresh(context, mangaID, transform = { ComicInfoManager.rewriteTags(it, normalizeTags(tags)) })
    }

    suspend fun changeMangaNames(
        context: Context, mangaID: Long, officialName: String, alternativeNames: List<String>,
    ) {
        require(officialName.isNotBlank() && officialName !in alternativeNames)
        require(alternativeNames.none { it.isBlank() } && alternativeNames.distinct() == alternativeNames)
        refresh(context, mangaID, transform = {
            ComicInfoManager.rewriteNames(it, officialName, alternativeNames)
        })
    }

    suspend fun changeInfo(context: Context, id: Long, info: PublicationInfo, summary: String) {
        refresh(context, id, transform = { ComicInfoManager.rewriteInfo(it, info, summary) })
    }

    suspend fun changeCover(context: Context, mangaID: Long, preview: Bitmap) {
        refresh(context, mangaID, preview)
    }

    private fun LibraryBook.entry(id: Long, revision: Int = 0) = MangaCatalogueEntry(
        mangaID = id, mangaName = name, fileLocation = chapters.first().location,
        coverLocation = cover, mangaFolder = location.takeIf { comicInfoLocation != null },
        coverRevision = revision, chapterCount = chapters.size, lastUpdated = lastUpdated,
        description = description, comicInfoLocation = comicInfoLocation, parent = parent, info = info,
    )

    suspend fun refresh(
        context: Context, id: Long, preview: Bitmap? = null,
        transform: ((ByteArray) -> ByteArray)? = null,
    ) = withContext(NonCancellable) {
        lock.withLock {
            val root = checkNotNull(loadedFolder)
            val state = _state.value
            val entry = state.catalogue.first { it.mangaID == id }
            val app = context.applicationContext
            check(AppSettings.getMainFolder(app) == root)
            val conversion = PackageConversion(app, root)
            val book = withContext(Dispatchers.IO) {
                val repository = MangaRepository(app)
                MergeJournal(app, root).recover()
                val versions = VersionStore(app, root)
                versions.prepare()
                val folder = entry.mangaFolder
                if (folder == null) {
                    val parent = Uri.parse(checkNotNull(entry.parent))
                    val aliases = repository.getAlternativeNames(id)
                    val tags = state.tagsByManga[id].orEmpty()
                    if (transform == null && preview == null) {
                        val file = ComicLibrary.children(app, parent).single { it.uri.toString() == entry.fileLocation }
                        val chapter = com.gabriel.komiunku.BackEnd.ChapterFile(1, "1", entry.fileLocation,
                            com.gabriel.komiunku.BackEnd.ChapterHash.read(app, file, true))
                        LibraryBook(entry.mangaName, entry.fileLocation, listOf(chapter),
                            MangaCover.standaloneCovers(app, root)["$id.webp"],
                            tags = tags, lastUpdated = file.modified, alternativeNames = aliases.toSet(),
                            parent = entry.parent).also { repository.getOrRegisterManga(it, id) }
                    } else {
                        val before = LibraryBook(entry.mangaName, entry.fileLocation, emptyList(),
                            entry.coverLocation, tags = tags, alternativeNames = aliases.toSet())
                        versions.begin(id, before)
                        conversion.convert(id, entry.fileLocation, parent, entry.mangaName,
                            aliases, tags, entry.coverLocation, preview, transform ?: { it }).also { versions.finish(it) }
                    }
                } else {
                    val uri = Uri.parse(folder)
                    val original = ComicLibrary.reload(app, uri)
                    check(original.comicInfoLocation == entry.comicInfoLocation) { "XML changed location. Rescan." }
                    val editing = transform != null || preview != null
                    if (editing) { versions.begin(id, original) }
                    var result = original
                    fun importSaved() {
                        result = ComicLibrary.reload(app, uri, recover = false)
                        repository.getOrRegisterManga(result, id)
                    }
                    when {
                        transform != null -> ComicInfoManager.updateMetadata(
                            app, Uri.parse(entry.comicInfoLocation), ::importSaved, transform,
                        )
                        preview != null -> {
                            MangaCover.save(app, root, id, folder, original.cover, preview)
                            importSaved()
                        }
                        else -> { repository.getOrRegisterManga(original, id) }
                    }
                    if (editing) { versions.finish(result) }
                    result
                }.let { saved ->
                    saved.copy(lastUpdated = repository.timestamp(id))
                }
            }
            if (loadedFolder != root) { return@withLock }
            val updated = book.entry(id, entry.coverRevision + 1)
            coversCache.remove(cacheKey(entry))
            val card = loadPageCards(app, listOf(updated)).single()
            fun replace(cards: List<MangaCardData>) = cards.map {
                if (it.mangaID == id) { card } else { it }
            }
            val current = _state.value
            if (root == loadedFolder) {
                _state.value = current.copy(
                    errorMessage = conversion.warning,
                    catalogue = current.catalogue.map { if (it.mangaID == id) { updated } else { it } },
                    tagsByManga = current.tagsByManga + (id to book.tags),
                    aliasesByManga = current.aliasesByManga + (id to book.alternativeNames.toList()),
                    mangas = replace(current.mangas), continueReading = replace(current.continueReading),
                )
            }
        }
    }

    private fun cacheKey(entry: MangaCatalogueEntry) =
        "${entry.mangaID}:${entry.coverRevision}:${entry.fileLocation}:360x540"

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

        val sameRoot = loadedFolder == mainFolder
        if (sameRoot && (_state.value.isLoading || _state.value.isRefreshing)) {
            return
        }
        if (!forceRefresh && sameRoot && _state.value.errorMessage == null) {
            return
        }
        loadingJob?.cancel()
        loadedFolder = mainFolder
        val previous = if (sameRoot) { _state.value } else { LibraryState() }
        _state.value = previous.copy(
            isLoading = true,
            isRefreshing = forceRefresh,
            hasMainFolder = true,
            errorMessage = null,
        )
        loadingJob = viewModelScope.launch {
            try {
                lock.withLock {
                    coversCache.evictAll()
                    val versionError = withContext(Dispatchers.IO) {
                        MergeJournal(applicationContext, mainFolder).recover()
                        try {
                            VersionStore(applicationContext, mainFolder).prepare()
                            null
                        } catch (failure: Exception) {
                            Log.w("Library", "Versioning unavailable", failure)
                            "Versioning unavailable: ${failure.message}"
                        }
                    }
                    val scanned = loadMangaCards(applicationContext, mainFolder)
                    val loaded = if (versionError == null) { scanned } else {
                        scanned.copy(errorMessage = listOfNotNull(scanned.errorMessage, versionError).joinToString("\n"))
                    }
                    if (mainFolder == AppSettings.getMainFolder(applicationContext)) {
                        _state.value = loaded.copy(isRefreshing = forceRefresh)
                        refreshReadingHistory(applicationContext)
                        _state.value = _state.value.copy(isRefreshing = false)
                    } else {
                        loadLibrary(applicationContext)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = failure.message ?: "Unable to load library.",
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

    private suspend fun buildSections(
        context: Context,
        base: LibraryState,
        day: java.time.LocalDate,
    ): LibraryState = withContext(Dispatchers.IO) {
        fun limit(key: DisplaySetting) = AppSettings.getDisplaySetting(context, key)
        val dates = MangaRepository(context).shelfDates()
        val grid = dailySuggestions(base.catalogue, day, limit(DisplaySetting.SUGGESTIONS_LIMIT))
        val rowLimit = limit(DisplaySetting.CONTINUE_READING_LIMIT)
        val unread = oldestFirst(base.catalogue, dates, true, rowLimit)
        val outdated = oldestFirst(base.catalogue, dates, false, rowLimit)
        val selected = (grid + unread + outdated).distinctBy { it.mangaID }
        val cards = loadPageCards(context, selected).associateBy { it.mangaID }
        fun resolve(items: List<MangaCatalogueEntry>) = items.mapNotNull { cards[it.mangaID] }
        base.copy(
            mangas = resolve(grid),
            longestUnread = resolve(unread),
            oldestUpdates = resolve(outdated),
        )
    }

    suspend fun refreshSections(context: Context) {
        try {
            refreshLocked(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w("LibraryViewModel", "Could not refresh sections", failure)
        }
    }

    private suspend fun refreshLocked(context: Context) {
        lock.withLock {
            val base = _state.value
            if (base.catalogue.isEmpty() || base.isLoading || base.isRefreshing) { return@withLock }
            val root = loadedFolder
            val result = buildSections(context, base, java.time.LocalDate.now())
            val current = _state.value
            if (root == loadedFolder && current.catalogue == base.catalogue && !current.isLoading) {
                _state.value = current.copy(
                    mangas = result.mangas,
                    longestUnread = result.longestUnread,
                    oldestUpdates = result.oldestUpdates,
                )
            }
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
                    val key = cacheKey(entry)
                    val cover = coversCache.get(key) ?: CBZReader.getCover(
                            context,
                            Uri.parse(entry.fileLocation),
                            entry.coverLocation?.let { Uri.parse(it) },
                        ).also { if (it != null) { coversCache.put(key, it) } }

                    cards.add(
                        MangaCardData(
                            mangaID = entry.mangaID,
                            mangaName = entry.mangaName,
                            cover = cover?.asImageBitmap(),
                        ),
                    )
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    cards.add(MangaCardData(entry.mangaID, entry.mangaName, null))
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
            val revision = (_state.value.catalogue.maxOfOrNull { it.coverRevision } ?: 0) + 1
            val covers = MangaCover.standaloneCovers(context, mainFolder)
            val savedNames = repository.getOfficialNames()
            val failedFolders = mutableSetOf<String>()
            val warnings = mutableListOf<String>()
            MainFolderManager.ensureNoMedia(context, mainFolder)?.let { warnings.add(it) }
            val scanned = ComicLibrary.scan(context, cbzDirectory) { uri, reason ->
                failedFolders.add(uri.toString())
                warnings.add(reason)
            }
            com.gabriel.komiunku.BackEnd.BinOperations(context, mainFolder).reconcile(scanned)
            check(scanned.isNotEmpty() || _state.value.catalogue.none { repository.location(it.mangaID) != null }) {
                warnings.firstOrNull() ?: "Scan returned no files. Check folder access and retry."
            }
            val conversion = PackageConversion(context, mainFolder)
            for (book in conversion.reconcile(scanned)) {
                currentCoroutineContext().ensureActive()
                val id = repository.getOrRegisterManga(book)
                val visible = if (book.comicInfoLocation == null) {
                    book.copy(name = savedNames[id] ?: book.name, cover = covers["$id.webp"])
                } else { book }
                catalogue.add(visible.copy(lastUpdated = repository.timestamp(id)).entry(id, revision))
            }

            val visibleIDs = catalogue.mapTo(mutableSetOf()) { it.mangaID }
            val previous = _state.value.catalogue
            for (entry in previous) {
                if ((entry.mangaFolder in failedFolders || entry.parent in failedFolders) &&
                    visibleIDs.add(entry.mangaID)) {
                    catalogue.add(entry)
                }
            }
            conversion.warning?.let { warnings.add(it) }
            val base = LibraryState(
                catalogue = catalogue,
                tagsByManga = repository.getTagsByManga(),
                aliasesByManga = repository.aliases(),
                errorMessage = warnings.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                hasMainFolder = true,
            )
            buildSections(context, base, java.time.LocalDate.now())
        }
}
