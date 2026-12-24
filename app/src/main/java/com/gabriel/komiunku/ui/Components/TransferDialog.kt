package com.gabriel.komiunku.ui.Components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.gabriel.komiunku.BackEnd.*
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel
import kotlinx.coroutines.*

// ========== PICKERS ==========

@Composable
internal fun transferActions(id: Long, title: String, model: LibraryViewModel): Triple<() -> Unit, () -> Unit, () -> Unit> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<ImportPlan?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    fun execute(block: suspend () -> Unit) {
        if (busy) { return }
        busy = true
        scope.launch {
            try { block() }
            catch (failure: Exception) { message = failure.message ?: "Transfer failed. Check ZIP format and storage." }
            finally { busy = false }
        }
    }
    fun preview(uri: Uri?) {
        execute {
            plan = model.storage(context) {
                val transfer = MangaTransfer(this, id)
                transfer.preview(uri ?: transfer.latestBackup())
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            execute {
                model.storage(context) { MangaTransfer(this, id).export(uri) }
                message = "ZIP exported. Keep ExportManifest.xml unchanged for reimport on this installation."
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { preview(uri) }
    }
    if (busy) {
        AlertDialog(onDismissRequest = {}, title = { Text("Processing manga files…") },
            text = { LinearProgressIndicator() }, confirmButton = {})
    } else if (message != null) {
        AlertDialog(onDismissRequest = { message = null }, text = { Text(message.orEmpty()) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } })
    } else {
        plan?.let { selection ->
            ImportSelection(selection, onCancel = {
                plan = null
                scope.launch(Dispatchers.IO) { selection.work.deleteRecursively() }
            }) { groups ->
                plan = null
                execute {
                    try {
                        model.storage(context, true) { MangaTransfer(this, id).apply(selection, groups) }
                        message = "Imported. Previous files saved in Backups/Imports/$id."
                    } finally { withContext(NonCancellable + Dispatchers.IO) { selection.work.deleteRecursively() } }
                }
            }
        }
    }
    return Triple({ picker.launch(arrayOf("application/zip", "application/octet-stream")) },
        { export.launch("${title.replace('/', '_')} [$id].zip") }, { preview(null) })
}

@Composable
private fun ImportSelection(plan: ImportPlan, onCancel: () -> Unit, apply: (Set<Group>) -> Unit) {
    var groups by remember { mutableStateOf(plan.changes.keys - Group.REMOVE - Group.PROGRESS) }
    var confirm by remember { mutableStateOf(false) }
    val result = remember(groups) { runCatching { plan.xml(groups).size + plan.files(groups).sumOf { it.length() } } }
    val context = LocalContext.current
    fun size(bytes: Long) = android.text.format.Formatter.formatFileSize(context, bytes)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (confirm) { "Remove chapters?" } else { "Import data" }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (confirm) {
                    Text("Remove chapters ${plan.changes[Group.REMOVE]} and their reading progress?")
                } else {
                    if (plan.conflicts.isNotEmpty()) {
                        Text("Phone files changed since export: ${plan.conflicts.joinToString()}", color = MaterialTheme.colorScheme.error)
                    }
                    if (plan.changes.isEmpty()) { Text("No changes detected.") }
                    for ((group, detail) in plan.changes) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(group in groups, { groups = if (it) { groups + group } else { groups - group } })
                            Text(group.label)
                        }
                        Text(detail, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(result.fold({ "${size(plan.live.size)} → ${size(it)}" }, { it.message.orEmpty() }))
                }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
        confirmButton = {
            TextButton(enabled = groups.isNotEmpty() && result.isSuccess, onClick = {
                if (!confirm && Group.REMOVE in groups) { confirm = true } else { apply(groups) }
            }) {
                Text(when {
                    confirm -> "Remove and import"
                    plan.conflicts.isNotEmpty() -> "Replace anyway"
                    else -> "Import"
                })
            }
        },
    )
}
