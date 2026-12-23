package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

// ========== OVERLAY ==========

internal data class Notice(val sequence: Long, val text: String)

@Composable
internal fun TemporaryMessageOverlay(notice: Notice?, modifier: Modifier = Modifier) {
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(notice?.sequence) {
        opacity.snapTo(1f)
        if (notice != null) {
            delay(3000)
            opacity.animateTo(0f, tween(250))
        }
    }
    if (notice != null && opacity.value > 0f) {
        Surface(
            modifier = modifier.graphicsLayer { this.alpha = opacity.value },
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        ) {
            Text(notice.text, Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
        }
    }
}
