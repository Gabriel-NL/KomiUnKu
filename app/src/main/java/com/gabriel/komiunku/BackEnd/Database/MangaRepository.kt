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
                "MangaID = ? AND AnonymousMode = 0",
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

    fun getOrRegisterManga(book: LibraryBook): Long {
        val db = databaseManager.writableDatabase
        db.beginTransaction()
        try {
            val existing = findMangaID(db, book.location)
            val preferred = book.folderID?.takeIf { id ->
                db.rawQuery("SELECT 1 FROM Manga WHERE MangaID = ?", arrayOf(id.toString()))
                    .use { !it.moveToFirst() }
            }
            val id = existing ?: preferred ?: generateMangaID(db)
            val manga = ContentValues().apply {
                put("MangaName", book.name)
                put("MangaFileLocation", book.location)
                put("ChapterCount", book.chapters.size)
            }
            val key = arrayOf(id.toString())
            if (existing == null) {
                manga.put("MangaID", id)
                db.insertOrThrow(MangaTable.TABLE_NAME, null, manga)
            } else if (book.location == book.chapters.first().location) {
                db.setTransactionSuccessful()
                return id
            } else {
                db.update("Manga", manga, "MangaID = ?", key)
                // Keep unavailable IDs and their read flags for future rescans.
                db.execSQL("UPDATE MangaChapter SET ReadingOrder = 0 WHERE MangaID = ?", key)
            }

            if (book.location != book.chapters.first().location) {
                db.delete("MangaTag", "MangaID = ?", key)
                for (tag in book.tags) {
                    db.execSQL("INSERT INTO MangaTag (MangaID, TagName) VALUES (?, ?)", arrayOf(id, tag))
                }
            }

            for ((index, chapter) in book.chapters.withIndex()) {
                val values = ContentValues().apply {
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
                    if (book.location != chapter.location) {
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

    // ========== QUERIES ==========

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

    fun getReadingHistory(limit: Int, catalogueIDs: Set<Long>): List<Long> {
        require(limit >= 0)

        val db = databaseManager.readableDatabase

        val mangaIDs = mutableListOf<Long>()

        val query = """
        SELECT MangaID
        FROM Manga
        WHERE DateLastOpened IS NOT NULL AND AnonymousMode = 0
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
                FROM Manga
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
