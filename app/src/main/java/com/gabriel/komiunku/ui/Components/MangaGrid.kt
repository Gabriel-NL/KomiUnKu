package com.gabriel.komiunku.ui.Components
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Alignment

// ========== COMPONENTS ==========

fun LazyGridScope.mangaGridItems(
    mangas: List<MangaCardData>,
    onMangaCardClickEvent: (Long) -> Unit,
) {
    items(
        items = mangas,
        key = { manga -> manga.mangaID },
    ) { manga ->
        Box(
            contentAlignment = Alignment.Center,
        ) {
            MangaCard(
                modifier = Modifier.fillMaxWidth(),
                mangaName = manga.mangaName,
                cover = manga.cover,
                onMangaCardClickEvent = {
                    onMangaCardClickEvent(manga.mangaID)
                },
            )
        }
    }
}
