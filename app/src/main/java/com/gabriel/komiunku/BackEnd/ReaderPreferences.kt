package com.gabriel.komiunku.BackEnd

import android.content.Context

// ========== MODELS ==========

enum class ReadingMode(val label: String) {
    LEFT_TO_RIGHT("Left to right"),
    RIGHT_TO_LEFT("Right to left"),
    VERTICAL("Vertical"),
    CONTINUOUS("Continuous"),
}

enum class PageScale(val label: String) {
    FIT("Fit screen"),
    WIDTH("Fit width"),
    HEIGHT("Fit height"),
    ORIGINAL("Decoded size"),
    SMART("Smart fit"),
}

data class ReaderOptions(
    val mode: ReadingMode = ReadingMode.LEFT_TO_RIGHT,
    val scale: PageScale = PageScale.FIT,
    val tapEdges: Boolean = true,
    val keepAwake: Boolean = false,
) {
    fun tapStep(fraction: Float): Int {
        if (!tapEdges || fraction in 0.3f..0.7f) {
            return 0
        }
        val forward = (fraction > 0.7f) != (mode == ReadingMode.RIGHT_TO_LEFT)
        return if (forward) { 1 } else { -1 }
    }
}

// ========== PREFERENCES ==========

class ReaderPreferences(context: Context, mangaID: Long) {
    private val store = context.getSharedPreferences("Reader", Context.MODE_PRIVATE)
    private val prefix = "manga.$mangaID."

    fun load(): ReaderOptions {
        val mode = store.getString(prefix + "mode", null)
        val scale = store.getString(prefix + "scale", null)
        return ReaderOptions(
            mode = ReadingMode.entries.find { it.name == mode } ?: ReadingMode.LEFT_TO_RIGHT,
            scale = PageScale.entries.find { it.name == scale } ?: PageScale.FIT,
            tapEdges = store.getBoolean("tapEdges", true),
            keepAwake = store.getBoolean("keepAwake", false),
        )
    }

    fun save(options: ReaderOptions) {
        store.edit()
            .putString(prefix + "mode", options.mode.name)
            .putString(prefix + "scale", options.scale.name)
            .putBoolean("tapEdges", options.tapEdges)
            .putBoolean("keepAwake", options.keepAwake)
            .apply()
    }
}
