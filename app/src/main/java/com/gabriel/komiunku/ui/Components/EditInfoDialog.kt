package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.gabriel.komiunku.BackEnd.PublicationInfo
import com.gabriel.komiunku.BackEnd.PublicationStatus

// ========== COMPONENTS ==========

@Composable
fun EditInfoDialog(
    initial: PublicationInfo, description: String?, busy: Boolean, error: String?,
    dismiss: () -> Unit, save: (PublicationInfo, String) -> Unit,
) {
    var author by rememberSaveable { mutableStateOf(initial.author) }
    var artist by rememberSaveable { mutableStateOf(initial.artist) }
    var status by rememberSaveable { mutableStateOf(initial.status) }
    var summary by rememberSaveable { mutableStateOf(description.orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    val draft = PublicationInfo(author.trim(), artist.trim(), status)
    val changed = draft != initial || summary.trim() != description.orEmpty()
    AlertDialog(
        onDismissRequest = { if (!busy) { dismiss() } },
        title = { Text("Edit information") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(author, { author = it }, label = { Text("Author") },
                    enabled = !busy, singleLine = true)
                OutlinedTextField(artist, { artist = it }, label = { Text("Artist") },
                    enabled = !busy, singleLine = true)
                Box {
                    TextButton({ expanded = true }, enabled = !busy) { Text("Status: ${status.label}") }
                    DropdownMenu(expanded, { expanded = false }) {
                        PublicationStatus.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                status = option
                                expanded = false
                            })
                        }
                    }
                }
                OutlinedTextField(summary, { summary = it }, label = { Text("Description") },
                    enabled = !busy, minLines = 4)
                if (error != null) { Text(error, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                save(draft, summary.trim())
            }, enabled = !busy && changed) { Text("Save") }
        },
        dismissButton = { TextButton(dismiss, enabled = !busy) { Text("Cancel") } },
    )
}
