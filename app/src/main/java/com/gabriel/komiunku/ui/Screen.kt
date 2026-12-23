package com.gabriel.komiunku.ui

// ========== ENUMS ==========

enum class Screen(
    val label: String,
) {
    LIBRARY("Library"),
    UPDATES("Updates"),
    DISCOVERY("Discovery"),
    SETTINGS("Settings"),
}

enum class SubScreen {
    VIEW_ALL,
    MANGA_DETAILS,
    UPDATE_COMPARISON,
    READER,
}
