package com.gabriel.komiunku.ui.Screens

import androidx.activity.compose.BackHandler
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
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel

import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.BackEnd.Database.ReadingPlan
import com.gabriel.komiunku.BackEnd.Database.ReadingTarget
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.DisplaySetting
import com.gabriel.komiunku.ui.Components.ChapterPages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ========== ENUMS ==========

enum class ChapterSortOrder {
    LOWEST,
    NEWEST,
}

// ========== SCREENS ==========

@Composable
fun MangaDetailsScreen(
    mangaID: Long,
    onBackClickEvent: () -> Unit,
    libraryViewModel: LibraryViewModel = viewModel(),
) {
    // ========== STATE ==========

    val context = LocalContext.current

    val libraryState by libraryViewModel.state
        .collectAsStateWithLifecycle()

    val entry = libraryState.catalogue.firstOrNull { it.mangaID == mangaID }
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
    var chapterError by remember(mangaID) { mutableStateOf<String?>(null) }
    var activeChapter by rememberSaveable(mangaID) { mutableStateOf<Int?>(null) }
    var activePage by rememberSaveable(mangaID) { mutableIntStateOf(1) }
    val chaptersPerPage = remember {
        AppSettings.getDisplaySetting(context, DisplaySetting.CHAPTERS_PER_PAGE).coerceAtLeast(1)
    }

    LaunchedEffect(mangaID, activeChapter == null, entry) {
        if (activeChapter == null || plan == null) {
            try {
                plan = withContext(Dispatchers.IO) { repository.getReadingPlan(mangaID) }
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

    Column(
        modifier = DetailsStyle.container,
    ) {
        DetailsHeader(
            onBackClickEvent = onBackClickEvent,
        )

        if (chapterError != null) {
            Text(chapterError.orEmpty())
        } else if (manga != null && currentPlan != null) {
            MangaDetailsContent(manga, currentPlan, chaptersPerPage) { target ->
                activePage = target.page
                activeChapter = target.chapter.chapterID
            }
        } else if (libraryState.isLoading || loadingCover || currentPlan == null) {
            CircularProgressIndicator()
        } else {
            Text("Manga unavailable.")
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun MangaDetailsContent(
    manga: MangaCardData,
    plan: ReadingPlan,
    chaptersPerPage: Int,
    onRead: (ReadingTarget) -> Unit,
) {
    Column(
        modifier =
            DetailsStyle.content
                .verticalScroll(rememberScrollState()),
        verticalArrangement = DetailsStyle.spacing,
    ) {
        MangaInformation(manga, plan.chapters.size)

        MangaDescription()

        MangaTags()

        ReadingControls(plan, onRead)

        HorizontalDivider()

        ChaptersSection(plan, chaptersPerPage, onRead)

        HorizontalDivider()

        SuggestionsSection()
    }
}

@Composable
private fun DetailsHeader(onBackClickEvent: () -> Unit) {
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
                    text = { Text("Refresh") },
                    onClick = {},
                    enabled = false,
                )

                DropdownMenuItem(
                    text = { Text("Edit tags") },
                    onClick = {},
                    enabled = false,
                )

                DropdownMenuItem(
                    text = { Text("Edit info") },
                    onClick = {},
                    enabled = false,
                )

                DropdownMenuItem(
                    text = { Text("Clear reading history") },
                    onClick = {},
                    enabled = false,
                )

                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text("Anonymous mode") },
                    trailingIcon = {
                        Checkbox(
                            checked = false,
                            onCheckedChange = null,
                            enabled = false,
                        )
                    },
                    onClick = {},
                    enabled = false,
                )
            }
        }
    }
}

@Composable
private fun MangaInformation(manga: MangaCardData, chapterCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(
            bitmap = manga.cover,
            contentDescription = manga.mangaName,
            modifier = DetailsStyle.cover,
            contentScale = ContentScale.Crop,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = manga.mangaName,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )

            Text("Author: Unknown")
            Text("Artist: Unknown")
            Text("Status: Unknown")
            Text("Chapters: $chapterCount")
        }
    }
}

@Composable
private fun MangaDescription() {
    Column {
        Text(
            text = "Description",
            fontWeight = FontWeight.Bold,
        )

        Text("No description available.")
    }
}

@Composable
private fun MangaTags() {
    Text(
        text = "No tags available.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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

        ChapterPages(plan, chaptersPerPage, sortOrder == ChapterSortOrder.NEWEST, onRead)
    }
}

@Composable
private fun SuggestionsSection() {
    Column {
        Text(
            text = "Suggestions",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )

        Text("Not implemented yet.")
    }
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
