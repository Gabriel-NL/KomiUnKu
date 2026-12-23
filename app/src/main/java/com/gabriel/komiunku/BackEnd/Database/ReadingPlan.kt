package com.gabriel.komiunku.BackEnd.Database

// ========== MODELS ==========

data class ChapterData(
    val chapterID: Int,
    val fileLocation: String,
    val isRead: Boolean,
    val chapterNumber: String = chapterID.toString(),
)

data class ReadingTarget(val chapter: ChapterData, val page: Int = 1)

class ReadingPlan(
    val chapters: List<ChapterData>,
    lastChapter: Int?,
    lastPage: Int?,
) {
    val first = chapters.firstOrNull()?.let { ReadingTarget(it) }
    val lastUnread = chapters.firstOrNull { !it.isRead }
        ?.let { ReadingTarget(it) }
    val resume = chapters.firstOrNull { it.chapterID == lastChapter }
        ?.let { ReadingTarget(it, (lastPage ?: 1).coerceAtLeast(1)) }

    fun pageCount(size: Int): Int {
        require(size > 0)
        return if (chapters.isEmpty()) { 0 } else { 1 + (chapters.size - 1) / size }
    }

    fun page(index: Int, size: Int, newest: Boolean): List<ChapterData> {
        require(index in 0 until pageCount(size))
        val ordered = if (newest) { chapters.asReversed() } else { chapters }
        val start = index * size
        return ordered.subList(start, start + minOf(size, ordered.size - start))
    }
}
