package com.gabriel.komiunku.ui.Screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import com.gabriel.komiunku.settings.AppSettings
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.BackEnd.Updates.*
import com.gabriel.komiunku.ui.Components.*
import com.gabriel.komiunku.ui.ViewModels.*

// ========== SCREENS ==========

@Composable
fun UpdatesScreen(onOnline: (Long) -> Unit, onLocal: (String, Long) -> Unit) {
    val app = LocalContext.current.applicationContext
    val library: LibraryViewModel = viewModel()
    val updates: UpdatesViewModel = viewModel()
    val libraryState by library.state.collectAsStateWithLifecycle()
    val state by updates.state.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<Notice?>(null) }
    fun announce(text: String) {
        notice = Notice((notice?.sequence ?: 0L) + 1, text)
    }
    LaunchedEffect(app) { library.loadLibrary(app) }
    LaunchedEffect(libraryState.catalogue, libraryState.isLoading) {
        if (!libraryState.isLoading) { updates.reload(libraryState.catalogue) }
    }
    DisposableEffect(updates) { onDispose { updates.collapse() } }
    if (state.root != AppSettings.getMainFolder(app)?.toString()) { return }
    val visible = remember(state.rows, state.local, state.online) {
        visibleRows(state.rows, state.local, state.online)
    }
    val entries = remember(libraryState.catalogue) { libraryState.catalogue.associateBy { it.mangaID } }
    Box(Modifier.fillMaxSize().pointerInput(updates) {
        detectTapGestures(onTap = { updates.collapse() })
    }) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Updates", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                for (origin in Origin.entries) {
                    val local = origin == Origin.LOCAL
                    val active = if (local) { state.local } else { state.online }
                    val name = if (local) { "Local changes" } else { "Online changes" }
                    IconButton({
                        updates.toggle(local)
                        announce(name + if (active) { " hidden" } else { " visible" })
                    }, Modifier.semantics {
                        contentDescription = name
                        stateDescription = if (active) { "Visible" } else { "Hidden" }
                    }) { OriginIcon(origin, active) }
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when {
                        state.loading -> CircularProgressIndicator()
                        state.root == null -> Text("Select a main folder in Settings.")
                        !state.online && !state.local -> Text("Both update filters are off.")
                        else -> Text("No updates to show.")
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(visible, key = { it.key }) { row ->
                    val entry = entries[row.mangaID]
                    val image by produceState<ImageBitmap?>(null, entry) {
                        value = entry?.let { library.loadPageCards(app, listOf(it)).firstOrNull()?.cover }
                    }
                    SwipeRevealItem(row.key, row.key in state.expanded,
                        { updates.expand(row.key, it) },
                        { updates.dismiss(row) { announce("Could not dismiss update") } },
                    ) {
                        Row(Modifier.fillMaxSize().clickable {
                            when {
                                state.expanded.isNotEmpty() -> updates.collapse()
                                row.origin == Origin.LOCAL -> onLocal(row.library, row.mangaID)
                                else -> onOnline(row.mangaID)
                            }
                        }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(48.dp, 66.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(row.summary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(displayTime(row.changedAt), style = MaterialTheme.typography.bodySmall)
                            }
                            OriginIcon(row.origin, true)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
        TemporaryMessageOverlay(notice, Modifier.align(Alignment.BottomCenter).padding(24.dp))
    }
}

// ========== ICONS ==========

@Composable
private fun OriginIcon(origin: Origin, active: Boolean) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        val stroke = Stroke(1.7f * u)
        if (origin == Origin.LOCAL) {
            drawRoundRect(color, Offset(6*u, 2*u), Size(12*u, 20*u), CornerRadius(2*u), style = stroke)
            drawLine(color, Offset(10*u, 19*u), Offset(14*u, 19*u), 2*u)
        } else {
            drawCircle(color, 10*u, style = stroke)
            drawOval(color, Offset(8*u, 2*u), Size(8*u, 20*u), style = stroke)
            drawLine(color, Offset(2*u, 12*u), Offset(22*u, 12*u), 1.7f*u)
        }
        if (!active) {
            drawLine(color, Offset(2*u, 2*u), Offset(22*u, 22*u), 2*u)
            drawLine(color, Offset(22*u, 2*u), Offset(2*u, 22*u), 2*u)
        }
    }
}
