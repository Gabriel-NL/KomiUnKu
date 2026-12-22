package com.gabriel.komiunku.ui.Screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.Components.MangaCard
import com.gabriel.komiunku.ui.Components.MangaCardData
import com.gabriel.komiunku.ui.Components.MangaRow

// ========== SCREENS ==========

@Composable
fun LibraryScreen(
    continueReading: List<MangaCardData> = emptyList(),
    allMangas: List<MangaCardData> = emptyList(),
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
                modifier = LibraryStyle.heading,
            )
        }

        item(
            span = { GridItemSpan(maxLineSpan) },
        ) {
            MangaRow(
                mangas = continueReading,
                onMangaCardClickEvent = { mangaID ->
                    // Open manga details
                },
            )
        }
        allMangasSection(
            mangas = allMangas,
            onMangaCardClickEvent = { mangaID ->
                // Open manga details
            },
            onSeeAllClickEvent = {
                // Open the complete library
            },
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
