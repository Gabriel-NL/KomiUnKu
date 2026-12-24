package com.gabriel.komiunku.BackEnd.Database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.gabriel.komiunku.BackEnd.LibraryBook
import kotlin.random.Random

// ========== REPOSITORY ==========

class MangaRepository(
    context: Context,
) {
    private val databaseManager =
        DatabaseManager.getInstance(context)

    // ========== ACTIONS ==========

    fun updateReadingProgress(
        mangaID: Long,
        chapterID: Int,
        page: Int,
        anonymousMode: Boolean = false,
        completed: Boolean = false,
    ) {
        if (anonymousMode) {
            return
        }

        val db = databaseManager.writableDatabase

        val values =
            ContentValues().apply {
                put("DateLastOpened", System.currentTimeMillis())
                put("LastOpenedChapter", chapterID)
                put("LastOpenedPage", page)
            }

        db.beginTransaction()
        try {
            val changed = db.update(
                MangaTable.TABLE_NAME,
                values,
                "MangaID = ? AND AnonymousMode = 0 AND IsTrashed = 0",
                arrayOf(mangaID.toString()),
            )
            if (completed && changed == 1) {
                db.execSQL(
                    "UPDATE MangaChapter SET IsRead = 1 WHERE MangaID = ? AND ChapterID = ?",
                    arrayOf<Any>(mangaID, chapterID),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ========== PERMANENT MERGE ==========

    internal fun nextChapterID(id: Long): Int =
        databaseManager.readableDatabase.rawQuery(
            "SELECT COALESCE(MAX(ChapterID), 0) FROM MangaChapter WHERE MangaID = ?",
            arrayOf(id.toString()),
        ).use {
            check(it.moveToFirst())
            Math.addExact(it.getInt(0), 1)
        }

    internal fun mergeCommitted(token: String): Boolean {
        val db = databaseManager.writableDatabase
        db.execSQL("CREATE TABLE IF NOT EXISTS CompletedMerge (Token TEXT PRIMARY KEY)")
        return db.rawQuery("SELECT 1 FROM CompletedMerge WHERE Token = ?", arrayOf(token)).use {
            it.moveToFirst()
        }
    }

    internal fun merge(
        token: String, destination: Long, original: String, book: LibraryBook,
        source: Long, sourceBook: LibraryBook, chapter: Int, transfer: Boolean,
    ) {
        check(destination != source && !mergeCommitted(token))
        val db = databaseManager.writableDatabase
        db.beginTransaction()
        try {
            check(findMangaID(db, sourceBook.location) == source)
            check(nextChapterID(destination) == chapter)
            val key = arrayOf(source.toString())
            val oldChapter = sourceBook.chapters.single().id
            // Nested registration participates in the outer SQLite transaction.
            getOrRegisterManga(book, destination, original)
            if (transfer) {
                db.execSQL(
                    """UPDATE MangaChapter SET IsRead = (
                        SELECT IsRead FROM MangaChapter WHERE MangaID = ? AND ChapterID = ?
                    ) WHERE MangaID = ? AND ChapterID = ?""",
                    arrayOf<Any>(source, oldChapter, destination, chapter),
                )
                db.rawQuery(
                    "SELECT DateLastOpened, LastOpenedPage, LastOpenedChapter FROM Manga WHERE MangaID = ?", key,
                ).use { cursor ->
                    check(cursor.moveToFirst())
                    if (!cursor.isNull(0) && cursor.getInt(2) == oldChapter) {
                        val date = cursor.getLong(0)
                        db.execSQL(
                            """UPDATE Manga SET DateLastOpened = ?, LastOpenedPage = ?, LastOpenedChapter = ?
                               WHERE MangaID = ? AND (DateLastOpened IS NULL OR DateLastOpened < ?)""",
                            arrayOf<Any>(date, cursor.getInt(1).coerceAtLeast(1), chapter, destination, date),
                        )
                    }
                }
            }
            db.execSQL("INSERT OR IGNORE INTO RetiredManga VALUES (?)", arrayOf(source))
            check(db.delete("Manga", "MangaID = ?", key) == 1)
            db.execSQL("INSERT INTO CompletedMerge VALUES (?)", arrayOf(token))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getOrRegisterManga(
        book: LibraryBook,
        expectedID: Long? = null,
        previousLocation: String = book.location,
    ): Long {
        require(book.chapters.isNotEmpty() && book.chapters.all { it.id > 0 })
        require(book.chapters.distinctBy { it.id }.size == book.chapters.size)
        require(book.chapters.distinctBy { it.location }.size == book.chapters.size)
        val db = databaseManager.writableDatabase
        db.beginTransaction()
        try {
            val existing = findMangaID(db, previousLocation)
            check(existing == null || location(existing) != null) { "Restore this manga from the bin first." }
            if (expectedID != null) {
                check(existing == expectedID) { "The manga location changed. Refresh the library." }
            }
            val preferred = book.folderID?.takeIf { id ->
                db.rawQuery("SELECT 1 FROM Manga WHERE MangaID = ? UNION SELECT 1 FROM RetiredManga WHERE MangaID=?", arrayOf(id.toString(), id.toString()))
                    .use { !it.moveToFirst() }
            }
            val id = existing ?: preferred ?: generateMangaID(db)
            val updated = maxOf(book.lastUpdated, timestamp(id))
            val manga = ContentValues().apply {
                put("MangaName", book.name)
                put("MangaFileLocation", book.location)
                put("ChapterCount", book.chapters.size)
                put("Description", book.description)
                put("Author", book.info.author.takeIf { it.isNotBlank() })
                put("Artist", book.info.artist.takeIf { it.isNotBlank() })
                put("Status", book.info.status.databaseValue)
                put("DateLastUpdated", updated)
            }
            val key = arrayOf(id.toString())
            if (existing == null) {
                manga.put("MangaID", id)
                db.insertOrThrow(MangaTable.TABLE_NAME, null, manga)
            } else if (book.location == book.chapters.first().location) {
                // Standalone metadata lives in SQLite until the first confirmed edit.
                db.update("Manga", ContentValues().apply {
                    put("DateLastUpdated", updated)
                }, "MangaID = ?", key)
            } else {
                check(db.update("Manga", manga, "MangaID = ?", key) == 1)
                // Keep unavailable IDs and their read flags for future rescans.
                db.execSQL("UPDATE MangaChapter SET ReadingOrder = 0 WHERE MangaID = ?", key)
            }

            if (book.location != book.chapters.first().location) {
                replaceAlternativeNames(db, id, book.alternativeNames)
                replaceTags(db, id, book.tags)
            }

            for ((index, chapter) in book.chapters.withIndex()) {
                val values = ContentValues().apply {
                    if (chapter.hash != null) {
                        put("CBZHash", chapter.hash)
                    } else {
                        // A failed decode must not leave a stale fingerprint for a replaced file.
                        putNull("CBZHash")
                    }
                    put("ChapterNumber", chapter.number)
                    put("ReadingOrder", index + 1)
                    put("ChapterFileLocation", chapter.location)
                }
                val changed = db.update(
                    "MangaChapter", values, "MangaID = ? AND ChapterID = ?",
                    arrayOf(id.toString(), chapter.id.toString()),
                )
                if (changed == 0) {
                    values.put("MangaID", id)
                    values.put("ChapterID", chapter.id)
                    if (existing == null && book.location != chapter.location) {
                        inheritStandaloneProgress(db, id, chapter.id, chapter.location, values)
                    }
                    db.insertOrThrow(MangaChapterTable.TABLE_NAME, null, values)
                }
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    private fun replaceTags(db: SQLiteDatabase, mangaID: Long, tags: Set<String>) {
        db.delete("MangaTag", "MangaID = ?", arrayOf(mangaID.toString()))
        for (tag in tags) {
            db.execSQL(
                "INSERT INTO MangaTag (MangaID, TagName) VALUES (?, ?)",
                arrayOf<Any>(mangaID, tag),
            )
        }
    }

    private fun replaceAlternativeNames(db: SQLiteDatabase, id: Long, names: Collection<String>) {
        db.delete("MangaAltName", "MangaID = ?", arrayOf(id.toString()))
        for (name in names) {
            db.execSQL(
                "INSERT INTO MangaAltName (MangaID, AltName) VALUES (?, ?)",
                arrayOf<Any>(id, name),
            )
        }
    }

    fun setAnonymous(id: Long, enabled: Boolean) {
        val values = ContentValues().apply { put("AnonymousMode", enabled) }
        check(databaseManager.writableDatabase.update("Manga", values,
            "MangaID = ? AND IsTrashed = 0", arrayOf(id.toString())) == 1)
    }

    fun clearHistory(id: Long, resetChapters: Boolean) {
        val db = databaseManager.writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
                putNull("LastOpenedChapter")
                putNull("LastOpenedPage")
                putNull("DateLastOpened")
            }
            check(db.update("Manga", values, "MangaID = ? AND IsTrashed = 0", arrayOf(id.toString())) == 1)
            if (resetChapters) {
                db.execSQL("UPDATE MangaChapter SET IsRead = 0 WHERE MangaID = ?", arrayOf(id))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun markChapter(id: Long, chapter: Int, read: Boolean) {
        val values = ContentValues().apply { put("IsRead", read) }
        check(databaseManager.writableDatabase.update("MangaChapter", values,
            "MangaID = ? AND ChapterID = ? AND ReadingOrder > 0 AND MangaID IN (SELECT MangaID FROM Manga WHERE IsTrashed=0)",
            arrayOf(id.toString(), chapter.toString())) == 1)
    }

    fun anonymous(id: Long): Boolean =
        databaseManager.readableDatabase.rawQuery(
            "SELECT AnonymousMode FROM Manga WHERE MangaID = ?", arrayOf(id.toString()),
        ).use { it.moveToFirst() && it.getInt(0) != 0 }

    fun registeredFolders(): Set<String> = buildSet {
        databaseManager.readableDatabase.rawQuery(
            """SELECT DISTINCT m.MangaFileLocation FROM Manga m JOIN MangaChapter c
                ON m.MangaID = c.MangaID WHERE m.MangaFileLocation <> c.ChapterFileLocation""", null,
        ).use { rows ->
            while (rows.moveToNext()) { add(rows.getString(0)) }
        }
    }

    fun chapterHashes(location: String): Map<Int, String> = buildMap {
        databaseManager.readableDatabase.rawQuery(
            """SELECT c.ChapterID, c.CBZHash FROM MangaChapter c JOIN Manga m
                ON m.MangaID = c.MangaID WHERE m.MangaFileLocation = ? AND c.CBZHash IS NOT NULL""",
            arrayOf(location),
        ).use { rows ->
            while (rows.moveToNext()) { put(rows.getInt(0), rows.getString(1)) }
        }
    }

    fun timestamp(id: Long): Long = databaseManager.readableDatabase.rawQuery(
        "SELECT DateLastUpdated FROM Manga WHERE MangaID = ?", arrayOf(id.toString()),
    ).use { if (it.moveToFirst()) { it.getLong(0) } else { 0L } }

    internal fun trashed(id: Long) = databaseManager.readableDatabase.rawQuery(
        "SELECT 1 FROM Manga WHERE MangaID=? AND IsTrashed=1", arrayOf(id.toString()),
    ).use { it.moveToFirst() }

    fun location(id: Long): String? = databaseManager.readableDatabase.rawQuery(
        "SELECT MangaFileLocation FROM Manga WHERE MangaID = ? AND IsTrashed=0", arrayOf(id.toString()),
    ).use { if (it.moveToFirst()) { it.getString(0) } else { null } }

    fun registeredID(location: String) = findMangaID(databaseManager.readableDatabase, location)

    fun aliases(): Map<Long, List<String>> {
        val names = mutableMapOf<Long, MutableList<String>>()
        databaseManager.readableDatabase.rawQuery(
            "SELECT MangaID, AltName FROM MangaAltName ORDER BY AltName", null,
        ).use { rows ->
            while (rows.moveToNext()) {
                names.getOrPut(rows.getLong(0)) { mutableListOf() }.add(rows.getString(1))
            }
        }
        return names
    }

    // ========== QUERIES ==========

    fun getOfficialNames(): Map<Long, String> {
        val names = mutableMapOf<Long, String>()
        databaseManager.readableDatabase.rawQuery("SELECT MangaID, MangaName FROM Manga", null).use { rows ->
            while (rows.moveToNext()) {
                names[rows.getLong(0)] = rows.getString(1)
            }
        }
        return names
    }

    fun getAlternativeNames(mangaID: Long): List<String> {
        val names = mutableListOf<String>()
        databaseManager.readableDatabase.rawQuery(
            "SELECT AltName FROM MangaAltName WHERE MangaID = ? ORDER BY AltName",
            arrayOf(mangaID.toString()),
        ).use { rows ->
            while (rows.moveToNext()) {
                names.add(rows.getString(0))
            }
        }
        return names
    }

    fun getTagsByManga(): Map<Long, Set<String>> {
        val tags = mutableMapOf<Long, MutableSet<String>>()
        val db = databaseManager.readableDatabase
        db.rawQuery("SELECT MangaID, TagName FROM MangaTag", null).use { rows ->
            while (rows.moveToNext()) {
                tags.getOrPut(rows.getLong(0)) { mutableSetOf() }.add(rows.getString(1))
            }
        }
        return tags
    }

    fun getReadingPlan(mangaID: Long): ReadingPlan {
        val query = """
            SELECT c.ChapterID, c.ChapterFileLocation, c.IsRead,
                   m.LastOpenedChapter, m.LastOpenedPage, c.ChapterNumber
            FROM MangaChapter c JOIN Manga m ON m.MangaID = c.MangaID
            WHERE c.MangaID = ? AND c.ReadingOrder > 0
            ORDER BY c.ReadingOrder
        """
        val chapters = mutableListOf<ChapterData>()
        databaseManager.readableDatabase.rawQuery(query, arrayOf(mangaID.toString())).use { cursor ->
            if (!cursor.moveToFirst()) {
                return ReadingPlan(emptyList(), null, null)
            }
            val lastChapter = if (cursor.isNull(3)) { null } else { cursor.getInt(3) }
            val lastPage = if (cursor.isNull(4)) { null } else { cursor.getInt(4) }
            do {
                chapters.add(
                    ChapterData(
                        chapterID = cursor.getInt(0),
                        fileLocation = cursor.getString(1),
                        isRead = cursor.getInt(2) != 0,
                        chapterNumber = cursor.getString(5),
                    ),
                )
            } while (cursor.moveToNext())
            return ReadingPlan(chapters, lastChapter, lastPage)
        }
    }

    data class ShelfDates(
        val opened: Long?,
        val updated: Long?,
        val anonymous: Boolean,
    )

    fun shelfDates(): Map<Long, ShelfDates> = buildMap {
        val sql = "SELECT MangaID, DateLastOpened, DateLastUpdated, AnonymousMode FROM Manga WHERE IsTrashed=0"
        databaseManager.readableDatabase.rawQuery(sql, null).use { rows ->
            while (rows.moveToNext()) {
                put(
                    rows.getLong(0),
                    ShelfDates(
                        opened = rows.getLong(1).takeIf { !rows.isNull(1) && it > 0L },
                        updated = rows.getLong(2).takeIf { !rows.isNull(2) && it > 0L },
                        anonymous = rows.getInt(3) != 0,
                    ),
                )
            }
        }
    }
    fun getReadingHistory(limit: Int, catalogueIDs: Set<Long>): List<Long> {
        require(limit >= 0)

        val db = databaseManager.readableDatabase

        val mangaIDs = mutableListOf<Long>()

        val query = """
        SELECT MangaID
        FROM Manga
        WHERE DateLastOpened IS NOT NULL AND AnonymousMode = 0 AND IsTrashed=0
        ORDER BY DateLastOpened DESC, MangaID DESC
    """

        db
            .rawQuery(
                query,
                null,
            ).use { cursor ->

                while (mangaIDs.size < limit && cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    if (id in catalogueIDs) {
                        mangaIDs.add(id)
                    }
                }
            }

        return mangaIDs
    }

    private fun findMangaID(
        db: SQLiteDatabase,
        fileLocation: String,
    ): Long? {
        val query = """
            SELECT MangaID
            FROM Manga
            WHERE MangaFileLocation = ?
            LIMIT 1
        """

        db
            .rawQuery(
                query,
                arrayOf(fileLocation),
            ).use { cursor ->

                if (cursor.moveToFirst()) {
                    return cursor.getLong(0)
                } else {
                    return null
                }
            }
    }

    // ========== HELPERS ==========

    private fun inheritStandaloneProgress(
        db: SQLiteDatabase,
        id: Long,
        chapterID: Int,
        location: String,
        values: ContentValues,
    ) {
        // Version 1 registered each chapter URI as a standalone manga.
        db.rawQuery(
            """
            SELECT c.IsRead, m.DateLastOpened, m.LastOpenedPage, m.AnonymousMode
            FROM Manga m JOIN MangaChapter c ON c.MangaID = m.MangaID
            WHERE m.MangaFileLocation = ? AND c.ChapterID = 1
            """,
            arrayOf(location),
        ).use { old ->
            if (old.moveToFirst()) {
                values.put("IsRead", old.getInt(0))
                if (old.getInt(3) != 0) {
                    db.execSQL("UPDATE Manga SET AnonymousMode = 1 WHERE MangaID = ?", arrayOf(id))
                } else if (!old.isNull(1)) {
                    val date = old.getLong(1)
                    db.execSQL(
                        """
                        UPDATE Manga SET LastOpenedChapter = ?, LastOpenedPage = ?, DateLastOpened = ?
                        WHERE MangaID = ? AND (DateLastOpened IS NULL OR DateLastOpened < ?)
                        """,
                        arrayOf<Any>(chapterID, old.getInt(2).coerceAtLeast(1), date, id, date),
                    )
                }
            }
        }
    }

    private fun generateMangaID(db: SQLiteDatabase): Long {
        while (true) {
            val candidate =
                Random.nextLong(
                    1L,
                    Long.MAX_VALUE,
                )

            val query = """
                SELECT 1
                FROM (SELECT MangaID FROM Manga UNION ALL SELECT MangaID FROM RetiredManga)
                WHERE MangaID = ?
                LIMIT 1
            """

            db
                .rawQuery(
                    query,
                    arrayOf(candidate.toString()),
                ).use { cursor ->

                    if (!cursor.moveToFirst()) {
                        return candidate
                    }
                }
        }
    }
}
