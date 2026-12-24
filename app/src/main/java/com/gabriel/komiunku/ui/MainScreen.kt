package com.gabriel.komiunku.ui

import androidx.compose.foundation.layout.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.ui.ViewModels.UpdatesViewModel
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.gabriel.komiunku.ui.Components.BottomNavigationBar
import com.gabriel.komiunku.ui.Screens.*
import com.gabriel.komiunku.ui.theme.KomiUnKuTheme

// ========== SCREENS ==========

@Composable
fun MainScreen() {
    // ========== STATE ==========

    var currentScreen by rememberSaveable {
        mutableStateOf(Screen.LIBRARY)
    }
    var currentSubScreen by rememberSaveable {
        mutableStateOf<SubScreen?>(null)
    }
    var selectedMangaID by rememberSaveable {
        mutableStateOf<Long?>(null)
    }
    var detailsOrigin by rememberSaveable {
        mutableStateOf<SubScreen?>(null)
    }
    var comparisonLibrary by rememberSaveable { mutableStateOf("") }
    var previous by rememberSaveable { mutableStateOf(longArrayOf()) }
    var undo by remember { mutableStateOf<Long?>(null) }
    val library = viewModel<com.gabriel.komiunku.ui.ViewModels.LibraryViewModel>()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(undo) {
        if (undo != null) { kotlinx.coroutines.delay(5000); undo = null }
    }
    val screenStates = rememberSaveableStateHolder()
    val openDetails: (Long) -> Unit = { mangaID ->
        detailsOrigin = currentSubScreen
        selectedMangaID = mangaID
        currentSubScreen = SubScreen.MANGA_DETAILS
    }

    // ========== LAYOUT ==========

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            if (currentSubScreen == null) {
                val updates = if (currentScreen == Screen.UPDATES) {
                    viewModel<UpdatesViewModel>()
                } else { null }
                Box(Modifier.pointerInput(updates) {
                    detectTapGestures(onTap = { updates?.collapse() })
                }) {
                    BottomNavigationBar(
                        onScreenSelected = { screen ->
                            updates?.collapse()
                            currentScreen = screen
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            contentAlignment = Alignment.Center,
        ) {
            when (currentSubScreen) {
                SubScreen.VIEW_ALL -> {
                    screenStates.SaveableStateProvider(SubScreen.VIEW_ALL.name) {
                        AllMangasScreen(
                            onMangaCardClickEvent = openDetails,
                            onBackClickEvent = {
                                screenStates.removeState(SubScreen.VIEW_ALL.name)
                                currentSubScreen = null
                            },
                        )
                    }
                }

                SubScreen.UPDATE_COMPARISON -> {
                    UpdateComparisonScreen(comparisonLibrary, selectedMangaID ?: 0L) {
                        selectedMangaID = null
                        currentSubScreen = null
                    }
                }

                SubScreen.MANGA_DETAILS -> {
                    val mangaID = selectedMangaID

                    if (mangaID != null) {
                        key(mangaID) {
                            MangaDetailsScreen(
                                onBinned = { id ->
                                    undo = id
                                    previous = longArrayOf()
                                    selectedMangaID = null
                                    currentSubScreen = detailsOrigin
                                    detailsOrigin = null
                                },
                                mangaID = mangaID,
                                onMerged = { removed -> previous = previous.filterNot { it == removed }.toLongArray() },
                                onSuggestion = { next ->
                                    previous = previous + mangaID
                                    selectedMangaID = next
                                },
                                onBackClickEvent = {
                                    if (previous.isNotEmpty()) {
                                        selectedMangaID = previous.last()
                                        previous = previous.copyOf(previous.size - 1)
                                    } else {
                                        currentSubScreen = detailsOrigin
                                        detailsOrigin = null
                                        selectedMangaID = null
                                    }
                                },
                            )
                        }
                    } else {
                        Text("No manga selected.")
                    }
                }

                else -> {
                    screenStates.SaveableStateProvider(currentScreen.name) {
                        ScreenContent(
                            currentScreen = currentScreen,
                            onLocal = { library, id ->
                                comparisonLibrary = library
                                selectedMangaID = id
                                currentSubScreen = SubScreen.UPDATE_COMPARISON
                            },
                            onViewAllClickEvent = {
                                currentSubScreen = SubScreen.VIEW_ALL
                            },
                            onMangaCardClickEvent = openDetails,
                        )
                    }
                }
            }
            undo?.let { id ->
                Snackbar(Modifier.align(Alignment.BottomCenter), action = {
                    TextButton(onClick = {
                        undo = null
                        scope.launch {
                            try {
                                library.storage(context, true) { move(id, list().single { it.id == id }) }
                            } catch (failure: Exception) {
                                android.widget.Toast.makeText(context, failure.message, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    }) { Text("Undo") }
                }) { Text("Moved to bin") }
            }
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun ScreenContent(
    currentScreen: Screen,
    onLocal: (String, Long) -> Unit,
    onViewAllClickEvent: () -> Unit,
    onMangaCardClickEvent: (Long) -> Unit,
) {
    when (currentScreen) {
        Screen.LIBRARY -> {
            LibraryScreen(
                onViewAllClickEvent = onViewAllClickEvent,
                onMangaCardClickEvent = onMangaCardClickEvent,
            )
        }

        Screen.UPDATES -> {
            UpdatesScreen(onMangaCardClickEvent, onLocal)
        }

        Screen.DISCOVERY -> {
            DiscoveryScreen()
        }

        Screen.SETTINGS -> {
            SettingsScreen()
        }
    }
}
// ========== PREVIEW ==========

@Preview(showBackground = true)
@Composable
fun MainScreenPreview() {
    KomiUnKuTheme {
        MainScreen()
    }
}
