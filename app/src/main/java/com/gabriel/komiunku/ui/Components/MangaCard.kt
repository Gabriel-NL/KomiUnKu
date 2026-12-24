package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background

// ========== COMPONENTS ==========

@Composable
fun MangaCard(
    mangaName: String,
    cover: ImageBitmap?,
    modifier: Modifier = Modifier,
    onMangaCardClickEvent: () -> Unit
) {
    Box(
        modifier = modifier.then(Style.card).clickable(
            onClick = onMangaCardClickEvent
        )
    ) {
        if (cover == null) {
            Box(Style.cover.background(Color.Gray))
        } else {
            Image(
                bitmap = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Style.cover
            )
        }

        Box(
            modifier = Style.gradient.align(Alignment.BottomCenter)
        )

        Text(
            text = mangaName,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Style.title.align(Alignment.BottomStart)
        )
    }
}

// ========== STYLES ==========

private object Style {

    val card = Modifier
        .aspectRatio(2f / 3f)
        .clip(RoundedCornerShape(12.dp))

    val cover = Modifier
        .fillMaxSize()

    val gradient = Modifier
        .fillMaxWidth()
        .fillMaxHeight(0.5f)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.9f)
                )
            )
        )

    val title = Modifier
        .padding(8.dp)
}
