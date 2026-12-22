package com.gabriel.komiunku.ui.Screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.ui.Components.DirectoryPicker
import com.gabriel.komiunku.ui.Components.ExpandableSection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ========== SCREENS ==========

@Composable
fun SettingsScreen() {
    Column(
        modifier =
            SettingsStyle.container
                .verticalScroll(rememberScrollState()),
    ) {
        MainFolderSection()
    }
}

// ========== COMPONENTS ==========

@Composable
private fun MainFolderSection() {
    // ========== STATE ==========

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mainFolder by remember {
        mutableStateOf(AppSettings.getMainFolder(context))
    }

    var scanOutput by remember {
        mutableStateOf("")
    }

    var isScanning by remember {
        mutableStateOf(false)
    }

    // ========== ACTIONS ==========

    fun scanCBZFiles() {
        val directoryUri = mainFolder ?: return

        isScanning = true
        scanOutput = "Scanning..."

        scope.launch {
            try {
                scanOutput =
                    withContext(Dispatchers.IO) {
                        val cbzDirectory =
                            MainFolderManager.getOrCreateCBZDirectory(
                                context,
                                directoryUri,
                            )

                        val files =
                            MainFolderManager.findCBZFiles(cbzDirectory)

                        buildString {
                            appendLine("Found ${files.size} CBZ files")
                            appendLine()

                            for (file in files) {
                                appendLine(file.uri.toString())
                            }
                        }
                    }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                scanOutput = "Error: ${exception.message}"
            } finally {
                isScanning = false
            }
        }
    }

    // ========== LAYOUT ==========

    ExpandableSection(
        title = "Main Folder",
    ) {
        if (!isScanning) {
            DirectoryPicker(
                onDirectorySelectedEvent = { directoryUri ->
                    AppSettings.saveMainFolder(
                        context,
                        directoryUri,
                    )

                    mainFolder = directoryUri
                    scanOutput = ""
                },
            )
        }

        Text(
            text =
                mainFolder?.toString()
                    ?: "No directory selected",
        )

        Button(
            onClick = {
                scanCBZFiles()
            },
            enabled = mainFolder != null && !isScanning,
        ) {
            Text("Scan CBZ Files")
        }

        OutlinedTextField(
            value = scanOutput,
            onValueChange = {},
            readOnly = true,
            singleLine = false,
            modifier = SettingsStyle.debugOutput,
        )
    }
}

// ========== STYLES ==========

private object SettingsStyle {
    val container =
        Modifier
            .fillMaxSize()
            .padding(8.dp)

    val debugOutput =
        Modifier
            .fillMaxWidth()
            .height(250.dp)
}
