package com.gabriel.komiunku.ui.Components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

// ========== COMPONENTS ==========

@Composable
fun DirectoryPicker(onDirectorySelectedEvent: (Uri) -> Unit) {
    val context = LocalContext.current

    val directoryLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { directoryUri ->

            if (directoryUri != null) {
                context.contentResolver.takePersistableUriPermission(
                    directoryUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )

                onDirectorySelectedEvent(directoryUri)
            }
        }

    Button(
        onClick = {
            directoryLauncher.launch(null)
        },
    ) {
        Text("Select directory")
    }
}
