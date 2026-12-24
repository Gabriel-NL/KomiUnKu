package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.BackEnd.*
import com.gabriel.komiunku.ui.Screens.MangaDetailsScreen
import com.gabriel.komiunku.ui.ViewModels.*
import kotlinx.coroutines.launch

// ========== BIN REVIEW ==========

private fun BinItem.entry(): MangaCatalogueEntry {
    val data = checkNotNull(book)
    return MangaCatalogueEntry(id, title, data.chapters.first().location, data.cover, location,
        chapterCount = data.chapters.size, description = data.description, info = data.info)
}

@Composable
internal fun BinSection(model: LibraryViewModel = viewModel()) {
    var open by remember { mutableStateOf(false) }
    ExpandableSection("Manga deletion") {
        Button(onClick = { open = true }) { Text("Review bin") }
    }
    if (!open) { return }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scroll = rememberLazyListState()
    var items by remember { mutableStateOf(emptyList<BinItem>()) }
    var selected by remember { mutableStateOf<BinItem?>(null) }
    var confirm by remember { mutableStateOf(emptyList<BinItem>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var stop by remember { mutableStateOf(false) }
    var sort by remember { mutableIntStateOf(0) }
    fun run(batch: List<BinItem>, delete: Boolean = false, alternate: Boolean = false) {
        busy = true
        stop = false
        scope.launch {
            val failures = mutableListOf<String>()
            try {
                for ((index, item) in batch.withIndex()) {
                    if (stop) { break }
                    message = "${index + 1} / ${batch.size} · ${item.title}"
                    try {
                        model.storage(context, true) {
                            if (delete) { purge(item) } else { move(item.id, item, alternate) }
                        }
                    } catch (error: Exception) { failures.add("${item.title}: ${error.message}") }
                }
                items = model.storage(context) { list() }
                message = failures.joinToString("\n")
            } catch (error: Exception) {
                message = error.message ?: "Bin unavailable"
            } finally { busy = false }
        }
    }
    LaunchedEffect(Unit) { run(emptyList()) }
    Dialog(
        onDismissRequest = { if (!busy) { if (selected == null) { open = false } else { selected = null } } },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            val current = selected
            if (current != null) {
                MangaDetailsScreen(
                    binEntry = current.entry(), mangaID = current.id, onMerged = {}, onSuggestion = {},
                    onBackClickEvent = { selected = null }, libraryViewModel = model,
                )
            } else {
                Column(Modifier.padding(16.dp)) {
                    Text("Bin · ${items.size} manga · " + android.text.format.Formatter.formatFileSize(context,
                        items.sumOf { it.size }), style = MaterialTheme.typography.titleLarge)
                    if (message.isNotEmpty()) { Text(message, maxLines = 4) }
                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(onClick = { stop = true }) { Text("Stop after current") }
                    }
                    TextButton(onClick = { sort = (sort + 1) % 5 }) {
                        Text("Sort by " + listOf("Title A–Z", "Title Z–A", "Largest first", "Smallest first", "Chapter count")[sort])
                    }
                    if (!busy && items.isEmpty()) { Text("Bin is empty") }
                    val sorted = items.sortedWith(compareBy<BinItem> { it.title.lowercase() }.thenBy { it.id })
                    val shown = when (sort) {
                        1 -> sorted.reversed()
                        2 -> sorted.sortedByDescending { it.size }
                        3 -> sorted.sortedBy { if (it.book == null) { Long.MAX_VALUE } else { it.size } }
                        4 -> sorted.sortedByDescending { it.book?.chapters?.size ?: -1 }
                        else -> sorted
                    }
                    LazyColumn(Modifier.weight(1f), state = scroll) {
                        items(shown, key = { it.id }) { item ->
                            val cover by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, item) {
                                if (item.book != null) { value = model.loadPageCards(context, listOf(item.entry())).single().cover }
                            }
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(64.dp, 90.dp).background(Color.Gray)
                                    .clickable(enabled = !busy && item.book != null) { selected = item }) {
                                    cover?.let { Image(it, item.title, Modifier.fillMaxSize()) }
                                }
                                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                    Text(item.title)
                                    if (item.book != null) {
                                        Text(android.text.format.Formatter.formatFileSize(context, item.size))
                                        TextButton(enabled = !busy, onClick = { run(listOf(item)) }) {
                                            Text("Restore", color = Color(0xff239846))
                                        }
                                        TextButton(enabled = !busy, onClick = { run(listOf(item), alternate = true) }) {
                                            Text("Restore to CBZFiles")
                                        }
                                    } else { Text(if (item.pending) { "Retry deletion" } else { "Unavailable" }) }
                                }
                                IconButton(onClick = { confirm = listOf(item) },
                                    enabled = !busy,
                                    modifier = Modifier.size(48.dp).background(Color.Red)) {
                                    Text("🗑︎", color = Color.Black, style = MaterialTheme.typography.headlineMedium)
                                }
                            }
                        }
                    }
                    Row {
                        TextButton(enabled = !busy && items.any { it.book != null },
                            onClick = { run(items.filter { it.book != null }) }) { Text("Restore all") }
                        TextButton(enabled = !busy && items.isNotEmpty(),
                            onClick = { confirm = items.toList() }) { Text("Delete all") }
                        TextButton(enabled = !busy, onClick = { open = false }) { Text("Close") }
                    }
                }
            }
        }
    }
    if (confirm.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirm = emptyList() },
            title = { Text("Permanently delete ${confirm.singleOrNull()?.title ?: "${confirm.size} manga"}?") },
            text = { Text(if (confirm.singleOrNull()?.missing == true) {
                "The folder is missing. Remove only its database records and reading preferences?"
            } else {
                "This removes verified folders and reading history. Missing entries lose only their records. This cannot be undone."
            }) },
            confirmButton = { TextButton(onClick = { run(confirm, true); confirm = emptyList() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirm = emptyList() }) { Text("Cancel") } },
        )
    }
}
