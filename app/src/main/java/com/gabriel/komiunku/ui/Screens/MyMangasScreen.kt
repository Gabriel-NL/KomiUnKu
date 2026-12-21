package com.gabriel.komiunku.ui.Screens

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.gabriel.komiunku.ui.Components.DirectoryPicker

// ========== SCREENS ==========

@Composable
fun MyMangasScreen() {
    var selectedDirectory by rememberSaveable {
        mutableStateOf<Uri?>(null)
    }

    Column {
        DirectoryPicker(
            onDirectorySelectedEvent = { directoryUri ->
                selectedDirectory = directoryUri
            }
        )

        Text(text = selectedDirectory?.toString() ?: "No directory selected")
    }
}
