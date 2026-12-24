package com.gabriel.komiunku.ui.Screens
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.ui.Components.RefreshSurface
import com.gabriel.komiunku.ui.Components.RefreshMessage
import com.gabriel.komiunku.ui.Components.mangaGridItems
import com.gabriel.komiunku.ui.Components.MangaCardData
import com.gabriel.komiunku.ui.Components.MangaRow
import com.gabriel.komiunku.ui.Components.ViewAllCard
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel

// ========== SCREENS ==========
@Composable
fun LibraryScreen(
    onViewAllClickEvent: () -> Unit,
    onMangaCardClickEvent: (Long) -> Unit,
    libraryViewModel: LibraryViewModel = viewModel(),
) {
    // ========== STATE ==========

    val context = LocalContext.current

    val libraryState by libraryViewModel.state
        .collectAsStateWithLifecycle()

    // ========== INITIALIZATION ==========

    LaunchedEffect(Unit) {
        libraryViewModel.loadLibrary(context)
    }

    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, libraryViewModel) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                libraryViewModel.refreshReadingHistory(context.applicationContext)
                libraryViewModel.refreshSections(context.applicationContext)
                val now = ZonedDateTime.now()
                val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, next).toMillis().coerceAtLeast(1000L))
            }
        }
    }

    // ========== LAYOUT ==========

    if (!libraryState.hasMainFolder) {
        Text("Select a main folder in Settings.")
        return
    }
    RefreshSurface(
        refreshing = libraryState.isRefreshing,
        enabled = !libraryState.isLoading,
        onRefresh = { libraryViewModel.loadLibrary(context, forceRefresh = true) },
    ) {
        when {
            libraryState.isLoading && !libraryState.isRefreshing &&
                libraryState.catalogue.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            libraryState.mangas.isEmpty() -> {
                RefreshMessage(libraryState.errorMessage ?: "No manga found. Pull down to scan.")
            }
            else -> {
                LibraryContent(
                    error = libraryState.errorMessage,
                    continueReading = libraryState.continueReading,
                    suggestions = libraryState.mangas,
                    longestUnread = libraryState.longestUnread,
                    oldestUpdates = libraryState.oldestUpdates,
                    onViewAllClickEvent = onViewAllClickEvent,
                    onMangaCardClickEvent = onMangaCardClickEvent,
                )
            }
        }
    }
}

@Composable
private fun LibraryContent(
    error: String?,
    continueReading: List<MangaCardData>,
    suggestions: List<MangaCardData>,
    longestUnread: List<MangaCardData>,
    oldestUpdates: List<MangaCardData>,
    onViewAllClickEvent: () -> Unit = {},
    onMangaCardClickEvent: (Long) -> Unit,
) {
    LazyVerticalGrid(
        columns = LibraryStyle.columns,
        modifier = LibraryStyle.container,
        contentPadding = LibraryStyle.padding,
        verticalArrangement = LibraryStyle.spacing,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (error != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(error)
            }
        }
        item(
            span = { GridItemSpan(maxLineSpan) },
        ) {
            Text(
                text = "Continue Reading",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onViewAllClickEvent),
            )
        }

        item(
            span = { GridItemSpan(maxLineSpan) },
        ) {
            key(continueReading.firstOrNull()?.mangaID) {
                MangaRow(
                    mangas = continueReading,
                    onMangaCardClickEvent = onMangaCardClickEvent,
                    trailingContent = {
                        ViewAllCard(
                            onViewAllClickEvent = onViewAllClickEvent,
                        )
                    },
                )
            }
        }
        suggestionsSection(
            mangas = suggestions,
            onMangaCardClickEvent = onMangaCardClickEvent,
            onSeeAllClickEvent = onViewAllClickEvent,
        )
        for ((title, cards) in listOf(
            "Longest Unread" to longestUnread,
            "Oldest Updates" to oldestUpdates,
        )) {
            if (cards.isNotEmpty()) {
                item(key = title, span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = LibraryStyle.spacing) {
                        Text(
                            text = title,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        MangaRow(cards, onMangaCardClickEvent)
                    }
                }
            }
        }
    }
}

// ========== COMPONENTS ==========

private fun LazyGridScope.suggestionsSection(
    mangas: List<MangaCardData>,
    onMangaCardClickEvent: (Long) -> Unit,
    onSeeAllClickEvent: () -> Unit,
) {
    item(
        span = { GridItemSpan(maxLineSpan) },
    ) {
        Text(
            text = "Suggestions",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
    }

    mangaGridItems(
        mangas = mangas,
        onMangaCardClickEvent = onMangaCardClickEvent,
    )

    item(
        span = { GridItemSpan(maxLineSpan) },
    ) {
        Button(
            onClick = onSeeAllClickEvent,
            modifier = LibraryStyle.seeAllButton,
        ) {
            Text("See All")
        }
    }
}

// ========== STYLES ==========

private object LibraryStyle {
    val container = Modifier.fillMaxSize()

    val columns = GridCells.Fixed(4)
    val padding = PaddingValues(horizontal = 12.dp, vertical = 16.dp)

    val spacing = Arrangement.spacedBy(12.dp)

    val seeAllButton =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
}
