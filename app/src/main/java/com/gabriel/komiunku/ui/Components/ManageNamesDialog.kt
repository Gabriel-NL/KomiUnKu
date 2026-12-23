package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp

// ========== COMPONENTS ==========

@Composable
fun ManageNamesDialog(
    officialName: String,
    alternativeNames: List<String>,
    isSaving: Boolean,
    errorMessage: String?,
    onDismissEvent: () -> Unit,
    onSaveNamesEvent: (String, List<String>) -> Unit,
) {
    val original = remember(officialName, alternativeNames) {
        (listOf(officialName) + alternativeNames).distinct()
    }
    var names by rememberSaveable(original) { mutableStateOf(ArrayList(original)) }
    var selected by rememberSaveable(original) { mutableIntStateOf(0) }
    val trimmed = names.map { it.trim() }
    val validation = when {
        trimmed.any { it.isEmpty() } -> "Names cannot be empty."
        trimmed.distinct().size != trimmed.size -> "Duplicate names are not allowed."
        else -> null
    }
    val changed = selected != 0 || trimmed != original
    val scroll = rememberScrollState()
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(scroll.maxValue, adding) {
        if (adding && scroll.maxValue > scroll.value) {
            scroll.scrollTo(scroll.maxValue)
            adding = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismissEvent() },
        title = { Text("Manage names") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                        .heightIn(max = 320.dp).verticalScroll(scroll).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (index in names.indices) {
                        val current = index == selected
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = current,
                                enabled = !isSaving,
                                onClick = { selected = index },
                                modifier = Modifier.semantics {
                                    contentDescription = "Use ${names[index]} as official name"
                                },
                            )
                            OutlinedTextField(
                                value = names[index],
                                onValueChange = { value ->
                                    names = ArrayList(names).apply { set(index, value) }
                                },
                                enabled = !isSaving,
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                label = { Text(if (current) "Official name" else "Alternative name") },
                            )
                            if (!current) {
                                IconButton(
                                    enabled = !isSaving,
                                    onClick = {
                                        names = ArrayList(names).apply { removeAt(index) }
                                        if (index < selected) {
                                            selected--
                                        }
                                    },
                                    modifier = Modifier.semantics {
                                        contentDescription = "Remove ${names[index]}"
                                    },
                                ) { Text("×") }
                            }
                        }
                    }
                }
                TextButton(
                    enabled = !isSaving && trimmed.none { it.isEmpty() },
                    onClick = {
                        names = ArrayList(names).apply { add("") }
                        adding = true
                    },
                ) { Text("+ Add alternative name") }
                (validation ?: errorMessage)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismissEvent) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                enabled = changed && validation == null && !isSaving,
                onClick = {
                    onSaveNamesEvent(trimmed[selected], trimmed.filterIndexed { i, _ -> i != selected })
                },
            ) { Text(if (isSaving) "Saving…" else "Save") }
        },
    )
}
