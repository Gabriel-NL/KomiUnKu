package com.gabriel.komiunku.BackEnd.Database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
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
        anonymousMode: Boolean,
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

        db.update(
            MangaTable.TABLE_NAME,
            values,
            "MangaID = ? AND AnonymousMode = 0",
            arrayOf(mangaID.toString()),
        )
    }

    fun getOrRegisterManga(
        mangaName: String,
        fileLocation: String,
    ): Long {
        val db = databaseManager.writableDatabase

        db.beginTransaction()

        try {
            val existingID = findMangaID(db, fileLocation)

            if (existingID != null) {
                db.setTransactionSuccessful()
                return existingID
            }

            val mangaID = generateMangaID(db)

            val mangaValues =
                ContentValues().apply {
                    put("MangaID", mangaID)
                    put("MangaName", mangaName)
                    put("MangaFileLocation", fileLocation)
                }

            db.insertOrThrow(
                MangaTable.TABLE_NAME,
                null,
                mangaValues,
            )

            val chapterValues =
                ContentValues().apply {
                    put("MangaID", mangaID)
                    put("ChapterID", 1)
                    put("ChapterFileLocation", fileLocation)
                }

            db.insertOrThrow(
                MangaChapterTable.TABLE_NAME,
                null,
                chapterValues,
            )

            db.setTransactionSuccessful()

            return mangaID
        } finally {
            db.endTransaction()
        }
    }

    // ========== QUERIES ==========

    fun getReadingHistory(limit: Int = 9): List<Long> {
        require(limit >= 0)

        val db = databaseManager.readableDatabase

        val mangaIDs = mutableListOf<Long>()

        val query = """
        SELECT MangaID
        FROM Manga
        WHERE DateLastOpened IS NOT NULL
        ORDER BY DateLastOpened DESC, MangaID DESC
        LIMIT ?
    """

        db
            .rawQuery(
                query,
                arrayOf(limit.toString()),
            ).use { cursor ->

                while (cursor.moveToNext()) {
                    mangaIDs.add(cursor.getLong(0))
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
