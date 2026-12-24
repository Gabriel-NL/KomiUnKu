package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val density = LocalDensity.current
        val cardWidth = with(density) {
            val available = constraints.maxWidth - 3 * gap.roundToPx()
            (available / 4).coerceAtLeast(1).toDp().coerceAtMost(120.dp)
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            items(mangas, key = { it.mangaID }) { manga ->
                MangaCard(
                    mangaName = manga.mangaName,
                    cover = manga.cover,
                    modifier = Modifier.width(cardWidth),
                    onMangaCardClickEvent = { onMangaCardClickEvent(manga.mangaID) },
                )
            }
            if (trailingContent != null) {
                item(key = "view-all") {
                    Box(Modifier.width(cardWidth)) { trailingContent() }
                }
            }
        }
    }
}
