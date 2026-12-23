package com.gabriel.komiunku.ui

import androidx.compose.foundation.layout.*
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
    var previous by rememberSaveable { mutableStateOf(longArrayOf()) }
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
                BottomNavigationBar(
                    onScreenSelected = { screen ->
                        currentScreen = screen
                    },
                )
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

                SubScreen.MANGA_DETAILS -> {
                    val mangaID = selectedMangaID

                    if (mangaID != null) {
                        key(mangaID) {
                            MangaDetailsScreen(
                                mangaID = mangaID,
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
                            onViewAllClickEvent = {
                                currentSubScreen = SubScreen.VIEW_ALL
                            },
                            onMangaCardClickEvent = openDetails,
                        )
                    }
                }
            }
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun ScreenContent(
    currentScreen: Screen,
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
            UpdatesScreen()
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
