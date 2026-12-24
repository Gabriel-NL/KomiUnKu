package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gabriel.komiunku.BackEnd.*
import kotlin.math.roundToInt

// ========== COMPONENTS ==========

@Composable
fun BoxScope.ReaderControls(
    readOnly: Boolean = false,
    title: String,
    chapter: String,
    index: Int,
    count: Int,
    options: ReaderOptions,
    onOptions: (ReaderOptions) -> Unit,
    onChooseCover: () -> Unit,
    onBack: () -> Unit,
    onSeek: (Int) -> Unit,
    previousChapter: (() -> Unit)?,
    nextChapter: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf<Float?>(null) }

    Surface(Modifier.align(Alignment.TopCenter), color = barColor, contentColor = Color.White) {
        Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            ReaderButton("←", "Back to details", action = onBack)
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Chapter $chapter", style = MaterialTheme.typography.bodySmall)
            }
            if (readOnly) { Text("Bin · Read only") } else {
                ReaderButton("⋮", "Reader menu") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    for (name in listOf("Reading mode", "Image scaling", "Reader settings")) {
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                menu = false
                                panel = name
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("Use current page as manga cover") },
                        onClick = {
                            menu = false
                            onChooseCover()
                        },
                    )
                }
            }
        }
    }

    Surface(Modifier.align(Alignment.BottomCenter), color = barColor, contentColor = Color.White) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("${(drag?.roundToInt() ?: index) + 1} / $count")
            Slider(
                value = drag ?: index.toFloat(),
                valueRange = 0f..maxOf(1, count - 1).toFloat(),
                enabled = count > 1,
                onValueChange = { drag = it },
                onValueChangeFinished = {
                    drag?.let { onSeek(it.roundToInt()) }
                    drag = null
                },
                modifier = Modifier.semantics { contentDescription = "Page" },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ReaderButton("|◀", "Previous chapter", action = previousChapter)
                ReaderButton("◀", "Previous page", enabled = index > 0) { onSeek(index - 1) }
                ReaderButton("▶", "Next page", enabled = index + 1 < count) { onSeek(index + 1) }
                ReaderButton("▶|", "Next chapter", action = nextChapter)
            }
        }
    }

    panel?.takeUnless { readOnly }?.let { name ->
        AlertDialog(
            onDismissRequest = { panel = null },
            title = { Text(name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    fun select(value: ReaderOptions) {
                        onOptions(value)
                        panel = null
                    }
                    when (name) {
                        "Reading mode" -> {
                            for (mode in ReadingMode.entries) {
                                Choice(mode.label, mode == options.mode) { select(options.copy(mode = mode)) }
                            }
                        }
                        "Image scaling" -> {
                            if (options.mode == ReadingMode.CONTINUOUS) {
                                Text("Continuous mode fits the width. Choose the scale for paged modes below.")
                            }
                            for (scale in PageScale.entries) {
                                Choice(scale.label, scale == options.scale) { select(options.copy(scale = scale)) }
                            }
                        }
                        else -> {
                            Choice("Tap edges to turn pages", options.tapEdges) {
                                onOptions(options.copy(tapEdges = !options.tapEdges))
                            }
                            Choice("Keep screen awake", options.keepAwake) {
                                onOptions(options.copy(keepAwake = !options.keepAwake))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { panel = null }) { Text("Done") } },
        )
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(if (selected) { "✓ $label" } else { label })
    }
}

@Composable
private fun ReaderButton(symbol: String, label: String, enabled: Boolean = true, action: (() -> Unit)?) {
    IconButton(
        onClick = { action?.invoke() },
        enabled = enabled && action != null,
        modifier = Modifier.semantics { contentDescription = label },
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = Color.White,
            disabledContentColor = Color.Gray,
        ),
    ) {
        Text(symbol, fontSize = 22.sp)
    }
}

// ========== STYLES ==========

private val barColor = Color.Black.copy(alpha = 0.82f)
