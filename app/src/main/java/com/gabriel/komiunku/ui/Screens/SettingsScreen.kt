package com.gabriel.komiunku.ui.Screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.DisplaySetting
import com.gabriel.komiunku.ui.Components.DirectoryPicker
import com.gabriel.komiunku.ui.Components.ExpandableSection
import com.gabriel.komiunku.ui.Components.NumericSetting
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
        com.gabriel.komiunku.ui.Components.BinSection()
        ConstantsSection()
        com.gabriel.komiunku.ui.Components.VersioningSection()
    }
}

// ========== COMPONENTS ==========
@Composable
private fun ConstantsSection() {
    // ========== STATE ==========

    val context = LocalContext.current

    var settings by remember {
        mutableStateOf(
            DisplaySetting.entries.associateWith { setting ->
                AppSettings.getDisplaySetting(
                    context,
                    setting,
                )
            },
        )
    }

    // ========== ACTIONS ==========

    fun updateSetting(
        setting: DisplaySetting,
        value: Int,
    ) {
        AppSettings.saveDisplaySetting(
            context,
            setting,
            value,
        )

        settings = settings + (setting to value)
    }

    fun restoreDefaults() {
        AppSettings.restoreDisplayDefaults(context)

        settings =
            DisplaySetting.entries.associateWith {
                it.defaultValue
            }
    }

    // ========== LAYOUT ==========

    ExpandableSection(
        title = "Constants",
    ) {
        for (setting in DisplaySetting.entries) {
            val label =
                when (setting) {
                    DisplaySetting.CONTINUE_READING_LIMIT -> {
                        "Library row limit"
                    }

                    DisplaySetting.SUGGESTIONS_LIMIT -> "Suggestions limit"

                    DisplaySetting.CHAPTERS_PER_PAGE -> {
                        "Chapters per page"
                    }
                }

            NumericSetting(
                label = label,
                value = settings.getValue(setting),
                step = setting.step,
                minimum = setting.minimum,
                onValueChangedEvent = { newValue ->
                    updateSetting(setting, newValue)
                },
            )
        }

        OutlinedButton(
            onClick = {
                restoreDefaults()
            },
        ) {
            Text("Restore defaults")
        }
    }
}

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

    var isExporting by remember {
        mutableStateOf(false)
    }

    var hasScanResults by remember {
        mutableStateOf(false)
    }

    var exportMessage by remember {
        mutableStateOf("")
    }

    // ========== ACTIONS ==========

    fun scanCBZFiles() {
        val directoryUri = mainFolder ?: return

        isScanning = true
        hasScanResults = false
        exportMessage = ""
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

                hasScanResults = true
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                scanOutput = "Error: ${exception.message}"
            } finally {
                isScanning = false
            }
        }
    }

    fun exportScanResults() {
        val directoryUri = mainFolder ?: return

        if (isExporting || isScanning || !hasScanResults) {
            return
        }

        isExporting = true
        exportMessage = ""

        scope.launch {
            try {
                val fileName =
                    withContext(Dispatchers.IO) {
                        MainFolderManager.exportDebugPaths(
                            context = context,
                            mainFolderUri = directoryUri,
                            content = scanOutput,
                        )
                    }

                scanOutput = ""
                hasScanResults = false
                exportMessage = "Saved to Debug/$fileName"
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                exportMessage = "Export failed: ${exception.message}"
            } finally {
                isExporting = false
            }
        }
    }

    // ========== LAYOUT ==========

    ExpandableSection(
        title = "Main Folder",
    ) {
        if (!isScanning && !isExporting) {
            DirectoryPicker(
                onDirectorySelectedEvent = { directoryUri ->
                    AppSettings.saveMainFolder(
                        context,
                        directoryUri,
                    )

                    com.gabriel.komiunku.BackEnd.Versioning.VersionJob.schedule(context)
                    mainFolder = directoryUri
                    scanOutput = ""
                    hasScanResults = false
                    exportMessage = ""
                    scope.launch {
                        val warning = withContext(Dispatchers.IO) {
                            MainFolderManager.ensureNoMedia(context, directoryUri)
                        }
                        if (mainFolder == directoryUri && warning != null) {
                            exportMessage = warning
                        }
                    }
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
            enabled = mainFolder != null && !isScanning && !isExporting,
        ) {
            Text("Scan CBZ Files")
        }

        Button(
            onClick = {
                exportScanResults()
            },
            enabled = hasScanResults && !isScanning && !isExporting,
            modifier = SettingsStyle.debugOutput,
            shape = RoundedCornerShape(8.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = Color.Gray.copy(alpha = 0.2f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    disabledContainerColor = Color.Gray.copy(alpha = 0.1f),
                    disabledContentColor = Color.Gray,
                ),
        ) {
            Text(
                text = scanOutput,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
            )
        }

        if (exportMessage.isNotEmpty()) {
            Text(
                text = exportMessage,
            )
        }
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
