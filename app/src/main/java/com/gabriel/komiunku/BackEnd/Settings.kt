package com.gabriel.komiunku.settings

import android.content.Context
import android.net.Uri
// ========== ENUMS ==========

enum class StartupMode {
    LOCAL,
    ONLINE,
    LATEST,
}

enum class AppMode {
    ONLINE,
    OFFLINE,
}

// ========== SETTINGS ==========

object AppSettings {
    // ========== DISPLAY LIMITS ==========

    var ALLMANGASDisplayLIMIT: Int = 30
    private const val PREFERENCES_NAME = "AppSettings"
    private const val MAIN_FOLDER_KEY = "MainFolder"

    var startupMode: StartupMode = StartupMode.LATEST
    var appMode: AppMode = AppMode.OFFLINE

    // ========== ACTIONS ==========

    fun saveMainFolder(
        context: Context,
        directoryUri: Uri,
    ) {
        val preferences =
            context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )

        preferences
            .edit()
            .putString(MAIN_FOLDER_KEY, directoryUri.toString())
            .apply()
    }

    // ========== QUERIES ==========

    fun getMainFolder(context: Context): Uri? {
        val preferences =
            context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )

        val savedUri =
            preferences.getString(
                MAIN_FOLDER_KEY,
                null,
            )

        if (savedUri != null) {
            return Uri.parse(savedUri)
        } else {
            return null
        }
    }
}
