package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditTagsDialog(
    currentTags: Set<String>,
    availableTags: Set<String>,
    isSaving: Boolean,
    errorMessage: String?,
    onDismissEvent: () -> Unit,
    onSaveTagsEvent: (Set<String>) -> Unit,
) {
    var selected by rememberSaveable(currentTags) { mutableStateOf(HashSet(currentTags)) }
    var input by rememberSaveable { mutableStateOf("") }
    val query = input.trim().lowercase()
    val duplicate = query in selected
    val canAdd = query.isNotEmpty() && !duplicate && !isSaving
    val matches = remember(availableTags, currentTags, selected, query) {
        (availableTags + currentTags).filter { it !in selected && it.contains(query) }.sorted()
    }

    fun addTag(tag: String) {
        selected = HashSet(selected + tag)
        input = ""
    }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismissEvent() },
        title = { Text("Edit tags") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Current tags", style = MaterialTheme.typography.titleSmall)
                if (selected.isEmpty()) {
                    Text("No tags selected.")
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (tag in selected.sorted()) {
                            InputChip(
                                selected = true,
                                enabled = !isSaving,
                                onClick = { selected = HashSet(selected - tag) },
                                label = { Text(tag) },
                                trailingIcon = { Text("×") },
                                modifier = Modifier.semantics { contentDescription = "Remove $tag" },
                            )
                        }
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        enabled = !isSaving,
                        singleLine = true,
                        label = { Text("Find or add a tag") },
                        isError = duplicate,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (canAdd) addTag(query) }),
                    )
                    IconButton(
                        enabled = canAdd,
                        onClick = { addTag(query) },
                        modifier = Modifier.semantics { contentDescription = "Add tag" },
                    ) { Text("+", style = MaterialTheme.typography.headlineSmall) }
                }
                if (duplicate) {
                    Text("Tag already selected.", color = MaterialTheme.colorScheme.error)
                }
                Text("Available tags", style = MaterialTheme.typography.titleSmall)
                if (matches.isEmpty()) {
                    Text("No matching tags.")
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (tag in matches) {
                            AssistChip(
                                enabled = !isSaving,
                                onClick = { addTag(tag) },
                                label = { Text(tag) },
                            )
                        }
                    }
                }
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismissEvent) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                enabled = !isSaving && selected != currentTags,
                onClick = { onSaveTagsEvent(selected.toSet()) },
            ) { Text(if (isSaving) "Saving…" else "Save") }
        },
    )
}
