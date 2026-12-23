package com.gabriel.komiunku.ui.Screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.BackEnd.Updates.*
import com.gabriel.komiunku.BackEnd.Versioning.Delta
import com.gabriel.komiunku.ui.Components.ExpandableSection
import com.gabriel.komiunku.ui.ViewModels.*
import java.time.OffsetDateTime
import kotlinx.coroutines.CancellationException

// ========== HISTORY ==========

@Composable
fun UpdateComparisonScreen(library: String, id: Long, back: () -> Unit) {
    BackHandler { back() }
    val updates: UpdatesViewModel = viewModel()
    val books: LibraryViewModel = viewModel()
    val state by updates.state.collectAsStateWithLifecycle()
    val row = state.history[id]?.takeIf { it.library == library }
    LaunchedEffect(library, id) { updates.reload(books.state.value.catalogue) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("Back") }
            Text(row?.title ?: "Version history", style = MaterialTheme.typography.titleLarge)
        }
        if (row == null) {
            Text(state.error ?: if (state.loading) { "Loading..." } else { "History unavailable" })
            return@Column
        }
        LazyColumn {
            itemsIndexed(row.revisions, key = { _, revision -> revision.id }) { index, revision ->
                val time = revision.changes.maxOf { OffsetDateTime.parse(it.at).toInstant() }
                val marker = if (index == 0) { " (latest)" } else { "" }
                val kind = if (revision.kind == "RESTORE") { "Restore" } else { "Version" }
                ExpandableSection("$kind ${revision.id}$marker - ${displayTime(time)}") {
                    for (change in revision.changes) {
                        Comparison(change, library, updates)
                    }
                }
            }
        }
    }
}

// ========== FIELD COMPARISONS ==========

@Composable
private fun Comparison(delta: Delta, library: String, updates: UpdatesViewModel) {
    Text(label(delta.key.name), style = MaterialTheme.typography.titleMedium)
    fun describe(value: List<String>?) = value?.joinToString()?.ifEmpty { "Empty" } ?: "Absent"
    when (delta.key.name) {
        "Cover" -> Row {
            for ((caption, asset) in listOf("Before" to delta.before, "After" to delta.after)) {
                Column(Modifier.weight(1f)) {
                    Text(caption)
                    val name = asset?.singleOrNull()
                    if (name == null) {
                        Text("Default cover")
                    } else {
                        val bitmap by produceState<android.graphics.Bitmap?>(null, library, name) {
                            value = try {
                                updates.cover(library, name)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) { null }
                        }
                        bitmap?.let {
                            Image(it.asImageBitmap(), caption, Modifier.fillMaxWidth().height(190.dp))
                        } ?: Text("Cover unavailable")
                    }
                }
            }
        }
        "Tags", "AlternativeNames" -> {
            val before = delta.before.orEmpty().toSet()
            val after = delta.after.orEmpty().toSet()
            if (before.isEmpty()) { Text("Before: " + describe(delta.before)) }
            if (after.isEmpty()) { Text("After: " + describe(delta.after)) }
            val groups = listOf("Removed" to (before - after), "Added" to (after - before),
                "Unchanged" to before.intersect(after))
            for ((title, values) in groups) {
                for (v in values) {
                    val colors = MaterialTheme.colorScheme
                    val tint = when (title) {
                        "Removed" -> colors.errorContainer
                        "Added" -> colors.primaryContainer
                        else -> colors.surfaceVariant
                    }
                    Surface(shape = MaterialTheme.shapes.small, color = tint) {
                        Text("$title: $v", Modifier.padding(6.dp))
                    }
                }
            }
        }
        else -> {
            Text("Before: " + describe(delta.before))
            Text("After: " + describe(delta.after))
        }
    }
    HorizontalDivider()
}
