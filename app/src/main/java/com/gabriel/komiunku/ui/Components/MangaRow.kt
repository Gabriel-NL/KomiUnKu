package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp

// ========== MODELS ==========

data class MangaCardData(
    val mangaID: Long,
    val mangaName: String,
    val cover: ImageBitmap?,
)

// ========== COMPONENTS ==========

@Composable
fun MangaRow(
    mangas: List<MangaCardData>,
    onMangaCardClickEvent: (Long) -> Unit,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    LazyRow(
        modifier = MangaRowStyle.container,
        contentPadding = MangaRowStyle.padding,
        horizontalArrangement = MangaRowStyle.spacing,
    ) {
        items(
            items = mangas,
            key = { manga -> manga.mangaID },
        ) { manga ->
            MangaCard(
                mangaName = manga.mangaName,
                cover = manga.cover,
                onMangaCardClickEvent = {
                    onMangaCardClickEvent(manga.mangaID)
                },
            )
        }
        if (trailingContent != null) {
            item {
                trailingContent()
            }
        }
    }
}

// ========== STYLES ==========

private object MangaRowStyle {
    val container = Modifier.fillMaxWidth()

    val padding =
        PaddingValues(
            horizontal = 16.dp,
        )

    val spacing = Arrangement.spacedBy(12.dp)
}
