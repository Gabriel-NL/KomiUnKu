package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

// ========== SWIPE ACTION ==========

@Composable
internal fun SwipeRevealItem(
    key: String,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val width = with(LocalDensity.current) { 80.dp.toPx() }
    var offset by remember(key, width) {
        mutableFloatStateOf(if (expanded) { -width } else { 0f })
    }
    var dragging by remember(key) { mutableStateOf(false) }
    LaunchedEffect(expanded, width, dragging) {
        if (!dragging) { offset = if (expanded) { -width } else { 0f } }
    }
    val position by animateFloatAsState(
        targetValue = offset,
        animationSpec = if (dragging) { snap() } else { tween(160) },
        label = "reveal",
    )
    Box(Modifier.fillMaxWidth().height(80.dp).clipToBounds()) {
        Box(
            Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterRight).size(80.dp).background(Color.Red)
                .clickable(enabled = expanded, onClickLabel = "Dismiss update", onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(26.dp)) {
                val u = size.width / 24
                fun bar(x: Int, y: Int, w: Int, h: Int) {
                    drawRect(Color.Black, androidx.compose.ui.geometry.Offset(x*u, y*u),
                        androidx.compose.ui.geometry.Size(w*u, h*u))
                }
                bar(9, 2, 6, 2)
                bar(4, 4, 16, 2)
                bar(6, 8, 12, 13)
            }
        }
        Box(
            Modifier.fillMaxSize().absoluteOffset { IntOffset(position.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.surface)
                .draggable(
                    state = rememberDraggableState { dx -> offset = (offset + dx).coerceIn(-width, 0f) },
                    orientation = Orientation.Horizontal,
                    onDragStarted = { dragging = true },
                    onDragStopped = { velocity ->
                        val open = when {
                            velocity < -width * 5 -> true
                            velocity > width * 5 -> false
                            else -> offset <= -width / 2
                        }
                        offset = if (open) { -width } else { 0f }
                        onExpanded(open)
                        dragging = false
                    },
                ),
        ) { content() }
    }
}
