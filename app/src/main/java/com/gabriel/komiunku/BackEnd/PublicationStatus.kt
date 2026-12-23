package com.gabriel.komiunku.BackEnd

enum class PublicationStatus(val databaseValue: Int, val label: String) {
    UNKNOWN(0, "Unknown"),
    ONGOING(1, "Ongoing"),
    COMPLETED(2, "Completed"),
    HIATUS(3, "Hiatus"),
    CANCELLED(4, "Cancelled"),
    ONE_SHOT(5, "One-shot");

    companion object {
        fun fromDatabase(value: Int) =
            entries.firstOrNull { it.databaseValue == value } ?: UNKNOWN

        fun fromXml(value: String?) =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: UNKNOWN
    }
}

// ========== MODELS ==========

data class PublicationInfo(
    val author: String = "",
    val artist: String = "",
    val status: PublicationStatus = PublicationStatus.UNKNOWN,
)
