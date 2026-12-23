package com.gabriel.komiunku.ui.Screens
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.Components.MangaCard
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

    // ========== LAYOUT ==========

    when {
        libraryState.isLoading -> {
            CircularProgressIndicator()
        }

        !libraryState.hasMainFolder -> {
            Text("Select a main folder in Settings.")
        }

        libraryState.errorMessage != null -> {
            Text(libraryState.errorMessage.orEmpty())
        }

        libraryState.mangas.isEmpty() -> {
            Text("No readable manga found.")
        }

        else -> {
            LibraryContent(
                allMangas = libraryState.mangas,
                onViewAllClickEvent = onViewAllClickEvent,
                onMangaCardClickEvent = onMangaCardClickEvent,
            )
        }
    }
}

@Composable
private fun LibraryContent(
    continueReading: List<MangaCardData> = emptyList(),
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

    items(
        items = mangas.take(AppSettings.ALLMANGASDisplayLIMIT),
        key = { manga -> manga.mangaID },
    ) { manga ->
        Box(
            contentAlignment = Alignment.Center,
        ) {
            MangaCard(
                mangaName = manga.mangaName,
                cover = manga.cover,
                onMangaCardClickEvent = {
                    onMangaCardClickEvent(manga.mangaID)
                },
            )
        }
    }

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
