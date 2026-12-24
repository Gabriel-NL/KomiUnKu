package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.BackEnd.Versioning.*
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

// ========== SETTINGS ==========

@Composable
fun VersioningSection(library: LibraryViewModel = viewModel()) {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var store by remember { mutableStateOf<VersionStore?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Cleanup?>(null) }
    var target by remember { mutableStateOf<Long?>(null) }
    var tab by remember { mutableStateOf("Daily") }

    fun run(action: (VersionStore) -> Unit = {}) {
        if (busy) { return }
        busy = true
        message = ""
        scope.launch {
            try {
                store = withContext(Dispatchers.IO) {
                    VersionStore.lock.withLock {
                        val root = checkNotNull(AppSettings.getMainFolder(app)) { "Select a main folder first." }
                        com.gabriel.komiunku.BackEnd.MergeJournal(app, root).recover()
                        val current = VersionStore(app, root)
                        current.prepare()
                        action(current)
                        current
                    }
                }
            } catch (failure: Exception) {
                message = failure.message ?: "History unavailable"
                dialog = ""
                store = null
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (AppSettings.getMainFolder(app) != null) { run() }
    }
    ExpandableSection(title = "Versioning") {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            store?.let {
                Text("First registration  ${stamp(it.first)}")
                Text("Last monthly compilation  ${it.latest("MONTHLY").ifEmpty { "None" }}")
                Text("Last yearly compilation  ${it.latest("YEARLY").ifEmpty { "None" }}")
            }
            if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            Text(message)
            for (label in listOf("Restore version", "Clear Older entries")) {
                Button({
                    run()
                    dialog = label
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(label) }
            }
        }
    }
    val current = store ?: return
    if (dialog.isEmpty() || busy) { return }
    val history = remember(current) { current.history }
    AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text(dialog) },
        text = {
            Column {
                if (dialog == "Clear Older entries") {
                    val choices = remember(current) { current.choices() }
                    if (choices.isEmpty()) { Text("No older entries available for cleanup.") }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(choices) { choice ->
                            TextButton({ selected = choice }) {
                                Text("${choice.label} (${choice.files.size})")
                            }
                        }
                    }
                } else {
                    Row {
                        for (level in listOf("Daily", "Monthly", "Yearly")) {
                            TextButton({ tab = level }, enabled = tab != level) { Text(level) }
                        }
                    }
                    val entries = if (tab == "Daily") {
                        history.map { stamp(it.updated) + " " + it.type to it.id }
                    } else {
                        val months = history.groupBy { it.month }
                        if (tab == "Monthly") {
                            months.filterKeys { month ->
                                current.reports.any { r -> r.report.type in setOf("MONTHLY", "YEARLY") &&
                                    r.report.history.any { it.month == month } }
                            }.map { it.key.toString() to it.value.last().id }
                        } else {
                            current.reports.filter { it.report.type == "YEARLY" && it.report.history.isNotEmpty() }.map {
                                it.report.period to it.report.history.last().id
                            }.sortedBy { it.second }
                        }
                    }
                    if (entries.isEmpty()) { Text("No versions available.") }
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(entries.asReversed()) { (label, id) ->
                            TextButton({ target = id }, enabled = id != history.last().id) {
                                Text(label + if (id == history.last().id) { " (current)" } else { "" })
                            }
                        }
                        if (history.isNotEmpty() && tab == "Daily") {
                            item { TextButton({ target = 0L }) { Text("Before first edit") } }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ dialog = "" }) { Text("Close") } },
    )

    selected?.let { action ->
        val bytes = remember(action) { action.files.sumOf { it.report.xml().toByteArray().size.toLong() } }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text("${action.label}?") },
            text = { Text("Permanently delete ${action.files.size} files ($bytes bytes)? " +
                "The ${action.archive.report.period} compilation will remain available.") },
            confirmButton = {
                TextButton({
                    selected = null
                    run { it.deleteConfirmed(action) }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ selected = null }) { Text("Cancel") } },
        )
    }

    target?.let { id ->
        val edits = remember(current, id) { runCatching { rollback(history, id, current.now()) } }
        val status by produceState<RestoreScope?>(null, current, id) {
            value = withContext(Dispatchers.IO) {
                VersionStore.lock.withLock { current.restoreScope(edits.getOrNull().orEmpty()) }
            }
        }
        val available = status?.available.orEmpty()
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text("Preview version $id") },
            text = {
                val changes = edits.getOrNull().orEmpty()
                Column {
                    Text(edits.exceptionOrNull()?.message ?: "${changes.size} changes across " +
                        "${changes.map { it.key.id }.distinct().size} manga. A backup will be saved first.")
                    status?.let { Text("${available.size} available · ${it.trashed.size} in bin · ${it.missing.size} missing") }
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(changes) {
                            Text("#${it.key.id}  ${it.key.name}\n${it.before?.joinToString() ?: "Absent"}" +
                                " -> ${it.after?.joinToString() ?: "Absent"}", Modifier.padding(vertical = 6.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    target = null
                    dialog = ""
                    run {
                        check(it.root == current.root && it.library == current.library) { "Library changed." }
                        it.restore(id, history, available)
                    }
                    scope.launch {
                        snapshotFlow { busy }.first { !it }
                        if (store != null) {
                            message = "Restored version $id"
                            library.loadLibrary(app, forceRefresh = true)
                        }
                    }
                }, enabled = available.isNotEmpty()) {
                    Text(if (status?.let { it.trashed.isEmpty() && it.missing.isEmpty() } == true) {
                        "Restore version"
                    } else { "Restore available" })
                }
            },
            dismissButton = { TextButton({ target = null }) { Text("Cancel") } },
        )
    }
}
