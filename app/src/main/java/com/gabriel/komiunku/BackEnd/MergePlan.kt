package com.gabriel.komiunku.BackEnd

// ========== MERGE OPTIONS ==========

internal data class MergeOptions(
    val number: String,
    val history: Boolean = true,
    val tags: Boolean = false,
    val aliases: Boolean = false,
    val title: Boolean = false,
)

internal fun suggestChapter(numbers: List<String>): String {
    val values = numbers.map {
        if (!it.matches(Regex("""[0-9]{1,12}(?:\.[0-9]{1,8})?"""))) { return "" }
        it.toBigDecimal()
    }
    return values.maxOrNull()?.plus(java.math.BigDecimal.ONE)?.stripTrailingZeros()?.toPlainString().orEmpty()
}

internal fun insertionIndex(numbers: List<String>, number: String): Int {
    require(number.matches(Regex("""[0-9]{1,12}(?:\.[0-9]{1,8})?"""))) {
        "Enter a chapter number, for example 3 or 3.5."
    }
    val value = number.toBigDecimal()
    val existing = numbers.map { it.toBigDecimalOrNull() }
    require(existing.none { it?.compareTo(value) == 0 }) { "Chapter $number already exists." }
    val index = existing.indexOfFirst { it != null && it > value }
    return if (index < 0) { numbers.size } else { index }
}

internal fun checkUniqueContent(chapters: List<ChapterFile>, incoming: String?) {
    requireNotNull(incoming) { "Cannot read the source chapter." }
    for (chapter in chapters) {
        requireNotNull(chapter.hash) { "Cannot verify chapter ${chapter.number}." }
        require(chapter.hash != incoming) { "Same content as chapter ${chapter.number}." }
    }
}

internal fun mergeXml(
    original: ByteArray,
    destination: LibraryBook,
    source: LibraryBook,
    options: MergeOptions,
    id: Int,
): ByteArray {
    require(source.chapters.size == 1) { "Only single-chapter manga can be added." }
    var xml = original
    if (options.tags) {
        xml = ComicInfoManager.rewriteTags(xml, normalizeTags(destination.tags + source.tags))
    }
    if (options.aliases || options.title) {
        val names = destination.alternativeNames.toMutableSet()
        if (options.aliases) { names.addAll(source.alternativeNames) }
        if (options.title) { names.add(source.name) }
        names.remove(destination.name)
        xml = ComicInfoManager.rewriteNames(xml, destination.name, names.toList())
    }
    val root = ComicInfoManager.parseRoot(xml.decodeToString())
    val parent = root.getElementsByTagName("Chapters").item(0)
    val position = insertionIndex(destination.chapters.map { it.number }, options.number)
    val chapter = root.ownerDocument.createElement("Chapter").apply {
        setAttribute("ID", id.toString())
        setAttribute("Number", options.number)
        setAttribute("File", "Chapter ${options.number}.cbz")
    }
    parent.insertBefore(chapter, root.getElementsByTagName("Chapter").item(position))
    return ComicInfoManager.serialize(root)
}
