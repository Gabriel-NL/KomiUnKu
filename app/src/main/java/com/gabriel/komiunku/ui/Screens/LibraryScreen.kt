package com.gabriel.komiunku.ui.Screens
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
        if (!libraryState.isLoading && !libraryState.isRefreshing) {
            libraryViewModel.refreshReadingHistory(context.applicationContext)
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
                    allMangas = libraryState.mangas,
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
    allMangas: List<MangaCardData> = emptyList(),
    onViewAllClickEvent: () -> Unit = {},
    onMangaCardClickEvent: (Long) -> Unit,
) {
    LazyVerticalGrid(
        columns = LibraryStyle.columns,
        modifier = LibraryStyle.container,
        contentPadding = LibraryStyle.padding,
        verticalArrangement = LibraryStyle.spacing,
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
                modifier =
                    LibraryStyle.heading.clickable(
                        onClick = onViewAllClickEvent,
                    ),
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
        allMangasSection(
            mangas = allMangas,
            onMangaCardClickEvent = onMangaCardClickEvent,
            onSeeAllClickEvent = onViewAllClickEvent,
        )
    }
}

// ========== COMPONENTS ==========

private fun LazyGridScope.allMangasSection(
    mangas: List<MangaCardData>,
    onMangaCardClickEvent: (Long) -> Unit,
    onSeeAllClickEvent: () -> Unit,
) {
    item(
        span = { GridItemSpan(maxLineSpan) },
    ) {
        Text(
            text = "All mangas",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = LibraryStyle.heading,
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

    val columns =
        GridCells.Adaptive(
            minSize = 120.dp,
        )

    val padding =
        PaddingValues(
            vertical = 16.dp,
        )

    val spacing = Arrangement.spacedBy(12.dp)

    val heading =
        Modifier.padding(
            horizontal = 16.dp,
        )
    val seeAllButton =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
}
