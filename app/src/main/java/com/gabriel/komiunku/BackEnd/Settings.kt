package com.gabriel.komiunku.settings

import android.content.Context
import android.net.Uri

// ========== SETTINGS ==========

// ========== ENUMS ==========

enum class DisplaySetting(
    val key: String,
    val defaultValue: Int,
    val step: Int = 1,
    val minimum: Int = step,
) {
    CONTINUE_READING_LIMIT("ContinueReadingLimit", 9, minimum = 4),
    SUGGESTIONS_LIMIT("AllMangasLimit", 24, 4),
    CHAPTERS_PER_PAGE("ChaptersPerPage", 10);

    fun accepts(value: Int) = value >= minimum && value % step == 0
}

object AppSettings {
    // ========== DISPLAY LIMITS ==========

    private const val PREFERENCES_NAME = "AppSettings"
    private const val MAIN_FOLDER_KEY = "MainFolder"

    // ========== ACTIONS ==========

    fun saveDisplaySetting(
        context: Context,
        setting: DisplaySetting,
        value: Int,
    ) {
        require(setting.accepts(value))

        val preferences =
            context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )

        preferences
            .edit()
            .putInt(setting.key, value)
            .apply()
    }

    fun restoreDisplayDefaults(context: Context) {
        val preferences =
            context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )

        val editor = preferences.edit()

        for (setting in DisplaySetting.entries) {
            editor.remove(setting.key)
        }

        editor.apply()
    }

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

    fun getDisplaySetting(
        context: Context,
        setting: DisplaySetting,
    ): Int {
        val preferences =
            context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )

        val value = preferences.getInt(setting.key, setting.defaultValue)
        return if (setting.accepts(value)) {
            value
        } else {
            setting.defaultValue
        }
    }
}
