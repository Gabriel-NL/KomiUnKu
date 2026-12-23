package com.gabriel.komiunku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gabriel.komiunku.ui.MainScreen
import com.gabriel.komiunku.ui.theme.KomiUnKuTheme

// ========== ACTIVITY ==========

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        com.gabriel.komiunku.BackEnd.Versioning.VersionJob.schedule(this)
        enableEdgeToEdge()

        setContent {
            KomiUnKuTheme {
                MainScreen()
            }
        }
    }
}