package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.BackEnd.*
import com.gabriel.komiunku.ui.ViewModels.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// ========== CHAPTER PICKER ==========

@Composable
private fun MergeTitle(entry: MangaCatalogueEntry, model: LibraryViewModel) {
    val context = LocalContext.current
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, entry) {
        value = model.loadPageCards(context, listOf(entry)).firstOrNull()?.cover
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
        image?.let { Image(it, null, Modifier.size(40.dp, 56.dp)) }
        Text("${entry.mangaName} [${entry.mangaID}]", Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun MergeCheck(label: String, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!enabled) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(enabled, change)
        Text(label)
    }
}

@Composable
internal fun AddMangaChapterDialog(
    destination: MangaCatalogueEntry,
    catalogue: List<MangaCatalogueEntry>,
    model: LibraryViewModel,
    onDismiss: () -> Unit,
    onMerge: (MergePreview, MergeOptions) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<MergePreview?>(null) }
    var options by remember { mutableStateOf(MergeOptions("")) }
    var confirm by remember { mutableStateOf(false) }
    val plan = preview
    val candidates = remember(catalogue, search) {
        catalogue.filter {
            it.mangaID != destination.mangaID && it.chapterCount == 1 &&
                it.mangaName.contains(search.trim(), ignoreCase = true)
        }.sortedBy { it.mangaName.lowercase() }
    }
    fun choose(entry: MangaCatalogueEntry) {
        waiting = true
        error = null
        scope.launch {
            try {
                val result = model.previewMerge(context, destination.mangaID, entry.mangaID)
                options = MergeOptions(suggestChapter(result.destination.book.chapters.map { it.number }))
                preview = result
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Cannot verify this manga."
            } finally {
                waiting = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (confirm) { "Permanent merge" } else { "Add manga as chapter" }) },
        text = {
            Column {
                Text("Keep ${destination.mangaName} (${destination.chapterCount} chapters)")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                when {
                    waiting -> {
                        Text("Checking chapter files…")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    plan == null -> {
                        OutlinedTextField(search, { search = it }, label = { Text("Search single-chapter manga") })
                        if (candidates.isEmpty()) { Text("No matching single-chapter manga.") }
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(candidates, key = { it.mangaID }) { candidate ->
                                Box(Modifier.fillMaxWidth().clickable { choose(candidate) }) {
                                    MergeTitle(candidate, model)
                                }
                            }
                        }
                    }
                    confirm -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        catalogue.firstOrNull { it.mangaID == plan.source.id }?.let { MergeTitle(it, model) }
                        Text("Will become chapter ${options.number} of")
                        MergeTitle(destination, model)
                        Text("Chapters: ${destination.chapterCount} → ${destination.chapterCount + 1}")
                        if (!options.history) { Text("Source reading history will be discarded.") }
                        Text("The source manga will disappear as a separate title. This cannot be undone.",
                            color = MaterialTheme.colorScheme.error)
                    }
                    else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Add ${plan.source.book.name}")
                        OutlinedTextField(options.number, {
                            options = options.copy(number = it.trim())
                            error = null
                        }, singleLine = true, label = { Text("Chapter number") })
                        MergeCheck("Transfer reading history", options.history) { options = options.copy(history = it) }
                        MergeCheck("Combine tags", options.tags) { options = options.copy(tags = it) }
                        MergeCheck("Copy alternative names", options.aliases) { options = options.copy(aliases = it) }
                        MergeCheck("Add source title as alternative", options.title) { options = options.copy(title = it) }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            if (plan != null) {
                TextButton(onClick = {
                    if (confirm) {
                        onMerge(plan, options)
                    } else {
                        try {
                            insertionIndex(plan.destination.book.chapters.map { it.number }, options.number)
                            confirm = true
                        } catch (failure: IllegalArgumentException) {
                            error = failure.message
                        }
                    }
                }) { Text(if (confirm) { "Merge" } else { "Continue" }) }
            }
        },
    )
}
