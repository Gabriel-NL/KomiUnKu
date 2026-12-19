package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.settings.AppMode
import com.gabriel.komiunku.ui.Screen

// ========== COMPONENTS ==========

@Composable
fun BottomNavigationBar(
    currentMode: AppMode,
    onScreenSelected: (Screen) -> Unit,
    onModeSwitch: () -> Unit
) {
    val screens = when (currentMode) {
        AppMode.ONLINE -> {
            listOf(
                Screen.LIBRARY,
                Screen.UPDATES,
                Screen.SOURCES,
                Screen.SETTINGS
            )
        }

        AppMode.OFFLINE -> {
            listOf(
                Screen.MY_MANGAS,
                Screen.TAGS,
                Screen.DISCOVERY,
                Screen.SETTINGS
            )
        }
    }

    val switchLabel = when (currentMode) {
        AppMode.ONLINE -> {
            "I"
        }

        AppMode.OFFLINE -> {
            "O"
        }
    }

    NavigationBar {
        screens.forEachIndexed { index, screen ->

            if (index == 2) {
                FilledIconButton(
                    onClick = onModeSwitch,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                ) {
                    Text(switchLabel)
                }
            }

            TextButton(
                onClick = {
                    onScreenSelected(screen)
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    text = screen.label,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}