package com.gabriel.komiunku.ui.Screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import com.gabriel.komiunku.ui.Components.MangaRow
import com.gabriel.komiunku.ui.Components.EditInfoDialog
import com.gabriel.komiunku.BackEnd.PublicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.ui.Components.MangaCardData
import com.gabriel.komiunku.ui.Components.ManageNamesDialog
import com.gabriel.komiunku.ui.Components.EditTagsDialog
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel

import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.Database.ReadingPlan
import com.gabriel.komiunku.BackEnd.Database.ReadingTarget
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.DisplaySetting
import com.gabriel.komiunku.ui.Components.ChapterPages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.gabriel.komiunku.ui.Components.RefreshSurface
import com.gabriel.komiunku.ui.Components.RefreshMessage

// ========== ENUMS ==========

enum class ChapterSortOrder {
    LOWEST,
    NEWEST,
}

// ========== SCREENS ==========

@Composable
fun MangaDetailsScreen(
    binEntry: com.gabriel.komiunku.ui.ViewModels.MangaCatalogueEntry? = null,
    onBinned: (Long) -> Unit = {},
    onMerged: (Long) -> Unit,
    mangaID: Long,
    onBackClickEvent: () -> Unit,
    onSuggestion: (Long) -> Unit,
    libraryViewModel: LibraryViewModel = viewModel(),
) {
    // ========== STATE ==========

    val context = LocalContext.current

    val libraryState by libraryViewModel.state
        .collectAsStateWithLifecycle()

    val entry = binEntry ?: libraryState.catalogue.firstOrNull { it.mangaID == mangaID }
    val transfers = com.gabriel.komiunku.ui.Components.transferActions(
        mangaID, entry?.mangaName ?: "Manga", libraryViewModel,
    )
    val cached = libraryState.mangas.firstOrNull { it.mangaID == mangaID }
        ?: libraryState.continueReading.firstOrNull { it.mangaID == mangaID }
    var loaded by remember(entry) { mutableStateOf<MangaCardData?>(null) }
    var loadingCover by remember(entry) { mutableStateOf(entry != null && cached == null) }
    LaunchedEffect(entry, cached) {
        if (entry != null && cached == null) {
            loaded = libraryViewModel.loadPageCards(context, listOf(entry)).firstOrNull()
        }
        loadingCover = false
    }
    val manga = cached ?: loaded

    // ========== INITIALIZATION ==========

    LaunchedEffect(Unit) {
        libraryViewModel.loadLibrary(context)
    }

    val repository = remember { MangaRepository(context.applicationContext) }
    var plan by remember(mangaID) { mutableStateOf<ReadingPlan?>(null) }
    var alternativeNames by remember(mangaID) { mutableStateOf(emptyList<String>()) }
    val scope = rememberCoroutineScope()
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pulling by remember(mangaID) { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var anonymous by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf(emptyList<MangaCardData>()) }
    LaunchedEffect(libraryState.catalogue, libraryState.tagsByManga, mangaID) {
        if (binEntry != null) { return@LaunchedEffect }
        val tags = libraryState.tagsByManga
        val current = tags[mangaID].orEmpty()
        val matches = libraryState.catalogue.filter { it.mangaID != mangaID }
            .map { it to similarity(current, tags[it.mangaID].orEmpty()) }
            .filter { it.second > 0.0 }
            .sortedWith(compareByDescending<Pair<com.gabriel.komiunku.ui.ViewModels.MangaCatalogueEntry, Double>> {
                it.second
            }.thenBy { it.first.mangaName }.thenBy { it.first.mangaID })
        suggestions = libraryViewModel.loadPageCards(context, matches.take(10).map { it.first })
    }

    var chapterError by remember(mangaID) { mutableStateOf<String?>(null) }

    fun perform(fromPull: Boolean = false, action: suspend () -> Unit) {
        if (busy || binEntry != null) { return }
        busy = true
        pulling = fromPull
        message = null
        scope.launch {
            try {
                action()
                plan = withContext(Dispatchers.IO) { repository.getReadingPlan(mangaID) }
                chapterError = null
                anonymous = withContext(Dispatchers.IO) { repository.anonymous(mangaID) }
                libraryViewModel.refreshReadingHistory(context)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                message = failure.message ?: "Unable to update manga."
            } finally {
                pulling = false
                busy = false
            }
        }
    }

    var showTags by remember(mangaID) { mutableStateOf(false) }
    var savingTags by remember(mangaID) { mutableStateOf(false) }
    var tagsError by remember(mangaID) { mutableStateOf<String?>(null) }
    var showNames by remember(mangaID) { mutableStateOf(false) }
    var savingNames by remember(mangaID) { mutableStateOf(false) }
    var namesError by remember(mangaID) { mutableStateOf<String?>(null) }
    val openNames = {
        namesError = null
        showNames = true
    }
    var activeChapter by rememberSaveable(mangaID) { mutableStateOf<Int?>(null) }
    var activePage by rememberSaveable(mangaID) { mutableIntStateOf(1) }
    val chaptersPerPage = remember {
        AppSettings.getDisplaySetting(context, DisplaySetting.CHAPTERS_PER_PAGE).coerceAtLeast(1)
    }

    LaunchedEffect(mangaID, activeChapter == null, entry) {
        if (activeChapter == null || plan == null) {
            try {
                val (readingPlan, names) = withContext(Dispatchers.IO) {
                    repository.getReadingPlan(mangaID) to repository.getAlternativeNames(mangaID)
                }
                anonymous = withContext(Dispatchers.IO) { repository.anonymous(mangaID) }
                alternativeNames = names
                chapterError = null
                plan = readingPlan
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                chapterError = exception.message ?: "Unable to load chapters."
            }
        }
    }

    val currentPlan = plan
    val chapter = currentPlan?.chapters?.find { it.chapterID == activeChapter }
    if (chapter != null) {
        key(mangaID, chapter.chapterID) {
            ReaderScreen(
                readOnly = binEntry != null,
                mangaID = mangaID,
                title = manga?.mangaName ?: "Reader",
                chapter = chapter,
                chapters = currentPlan.chapters,
                initialPage = activePage,
                onChangeCover = { preview ->
                    libraryViewModel.changeCover(context.applicationContext, mangaID, preview)
                },
                onChapter = { next ->
                    activePage = 1
                    activeChapter = next.chapterID
                },
                onBackClickEvent = { activeChapter = null },
            )
        }
        return
    }

    BackHandler {
        onBackClickEvent()
    }

    // ========== LAYOUT ==========

    if (showInfo && entry != null) {
        EditInfoDialog(entry.info, entry.description, busy, message, { showInfo = false }) { info, summary ->
            perform {
                libraryViewModel.changeInfo(context, mangaID, info, summary)
                showInfo = false
            }
        }
    }
    var merging by remember(mangaID) { mutableStateOf(false) }
    if (merging && entry != null) {
        com.gabriel.komiunku.ui.Components.AddMangaChapterDialog(
            entry, libraryState.catalogue, libraryViewModel,
            onDismiss = { merging = false },
            onMerge = { preview, options ->
                merging = false
                perform {
                    libraryViewModel.merge(context, preview, options)
                    onMerged(preview.source.id)
                }
            },
        )
    }
    if (clear) {
        AlertDialog(
            onDismissRequest = { clear = false },
            title = { Text("Clear reading history?") },
            text = {
                Column {
                    Text("Remove the saved page and last opened date for this manga.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(reset, { reset = it })
                        Text("Also mark all chapters unread")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clear = false
                    perform { withContext(Dispatchers.IO) { repository.clearHistory(mangaID, reset) } }
                }) { Text("Clear") }
            },
            dismissButton = { TextButton({ clear = false }) { Text("Cancel") } },
        )
    }

    if (showTags && manga != null) {
        val availableTags = remember(libraryState.catalogue, libraryState.tagsByManga) {
            libraryState.catalogue.flatMapTo(mutableSetOf<String>()) {
                libraryState.tagsByManga[it.mangaID].orEmpty()
            }
        }
        EditTagsDialog(
            currentTags = libraryState.tagsByManga[mangaID].orEmpty(),
            availableTags = availableTags,
            isSaving = savingTags,
            errorMessage = tagsError,
            onDismissEvent = { showTags = false },
            onSaveTagsEvent = { tags ->
                savingTags = true
                tagsError = null
                scope.launch {
                    try {
                        libraryViewModel.changeMangaTags(context, mangaID, tags)
                        showTags = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        android.util.Log.e("MangaDetails", "Failed to save tags", failure)
                        tagsError = if (failure.suppressed.isNotEmpty()) {
                            "Save failed. Check ComicInfo.xml before trying again."
                        } else {
                            "Could not save tags. Check folder access and available space."
                        }
                    } finally {
                        savingTags = false
                    }
                }
            },
        )
    }

    if (showNames && manga != null) {
        ManageNamesDialog(
            officialName = manga.mangaName,
            alternativeNames = alternativeNames,
            isSaving = savingNames,
            errorMessage = namesError,
            onDismissEvent = { showNames = false },
            onSaveNamesEvent = { official, aliases ->
                savingNames = true
                namesError = null
                scope.launch {
                    try {
                        libraryViewModel.changeMangaNames(context, mangaID, official, aliases)
                        alternativeNames = aliases
                        showNames = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        android.util.Log.e("MangaDetails", "Failed to save names", failure)
                        namesError = if (failure.suppressed.isNotEmpty()) {
                            "Save failed. Check ComicInfo.xml before trying again."
                        } else {
                            "Could not save names. Check folder access and available space."
                        }
                    } finally {
                        savingNames = false
                    }
                }
            },
        )
    }

    RefreshSurface(
        refreshing = pulling,
        enabled = binEntry == null && entry != null && !busy && !libraryState.isLoading && !libraryState.isRefreshing,
        onRefresh = {
            perform(fromPull = true) {
                libraryViewModel.refresh(context, mangaID)
            }
        },
    ) {
        Column(
            modifier = DetailsStyle.container,
        ) {
            if (binEntry != null) { Text("In bin · Read only") }
            DetailsHeader(
                transfers = transfers,
                readOnly = binEntry != null,
                onBin = {
                    perform {
                        libraryViewModel.storage(context, true) { move(mangaID) }
                        onBinned(mangaID)
                    }
                },
                onMerge = { merging = true },
                onBackClickEvent = onBackClickEvent,
                anonymous = anonymous,
                onEdit = {
                    message = null
                    showInfo = true
                },
                onClear = {
                    reset = false
                    clear = true
                },
                onAnonymous = {
                    perform { withContext(Dispatchers.IO) { repository.setAnonymous(mangaID, !anonymous) } }
                },
                canEditMetadata = !busy && manga != null && entry != null && currentPlan != null && chapterError == null,
                onEditTagsEvent = {
                    tagsError = null
                    showTags = true
                },
                onManageNamesEvent = openNames,
            )

            if (busy && !pulling) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (message != null) { Text(message.orEmpty(), color = MaterialTheme.colorScheme.error) }
            if (chapterError != null) {
                RefreshMessage(chapterError.orEmpty())
            } else if (manga != null && currentPlan != null) {
                MangaDetailsContent(
                    manga = manga,
                    plan = currentPlan,
                    chaptersPerPage = chaptersPerPage,
                    tags = libraryState.tagsByManga[mangaID].orEmpty(),
                    alternativeNames = alternativeNames,
                    description = entry?.description,
                    info = entry?.info ?: PublicationInfo(),
                    suggestions = if (binEntry == null) { suggestions } else { emptyList() },
                    onSuggestion = onSuggestion,
                    onMark = if (binEntry != null) { null } else { { chapterID, read ->
                        perform { withContext(Dispatchers.IO) { repository.markChapter(mangaID, chapterID, read) } }
                    } },
                    onManageNamesEvent = if (binEntry == null) { openNames } else { null },
                ) { target ->
                    if (!busy) {
                        activePage = target.page
                        activeChapter = target.chapter.chapterID
                    }
                }
            } else if (libraryState.isLoading || loadingCover || currentPlan == null) {
                CircularProgressIndicator()
            } else {
                RefreshMessage("Manga unavailable.")
            }
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun MangaDetailsContent(
    manga: MangaCardData,
    plan: ReadingPlan,
    chaptersPerPage: Int,
    tags: Set<String>,
    alternativeNames: List<String>,
    description: String?,
    info: PublicationInfo,
    suggestions: List<MangaCardData>,
    onSuggestion: (Long) -> Unit,
    onMark: ((Int, Boolean) -> Unit)?,
    onManageNamesEvent: (() -> Unit)?,
    onRead: (ReadingTarget) -> Unit,
) {
    Column(
        modifier =
            DetailsStyle.content
                .verticalScroll(rememberScrollState()),
        verticalArrangement = DetailsStyle.spacing,
    ) {
        MangaInformation(manga, info, plan.chapters.size, alternativeNames, onManageNamesEvent)

        MangaDescription(description = description)

        MangaTags(tags = tags)

        if (plan.chapters.isNotEmpty()) {
            Text("${plan.chapters.count { it.isRead }} of ${plan.chapters.size} chapters read")
        }
        ReadingControls(plan, onRead)

        HorizontalDivider()

        ChaptersSection(plan, chaptersPerPage, onMark, onRead)

        HorizontalDivider()

        if (suggestions.isNotEmpty()) {
            Text("Suggestions", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            MangaRow(suggestions, onSuggestion)
        }
    }
}

@Composable
private fun DetailsHeader(
    transfers: Triple<() -> Unit, () -> Unit, () -> Unit>,
    readOnly: Boolean,
    onBin: () -> Unit,
    onMerge: () -> Unit,
    onBackClickEvent: () -> Unit,
    canEditMetadata: Boolean,
    anonymous: Boolean,
    onEdit: () -> Unit,
    onClear: () -> Unit,
    onAnonymous: () -> Unit,
    onEditTagsEvent: () -> Unit,
    onManageNamesEvent: () -> Unit,
) {
    var menuExpanded by remember {
        mutableStateOf(false)
    }

    Row(
        modifier = DetailsStyle.header,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onBackClickEvent,
        ) {
            Text(
                text = "←",
                fontSize = 24.sp,
            )
        }

        Text(
            text = "Manga Details",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )

        Box {
            IconButton(
                enabled = !readOnly,
                onClick = {
                    menuExpanded = true
                },
            ) {
                Text(
                    text = "⋮",
                    fontSize = 28.sp,
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = {
                    menuExpanded = false
                },
            ) {
                DropdownMenuItem(
                    text = { Text("Edit tags") },
                    enabled = canEditMetadata,
                    onClick = {
                        menuExpanded = false
                        onEditTagsEvent()
                    },
                )

                DropdownMenuItem(
                    text = { Text("Edit info") },
                    onClick = {
                        menuExpanded = false
                        onEdit()
                    },
                    enabled = canEditMetadata,
                )

                DropdownMenuItem(
                    text = { Text("Manage names") },
                    enabled = canEditMetadata,
                    onClick = {
                        menuExpanded = false
                        onManageNamesEvent()
                    },
                )

                DropdownMenuItem(
                    text = { Text("Import data") },
                    enabled = canEditMetadata,
                    onClick = { menuExpanded = false; transfers.first() },
                )
                DropdownMenuItem(
                    text = { Text("Export data") },
                    enabled = canEditMetadata,
                    onClick = { menuExpanded = false; transfers.second() },
                )
                DropdownMenuItem(
                    text = { Text("Restore import backup") },
                    enabled = canEditMetadata,
                    onClick = { menuExpanded = false; transfers.third() },
                )
                DropdownMenuItem(
                    text = { Text("Move to bin") },
                    enabled = canEditMetadata,
                    onClick = { menuExpanded = false; onBin() },
                )
                DropdownMenuItem(
                    text = { Text("Add manga as chapter") },
                    enabled = canEditMetadata,
                    onClick = {
                        menuExpanded = false
                        onMerge()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Clear reading history") },
                    onClick = {
                        menuExpanded = false
                        onClear()
                    },
                    enabled = canEditMetadata,
                )

                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text("Anonymous mode") },
                    trailingIcon = {
                        Checkbox(
                            checked = anonymous,
                            onCheckedChange = null,
                            enabled = canEditMetadata,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onAnonymous()
                    },
                    enabled = canEditMetadata,
                )
            }
        }
    }
}

@Composable
private fun MangaInformation(
    manga: MangaCardData,
    info: PublicationInfo,
    chapterCount: Int,
    alternativeNames: List<String>,
    onManageNamesEvent: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (manga.cover == null) {
            Box(DetailsStyle.cover.background(androidx.compose.ui.graphics.Color.Gray))
        } else {
            Image(
                bitmap = manga.cover,
                contentDescription = manga.mangaName,
                modifier = DetailsStyle.cover,
                contentScale = ContentScale.Crop,
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = manga.mangaName,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )

            val aliasCount = alternativeNames.count { it != manga.mangaName }
            if (aliasCount > 0) {
                TextButton(enabled = onManageNamesEvent != null, onClick = { onManageNamesEvent?.invoke() }) {
                    Text("View alternative names ($aliasCount)")
                }
            }

            Text("Author: ${info.author.ifBlank { "Unknown" }}")
            Text("Artist: ${info.artist.ifBlank { "Unknown" }}")
            Text("Status: ${info.status.label}")
            Text("Chapters: $chapterCount")
        }
    }
}

@Composable
private fun MangaDescription(description: String?) {
    Column {
        Text(
            text = "Description",
            fontWeight = FontWeight.Bold,
        )

        Text(text = description ?: "No description available.")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MangaTags(tags: Set<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Tags",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        if (tags.isEmpty()) {
            Text(
                text = "No tags available.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (tag in tags.sorted()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = tag,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadingControls(plan: ReadingPlan, onRead: (ReadingTarget) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedButton(
            onClick = { plan.first?.let(onRead) },
            enabled = plan.first != null,
            modifier = Modifier.weight(0.7f),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("First")
        }

        OutlinedButton(
            onClick = { plan.lastUnread?.let(onRead) },
            enabled = plan.lastUnread != null,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("Last unread")
        }

        Button(
            onClick = { plan.resume?.let(onRead) },
            enabled = plan.resume != null,
            modifier = Modifier.weight(1.4f),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("Continue reading")
        }
    }
}

@Composable
private fun ChaptersSection(
    plan: ReadingPlan,
    chaptersPerPage: Int,
    onMark: ((Int, Boolean) -> Unit)?,
    onRead: (ReadingTarget) -> Unit,
) {
    var sortOrder by rememberSaveable {
        mutableStateOf(ChapterSortOrder.LOWEST)
    }

    val sortLabel =
        when (sortOrder) {
            ChapterSortOrder.LOWEST -> {
                "Lowest"
            }

            ChapterSortOrder.NEWEST -> {
                "Newest"
            }
        }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Chapters",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )

            TextButton(
                onClick = {
                    if (sortOrder == ChapterSortOrder.LOWEST) {
                        sortOrder = ChapterSortOrder.NEWEST
                    } else {
                        sortOrder = ChapterSortOrder.LOWEST
                    }
                },
            ) {
                Text("Sort by: $sortLabel")
            }
        }

        ChapterPages(plan, chaptersPerPage, sortOrder == ChapterSortOrder.NEWEST, onMark, onRead)
    }
}

internal fun similarity(a: Set<String>, b: Set<String>): Double {
    val common = a.intersect(b).size
    if (common == 0) { return 0.0 }
    return common.toDouble() / a.union(b).size
}

// ========== STYLES ==========

private object DetailsStyle {
    val container = Modifier.fillMaxSize()

    val header =
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)

    val content =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)

    val cover =
        Modifier
            .width(130.dp)
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(12.dp))

    val spacing = Arrangement.spacedBy(16.dp)
}
