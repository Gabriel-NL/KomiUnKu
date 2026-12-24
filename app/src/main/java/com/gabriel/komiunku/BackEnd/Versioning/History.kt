package com.gabriel.komiunku.BackEnd.Versioning

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.security.MessageDigest
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

// ========== MODELS ==========

internal data class Field(val id: Long, val name: String)
internal data class Delta(val key: Field, val before: List<String>?, val after: List<String>?, val at: String)
internal data class Version(
    val id: Long, val type: String, val created: String, val updated: String,
    val changes: List<Delta>, val target: Long = 0,
) {
    val day get() = OffsetDateTime.parse(created).toLocalDate()
    val month get() = YearMonth.from(day)
}

internal data class Report(
    val library: String, val type: String, val period: String, val created: String,
    val history: List<Version>, val first: String, val zone: String,
)

internal val monthFormat = DateTimeFormatter.ofPattern("MMMMyyyy", Locale.ENGLISH)
internal fun stamp(at: String) = OffsetDateTime.parse(at)
    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss", Locale.ROOT))

internal fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it) }

// ========== TIMELINE ==========

internal fun squash(changes: List<Delta>): List<Delta> {
    val merged = linkedMapOf<Field, Delta>()
    for (change in changes) {
        val previous = merged[change.key]
        if (previous == null) {
            merged[change.key] = change
        } else {
            check(previous.after == change.before) { "History conflict for ${change.key}" }
            merged[change.key] = change.copy(before = previous.before)
        }
    }
    return merged.values.filter { it.before != it.after }
}

internal fun nextVersion(history: List<Version>, edits: List<Delta>, at: String, target: Long? = null): Version {
    val last = history.lastOrNull()
    if (target == null && last?.type == "DAILY" && last.day == OffsetDateTime.parse(at).toLocalDate()) {
        return last.copy(updated = at, changes = squash(last.changes + edits))
    }
    return Version((last?.id ?: 0) + 1, if (target == null) { "DAILY" } else { "RESTORE" },
        at, at, squash(edits), target ?: 0)
}

internal fun timeline(reports: List<Report>): List<Version> {
    require(reports.map { it.library }.distinct().size <= 1)
    val records = reports.flatMap { it.history }.distinct().sortedBy { it.id }
    records.forEachIndexed { i, version ->
        check(version.id == i + 1L) { "Missing or conflicting version ${i + 1}" }
    }
    return records
}

internal fun rollback(records: List<Version>, target: Long, at: String): List<Delta> {
    require(target in 0..records.size.toLong())
    val retired = records.flatMap { it.changes }.mapNotNull { change ->
        change.key.name.removePrefix("Merge:").takeIf { change.key.name.startsWith("Merge:") }
            ?.substringBefore(':')?.toLongOrNull()
    }.toSet()
    val reversible = records.drop(target.toInt()).flatMap { it.changes }.filter {
        !it.key.name.startsWith("Merge:") && !it.key.name.startsWith("Import:") && it.key.id !in retired
    }
    return squash(reversible.asReversed().map {
        Delta(it.key, it.after, it.before, at)
    })
}

internal fun closedMonths(first: LocalDate, now: LocalDate) =
    generateSequence(YearMonth.from(first)) { it.plusMonths(1) }
        .takeWhile { it < YearMonth.from(now) }.toList()

internal fun covers(archive: Report, source: Report): Boolean {
    if (archive.library != source.library || archive.zone != source.zone || archive.first != source.first) {
        return false
    }
    if (source.history.isEmpty() && source.type != "MONTHLY") { return false }
    val valid = when (archive.type) {
        "YEARLY" -> source.type in setOf("DAILY", "MONTHLY") && source.period.take(4) == archive.period
        "MONTHLY" -> source.type == "DAILY" && source.period.take(7) == archive.period
        else -> false
    }
    return valid && archive.history.containsAll(source.history)
}

// ========== CLEANUP ==========

internal fun <K> removeVerified(
    archive: K,
    sources: List<K>,
    expected: Map<K, String>,
    fingerprint: (K) -> String,
    remove: (K) -> Boolean,
) {
    require(archive !in sources && sources.size == sources.distinct().size)
    check(expected.keys == (sources + archive).toSet())
    fun verify(key: K) {
        check(fingerprint(key) == expected.getValue(key)) { "Files changed. Review the list again." }
    }
    expected.keys.forEach { verify(it) }
    for ((index, key) in sources.withIndex()) {
        verify(archive)
        verify(key)
        check(remove(key)) { "Removed $index files. Could not remove the next file." }
    }
}

// ========== XML ==========

internal fun xmlRoot(text: String): Element {
    require(!text.contains("<!DOCTYPE", true))
    return DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(InputSource(StringReader(text))).documentElement
}

internal fun Element.children(tag: String) = (0 until childNodes.length)
    .mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == tag }

private fun values(tag: String, data: List<String>?): String {
    if (data == null) { return "<$tag missing='true'/>" }
    return data.joinToString("", "<$tag>", "</$tag>") {
        "<Value>" + it.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\r", "&#13;") + "</Value>"
    }
}

private fun changesXml(changes: List<Delta>) = changes.joinToString("") {
    "<Change manga='${it.key.id}' field='${it.key.name}' at='${it.at}'>" +
        values("Before", it.before) + values("After", it.after) + "</Change>"
}

internal fun Report.xml(): String = buildString {
    append("<Versioning schema='1' library='$library' type='$type' period='$period' created='$created' first='$first' zone='$zone'>")
    if (type == "YEARLY" || type == "MONTHLY") {
        append("<SquashedChanges>${changesXml(squash(history.flatMap { it.changes }))}</SquashedChanges>")
    }
    if (type == "YEARLY") {
        append("<Months>")
        val start = OffsetDateTime.parse(first).atZoneSameInstant(ZoneId.of(zone)).toLocalDate()
        val end = LocalDate.of(period.toInt() + 1, 1, 1)
        for (month in closedMonths(start, end).filter { it.year == period.toInt() }) {
            val entries = history.filter { it.month == month }
            val ids = entries.joinToString(",") { it.id.toString() }
            append("<Month period='$month' records='$ids'>")
            append(changesXml(squash(entries.flatMap { it.changes })))
            append("</Month>")
        }
        append("</Months>")
    }
    append("<History>")
    for (v in history) {
        val body = changesXml(v.changes)
        if (v.type == "RESTORE") {
            append("<RestoredFrom source='${v.id - 1}' target='${v.target}'/>")
        }
        append("<Version id='${v.id}' type='${v.type}' created='${v.created}' updated='${v.updated}' target='${v.target}' checksum='${digest(body.toByteArray())}'>$body</Version>")
    }
    append("</History></Versioning>")
}

internal fun parseReport(text: String): Report {
    val root = xmlRoot(text)
    require(root.tagName == "Versioning" && root.getAttribute("schema") == "1")
    fun attr(key: String) = root.getAttribute(key)
    val entries = root.children("History").single().children("Version").map { v ->
        val changes = v.children("Change").map { node ->
            fun read(tag: String): List<String>? {
                val element = node.children(tag).single()
                if (element.getAttribute("missing") == "true") { return null }
                return element.children("Value").map { it.textContent }
            }
            Delta(Field(node.getAttribute("manga").toLong(), node.getAttribute("field")),
                read("Before"), read("After"), node.getAttribute("at"))
        }
        Version(v.getAttribute("id").toLong(), v.getAttribute("type"), v.getAttribute("created"),
            v.getAttribute("updated"), changes, v.getAttribute("target").toLong())
    }
    val report = Report(attr("library"), attr("type"), attr("period"), attr("created"), entries,
        attr("first"), attr("zone"))
    check(report.xml() == text) { "Invalid or modified version report" }
    return report
}
