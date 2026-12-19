package com.gabriel.komiunku.settings

// ========== ENUMS ==========

enum class StartupMode {
    LOCAL,
    ONLINE,
    LATEST
}

enum class AppMode {
    ONLINE,
    OFFLINE
}

// ========== SETTINGS ==========

object AppSettings {
    var startupMode: StartupMode = StartupMode.LATEST
    var appMode: AppMode = AppMode.OFFLINE
}