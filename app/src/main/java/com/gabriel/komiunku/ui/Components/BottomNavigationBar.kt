package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.ui.Screen

// ========== COMPONENTS ==========

@Composable
fun BottomNavigationBar(onScreenSelected: (Screen) -> Unit) {
    NavigationBar {
        Screen.entries.forEach { screen ->

            TextButton(
                onClick = {
                    onScreenSelected(screen)
                },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    text = screen.label,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
