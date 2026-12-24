package com.gabriel.komiunku.ui.Screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.ui.Components.MangaCardData
import com.gabriel.komiunku.ui.Components.PaginationControls
import com.gabriel.komiunku.ui.Components.mangaGridItems
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel
import com.gabriel.komiunku.ui.ViewModels.MangaCatalogueEntry
import kotlinx.coroutines.CancellationException
import com.gabriel.komiunku.ui.Components.RefreshSurface
import com.gabriel.komiunku.ui.Components.RefreshMessage

internal fun String.searchKey() =
    java.text.Normalizer.normalize(trim(), java.text.Normalizer.Form.NFKC)
        .lowercase(java.util.Locale.ROOT)

internal fun matchesQuery(title: String, aliases: List<String>, needle: String): Boolean =
    needle.isEmpty() || title.searchKey().contains(needle) || aliases.any { it.searchKey().contains(needle) }

private const val MANGAS_PER_PAGE = 30

internal enum class MangaSort(val label: String) {
    NAME("Name"),
    CHAPTERS("Chapters"),
    UPDATES("Updates"),
    RECENT("Recent"),
}

internal fun List<MangaCatalogueEntry>.sortedCatalogue(
    mode: MangaSort,
    recent: Map<Long, Int>,
): List<MangaCatalogueEntry> {
    val byName = compareBy<MangaCatalogueEntry, String>(String.CASE_INSENSITIVE_ORDER) { it.mangaName }
        .thenBy { it.mangaID }
    val order = when (mode) {
        MangaSort.NAME -> byName
        MangaSort.CHAPTERS -> compareByDescending<MangaCatalogueEntry> { it.chapterCount }.then(byName)
        MangaSort.UPDATES -> compareByDescending<MangaCatalogueEntry> { it.lastUpdated }.then(byName)
        MangaSort.RECENT -> compareBy<MangaCatalogueEntry> { recent[it.mangaID] ?: Int.MAX_VALUE }.then(byName)
    }
    return sortedWith(order)
}

internal enum class TagMode { INCLUDE, EXCLUDE }

internal fun Map<String, TagMode>.cycle(tag: String): Map<String, TagMode> =
    when (this[tag]) {
        null -> this + (tag to TagMode.INCLUDE)
        TagMode.INCLUDE -> this + (tag to TagMode.EXCLUDE)
        TagMode.EXCLUDE -> this - tag
    }

internal fun Map<String, TagMode>.matchesTags(tags: Set<String>): Boolean =
    all { (tag, mode) -> (tag in tags) == (mode == TagMode.INCLUDE) }

internal fun Map<String, TagMode>.availableFilters(tags: Set<String>): Map<String, TagMode> =
    filterKeys { it in tags }

internal fun authorOptions(credits: List<String>): Map<String, String> =
    credits.map { it.trim() }.filter { it.isNotBlank() }
        .distinctBy { it.searchKey() }
        .sortedBy { it.searchKey() }
        .associateBy { it.searchKey() }

internal fun Map<String, TagMode>.matchesAuthor(credit: String): Boolean =
    when (this[credit.searchKey()]) {
        TagMode.INCLUDE -> true
        TagMode.EXCLUDE -> false
        null -> TagMode.INCLUDE !in values
    }

// ========== SCREENS ==========

@Composable
fun AllMangasScreen(
    libraryViewModel: LibraryViewModel = viewModel(),
    onMangaCardClickEvent: (Long) -> Unit,
    onBackClickEvent: () -> Unit,
) {
    val libraryState by libraryViewModel.state
        .collectAsStateWithLifecycle()
    val tags = remember(libraryState.catalogue, libraryState.tagsByManga) {
        libraryState.catalogue.flatMap { libraryState.tagsByManga[it.mangaID].orEmpty() }
            .distinct().sorted().associateWith { it }
    }
    val authors = remember(libraryState.catalogue) {
        authorOptions(libraryState.catalogue.map { it.info.author })
    }
    var query by rememberSaveable { mutableStateOf("") }
    var applied by rememberSaveable { mutableStateOf(hashMapOf<String, TagMode>()) }
    var appliedAuthors by rememberSaveable { mutableStateOf(hashMapOf<String, TagMode>()) }
    var sort by rememberSaveable { mutableStateOf(MangaSort.NAME) }
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(appContext) { libraryViewModel.loadLibrary(appContext) }
    val recent by produceState<Map<Long, Int>?>(null, sort, libraryState.catalogue) {
        if (sort == MangaSort.RECENT) {
            try {
                value = libraryViewModel.readingOrder(appContext, libraryState.catalogue)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("AllMangas", "Unable to read history", error)
                android.widget.Toast.makeText(appContext, "Reading history unavailable", android.widget.Toast.LENGTH_SHORT).show()
                value = emptyMap()
            }
        } else {
            value = null
        }
    }
    val catalogue = remember(libraryState.catalogue, libraryState.tagsByManga, libraryState.aliasesByManga, query, applied, appliedAuthors, sort, recent) {
        val needle = query.searchKey()
        libraryState.catalogue.filter {
            matchesQuery(it.mangaName, libraryState.aliasesByManga[it.mangaID].orEmpty(), needle) &&
                applied.matchesTags(libraryState.tagsByManga[it.mangaID].orEmpty()) &&
                appliedAuthors.matchesAuthor(it.info.author)
        }.sortedCatalogue(sort, recent.orEmpty())
    }

    val pagerState =
        rememberPagerState(
            initialPage = 0,
            pageCount = {
                ((catalogue.size + MANGAS_PER_PAGE - 1) / MANGAS_PER_PAGE)
                    .coerceAtLeast(1)
            },
        )
    LaunchedEffect(tags, authors, libraryState.isLoading, libraryState.hasMainFolder, libraryState.errorMessage) {
        if (!libraryState.isLoading && libraryState.hasMainFolder && libraryState.errorMessage == null) {
            val valid = applied.availableFilters(tags.keys)
            val validAuthors = appliedAuthors.availableFilters(authors.keys)
            if (valid.size != applied.size || validAuthors.size != appliedAuthors.size) {
                applied = HashMap(valid)
                appliedAuthors = HashMap(validAuthors)
                pagerState.requestScrollToPage(0)
            }
        }
    }
    BackHandler {
        onBackClickEvent()
    }

    RefreshSurface(
        refreshing = libraryState.isRefreshing,
        enabled = libraryState.hasMainFolder && !libraryState.isLoading,
        onRefresh = { libraryViewModel.loadLibrary(appContext, forceRefresh = true) },
    ) {
        Column(
            modifier = AllMangasStyle.container,
        ) {
            Header(
                onBackClickEvent = onBackClickEvent,
            )

            OutlinedTextField(
                value = query,
                onValueChange = {
                    pagerState.requestScrollToPage(0)
                    query = it
                },
                label = { Text("Search titles and alternative names") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        TextButton({
                            pagerState.requestScrollToPage(0)
                            query = ""
                        }) { Text("Clear") }
                    }
                },
            )
            OrganizationOptions(tags, applied, authors, appliedAuthors, sort, onSort = { mode ->
                if (mode != sort) {
                    pagerState.requestScrollToPage(0)
                    sort = mode
                }
            }, onApply = { selection ->
                if (selection != applied) {
                    pagerState.requestScrollToPage(0)
                    applied = HashMap(selection)
                }
            }, onApplyAuthors = { selection ->
                if (selection != appliedAuthors) {
                    pagerState.requestScrollToPage(0)
                    appliedAuthors = HashMap(selection)
                }
            })

            if (catalogue.isEmpty()) {
                when {
                    !libraryState.hasMainFolder -> Text("Select a main folder in Settings.")
                    libraryState.isLoading && !libraryState.isRefreshing -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    else -> {
                        val fallback = if (query.isNotBlank() || applied.isNotEmpty() || appliedAuthors.isNotEmpty()) {
                            "No manga match these filters."
                        } else {
                            "No manga found. Pull down to scan."
                        }
                        RefreshMessage(libraryState.errorMessage ?: fallback)
                    }
                }
                return@Column
            }
            if (libraryState.errorMessage != null) {
                Text(libraryState.errorMessage.orEmpty())
            }

            HorizontalPager(
                state = pagerState,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
            ) { page ->
                val gridState = key(query, applied, appliedAuthors, sort) { rememberLazyGridState() }
                val context = LocalContext.current
                val entries =
                    remember(catalogue, page) {
                        val start = (page * MANGAS_PER_PAGE).coerceAtMost(catalogue.size)
                        catalogue.subList(start, minOf(start + MANGAS_PER_PAGE, catalogue.size))
                    }
                val waitingForHistory = sort == MangaSort.RECENT && recent == null
                val cards by produceState<List<MangaCardData>?>(
                    initialValue = null,
                    key1 = entries,
                    key2 = waitingForHistory,
                ) {
                    if (!libraryState.isRefreshing) { value = null }
                    if (!waitingForHistory) {
                        value = libraryViewModel.loadPageCards(context, entries)
                    }
                }

                val loadedCards = cards
                if (waitingForHistory || loadedCards == null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        mangaGridItems(
                            mangas = loadedCards,
                            onMangaCardClickEvent = onMangaCardClickEvent,
                        )
                    }
                }
            }

            PaginationControls(
                pagerState = pagerState,
            )
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun Header(onBackClickEvent: () -> Unit) {
    Row(
        modifier = AllMangasStyle.header,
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
            text = "All Mangas",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrganizationOptions(
    tags: Map<String, String>,
    applied: Map<String, TagMode>,
    authors: Map<String, String>,
    appliedAuthors: Map<String, TagMode>,
    sort: MangaSort,
    onSort: (MangaSort) -> Unit,
    onApply: (Map<String, TagMode>) -> Unit,
    onApplyAuthors: (Map<String, TagMode>) -> Unit,
) {
    FlowRow(
        modifier = AllMangasStyle.options,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SortMenu(sort, onSort)

        FilterMenu("Filter", "No tags available in this library.", tags, applied, onApply)
        FilterMenu("Author", "No authors available in this library.", authors, appliedAuthors, onApplyAuthors)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SortMenu(applied: MangaSort, onApply: (MangaSort) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(applied) }
    Box {
        OutlinedButton(
            onClick = {
                draft = applied
                expanded = true
            },
            shape = RectangleShape,
            border = null,
        ) {
            Text("Sort: ${applied.label} ▼")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(272.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
                    for (mode in MangaSort.entries) {
                        FilterChip(
                            selected = draft == mode,
                            onClick = { draft = mode },
                            label = { Text(mode.label) },
                        )
                    }
                }
                HorizontalDivider()
                Button(
                    modifier = Modifier.align(Alignment.End),
                    onClick = {
                        onApply(draft)
                        expanded = false
                    },
                ) { Text("Apply") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterMenu(
    title: String,
    emptyMessage: String,
    options: Map<String, String>,
    applied: Map<String, TagMode>,
    onApply: (Map<String, TagMode>) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(applied) }
    Box {
        OutlinedButton(
            onClick = {
                draft = applied
                expanded = true
            },
            shape = RectangleShape,
            border = null,
        ) {
            Text(if (applied.isEmpty()) "$title ▼" else "$title (${applied.size}) ▼")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(320.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                if (options.isEmpty()) {
                    Text(emptyMessage)
                } else {
                    Text("Tap to cycle: + Include, − Exclude, Clear")
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((key, name) in options) {
                            val mode = draft[key]
                            val label = when (mode) {
                                TagMode.INCLUDE -> "+ $name"
                                TagMode.EXCLUDE -> "− $name"
                                null -> name
                            }
                            FilterChip(
                                selected = mode != null,
                                onClick = { draft = draft.cycle(key) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (mode == TagMode.EXCLUDE) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                ),
                            )
                        }
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { draft = emptyMap() }) { Text("Clear all") }
                    Button(onClick = {
                        onApply(draft)
                        expanded = false
                    }) { Text("Apply") }
                }
            }
        }
    }
}

// ========== STYLES ==========

private object AllMangasStyle {
    val container = Modifier.fillMaxSize()

    val header =
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)

    val options =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
}
