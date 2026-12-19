package com.gabriel.komiunku.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.gabriel.komiunku.settings.AppMode
import com.gabriel.komiunku.settings.AppSettings
import com.gabriel.komiunku.settings.StartupMode
import com.gabriel.komiunku.ui.Components.BottomNavigationBar
import com.gabriel.komiunku.ui.Screens.*
import com.gabriel.komiunku.ui.theme.KomiUnKuTheme

// ========== SCREENS ==========

@Composable
fun MainScreen() {

    // ========== STATE ==========

    var currentMode by rememberSaveable {
        mutableStateOf(
            when (AppSettings.startupMode) {
                StartupMode.LOCAL -> {
                    AppMode.OFFLINE
                }

                StartupMode.ONLINE -> {
                    AppMode.ONLINE
                }

                StartupMode.LATEST -> {
                    AppMode.ONLINE
                }
            }
        )
    }

    var currentScreen by rememberSaveable {
        mutableStateOf(
            when (currentMode) {
                AppMode.ONLINE -> {
                    Screen.LIBRARY
                }

                AppMode.OFFLINE -> {
                    Screen.MY_MANGAS
                }
            }
        )
    }

    // ========== ACTIONS ==========

    fun switchMode() {
        if (currentMode == AppMode.ONLINE) {
            currentMode = AppMode.OFFLINE
            currentScreen = Screen.MY_MANGAS
        } else {
            currentMode = AppMode.ONLINE
            currentScreen = Screen.LIBRARY
        }
    }

    // ========== LAYOUT ==========

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            BottomNavigationBar(
                currentMode = currentMode,
                onScreenSelected = { screen ->
                    currentScreen = screen
                },
                onModeSwitch = {
                    switchMode()
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            ScreenContent(currentScreen)
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun ScreenContent(currentScreen: Screen) {
    when (currentScreen) {
        Screen.LIBRARY -> {
            LibraryScreen()
        }

        Screen.UPDATES -> {
            UpdatesScreen()
        }

        Screen.SOURCES -> {
            SourcesScreen()
        }

        Screen.SETTINGS -> {
            SettingsScreen()
        }

        Screen.MY_MANGAS -> {
            MyMangasScreen()
        }

        Screen.TAGS -> {
            TagsScreen()
        }

        Screen.DISCOVERY -> {
            DiscoveryScreen()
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