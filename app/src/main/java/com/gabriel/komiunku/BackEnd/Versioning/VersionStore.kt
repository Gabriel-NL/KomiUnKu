package com.gabriel.komiunku.BackEnd.Versioning

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.gabriel.komiunku.BackEnd.MainFolderManager
import com.gabriel.komiunku.settings.AppSettings
import java.time.*
import java.util.UUID
import kotlinx.coroutines.sync.Mutex

// ========== FILES ==========

internal data class Stored(val file: DocumentFile, val report: Report)
internal data class Cleanup(val label: String, val files: List<Stored>, val archive: Stored) {
    fun fingerprint() = (files + archive).associate { it.file.uri to digest(it.report.xml().toByteArray()) }
}

internal class VersionStore(val context: Context, val root: Uri) {
    companion object {
        val lock = Mutex()
        fun register(context: Context): String {
            val prefs = context.getSharedPreferences("versioning", Context.MODE_PRIVATE)
            return prefs.getString("first", null) ?: OffsetDateTime.now().toString().also {
                check(prefs.edit().putString("first", it).commit())
            }
        }
    }

    private val prefs = context.getSharedPreferences("versioning", Context.MODE_PRIVATE)
    private val constants = MainFolderManager.getOrCreateDirectory(context, root, "Constants")
    private val directory = MainFolderManager.getOrCreateDirectory(context, root, "Versioning")
    private fun folder(name: String) = directory.findFile(name) ?: checkNotNull(directory.createDirectory(name))
    private val folders = mapOf("DAILY" to folder("Daily"), "MONTHLY" to folder("Monthly"),
        "YEARLY" to folder("Yearly"), "RESTORE" to folder("Restorations"))
    val assets = folder("Covers")
    val reports = mutableListOf<Stored>()
    val history get() = timeline(reports.map { it.report })
    val first: String
    val zone: ZoneId
    val library: String
    fun now() = OffsetDateTime.now(zone).toString()

    fun read(uri: Uri) = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
    fun write(uri: Uri, bytes: ByteArray) {
        check(AppSettings.getMainFolder(context) == root)
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        check(read(uri).contentEquals(bytes)) { "Could not verify saved document" }
    }

    private fun put(parent: DocumentFile, name: String, text: String): DocumentFile {
        val file = parent.findFile(name) ?: checkNotNull(parent.createFile("text/xml", name))
        check(file.name == name)
        write(file.uri, text.toByteArray())
        return file
    }

    init {
        val pending = prefs.getString("writing:$root", null)
        if (pending != null) {
            val (kind, name, text) = pending.split('|', limit = 3)
            put(folders.getValue(kind), name, text)
            check(prefs.edit().remove("writing:$root").commit())
        }
        for ((kind, parent) in folders) {
            for (file in parent.listFiles()) {
                if (file.name?.endsWith(".xml") != true) { continue }
                val report = parseReport(read(file.uri).decodeToString())
                if (report.type == "BACKUP" && kind == "RESTORE") { continue }
                require(report.type == kind && (report.history.isNotEmpty() || kind in setOf("YEARLY", "MONTHLY")))
                require(report.history.all {
                    when (kind) {
                        "YEARLY" -> it.day.year.toString() == report.period
                        "MONTHLY" -> it.month.toString() == report.period
                        else -> it.day.toString() == report.period && it.type == kind
                    }
                })
                reports.add(Stored(file, report))
            }
        }
        val pendingIndex = prefs.getString("index:$root", null)
        if (pendingIndex != null) {
            put(constants, "Versioning.xml", pendingIndex)
            check(prefs.edit().remove("index:$root").commit())
        }
        val config = constants.findFile("Versioning.xml")?.let {
            xmlRoot(read(it.uri).decodeToString()).also { node ->
                require(node.tagName == "Versioning" && node.getAttribute("schema") == "1")
            }
        }
        fun value(name: String) = config?.children(name)?.singleOrNull()?.textContent
        val sample = reports.firstOrNull()?.report
        first = value("FirstRegistration") ?: sample?.first ?: register(context)
        zone = ZoneId.of(value("TimeZone") ?: sample?.zone ?: ZoneId.systemDefault().id)
        library = config?.getAttribute("libraryID") ?: sample?.library ?: UUID.randomUUID().toString()
        require(reports.all { it.report.library == library && it.report.zone == zone.id && it.report.first == first })
        check(history.size >= (value("LastVersionID")?.toInt() ?: 0)) { "Incomplete version history" }
        if (config == null || value("LastVersionID") != history.size.toString() ||
            value("LastMonthlyCompilation") != latest("MONTHLY") ||
            value("LastYearlyCompilation") != latest("YEARLY")) { index() }
    }

    fun latest(type: String) = reports.filter { it.report.type == type }.maxOfOrNull { it.report.period }.orEmpty()

    private fun index() {
        val text = """<Versioning schema="1" libraryID="$library">
            <FirstRegistration>$first</FirstRegistration><TimeZone>${zone.id}</TimeZone>
            <LastVersionID>${history.size}</LastVersionID>
            <LastMonthlyCompilation>${latest("MONTHLY")}</LastMonthlyCompilation>
            <LastYearlyCompilation>${latest("YEARLY")}</LastYearlyCompilation>
        </Versioning>"""
        check(prefs.edit().putString("index:$root", text).commit())
        put(constants, "Versioning.xml", text)
        check(prefs.edit().remove("index:$root").commit())
    }

    fun publish(report: Report, filename: String, existing: Stored? = null) {
        val kind = if (report.type == "BACKUP") { "RESTORE" } else { report.type }
        val parent = folders.getValue(kind)
        var name = existing?.file?.name ?: "$filename.xml"
        if (existing == null && parent.findFile(name) != null) {
            name = "$filename ${UUID.randomUUID()}.xml"
        }
        if (existing != null) {
            check(read(existing.file.uri).decodeToString() == existing.report.xml())
        }
        val text = report.xml()
        check(parseReport(text) == report)
        check(prefs.edit().putString("writing:$root", "$kind|$name|$text").commit())
        val file = put(parent, name, text)
        check(prefs.edit().remove("writing:$root").commit())
        if (report.type != "BACKUP") {
            if (existing != null) { reports.remove(existing) }
            reports.add(Stored(file, report))
            index()
        }
    }

    fun record(edits: List<Delta>, at: String, target: Long? = null) {
        if (edits.isEmpty()) { return }
        val date = OffsetDateTime.parse(at).toLocalDate()
        check(reports.none { it.report.type in setOf("MONTHLY", "YEARLY") &&
            date.toString().startsWith(it.report.period) }) { "Cannot edit a sealed period." }
        val v = nextVersion(history, edits, at, target)
        val existing = reports.singleOrNull { it.report.type == "DAILY" && it.report.history.single().id == v.id }
        val name = stamp(at) + if (target == null) { "" } else { " Restored changes" }
        publish(Report(library, v.type, v.day.toString(), v.created, listOf(v), first, zone.id), name, existing)
    }

    // ========== COMPILATION ==========

    fun compile() {
        val today = LocalDate.now(zone)
        val records = history
        check(records.none { it.day > today }) { "The clock is earlier than the latest version." }
        val start = OffsetDateTime.parse(first).atZoneSameInstant(zone).toLocalDate()
        fun archive(type: String, period: String, label: String, entries: List<Version>) {
            require(entries.all { it.day < today })
            val stored = reports.singleOrNull { it.report.type == type && it.report.period == period }
            if (stored != null) {
                check(stored.report.history == entries) { "Incomplete compilation for $period" }
                return
            }
            publish(Report(library, type, period, now(), entries, first, zone.id), "$label AllChanges compilation")
        }
        for (month in closedMonths(start, today)) {
            if (reports.any { it.report.type == "YEARLY" && it.report.period == month.year.toString() }) { continue }
            archive("MONTHLY", month.toString(), month.format(monthFormat), records.filter { it.month == month })
        }
        for (year in start.year until today.year) {
            archive("YEARLY", year.toString(), year.toString(), records.filter { it.day.year == year })
        }
    }

    // ========== CONFIRMED CLEANUP ==========

    fun choices(): List<Cleanup> = buildList {
        for (archive in reports.filter { it.report.type in setOf("MONTHLY", "YEARLY") }) {
            val r = archive.report
            val annual = r.type == "YEARLY"
            val today = LocalDate.now(zone)
            if (annual && r.period.toInt() >= today.year) { continue }
            if (!annual && YearMonth.parse(r.period) >= YearMonth.from(today)) { continue }
            val label = if (annual) { r.period } else { YearMonth.parse(r.period).format(monthFormat) }
            val sources = reports.filter { it.report.period.startsWith(r.period) }
            fun eligible(type: String) = sources.filter { it.report.type == type }
                .takeIf { list -> list.all { covers(r, it.report) } }.orEmpty()
            val days = eligible("DAILY")
            val months = if (annual) { eligible("MONTHLY") } else { emptyList() }
            if (days.isNotEmpty()) { add(Cleanup("Delete daily entries from $label", days, archive)) }
            if (months.isNotEmpty()) {
                add(Cleanup("Delete monthly entries from $label", months, archive))
                if (days.isNotEmpty()) {
                    add(Cleanup("Delete monthly and daily entries from $label", months + days, archive))
                }
            }
        }
    }

    fun deleteConfirmed(action: Cleanup) {
        val current = choices().singleOrNull { it.fingerprint() == action.fingerprint() }
            ?: error("Selection changed. Review the list again.")
        verifyAssets(current.archive.report.history.flatMap { it.changes })
        val sources = current.files.associateBy { it.file.uri }
        removeVerified(
            current.archive.file.uri, sources.keys.toList(), action.fingerprint(),
            fingerprint = { digest(read(it)) },
            remove = { uri ->
                check(AppSettings.getMainFolder(context) == root)
                val stored = sources.getValue(uri)
                stored.file.delete().also { deleted ->
                    if (deleted) {
                        prefs.edit().putString("removed:$library:$uri", stored.report.period).apply()
                        reports.remove(stored)
                    }
                }
            },
        )
        index()
    }
}
