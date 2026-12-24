package com.gabriel.komiunku.BackEnd.Database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

// ========== MANAGERS ==========

class DatabaseManager(
    context: Context,
) : SQLiteOpenHelper(
        context.applicationContext,
        DATABASE_NAME,
        null,
        DATABASE_VERSION,
    ) {
    // ========== CONSTANTS ==========

    companion object {
        private const val DATABASE_NAME = "KomiUnKu.db"
        private const val DATABASE_VERSION = 6
        private const val CREATE_ALT_NAMES = """
            CREATE TABLE IF NOT EXISTS MangaAltName (
                MangaID INTEGER NOT NULL REFERENCES Manga(MangaID) ON DELETE CASCADE,
                AltName TEXT NOT NULL,
                PRIMARY KEY (MangaID, AltName)
            ) WITHOUT ROWID
        """
        private const val CREATE_TAGS = """
            CREATE TABLE IF NOT EXISTS MangaTag (
                MangaID INTEGER NOT NULL REFERENCES Manga(MangaID) ON DELETE CASCADE,
                TagName TEXT NOT NULL,
                PRIMARY KEY (MangaID, TagName)
            ) WITHOUT ROWID
        """

        @Volatile
        private var instance: DatabaseManager? = null

        fun getInstance(context: Context): DatabaseManager =
            instance ?: synchronized(this) {
                instance ?: DatabaseManager(context).also {
                    instance = it
                }
            }
    }

    // ========== INITIALIZATION ==========

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)

        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(MangaTable.CREATE_TABLE)
        db.execSQL(MangaChapterTable.CREATE_TABLE)
        db.execSQL(MangaTable.CREATE_HISTORY_INDEX)
        db.execSQL("CREATE TABLE IF NOT EXISTS RetiredManga (MangaID INTEGER PRIMARY KEY)")
        db.execSQL(CREATE_TAGS)
        db.execSQL(CREATE_ALT_NAMES)
    }

    // ========== MIGRATIONS ==========

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE MangaChapter ADD COLUMN ChapterNumber TEXT NOT NULL DEFAULT '1'")
            db.execSQL("ALTER TABLE MangaChapter ADD COLUMN ReadingOrder INTEGER NOT NULL DEFAULT 1")
            db.execSQL("UPDATE MangaChapter SET ChapterNumber = CAST(ChapterID AS TEXT), ReadingOrder = ChapterID")
        }
        if (oldVersion < 3) {
            db.execSQL(CREATE_TAGS)
        }
        if (oldVersion < 4) {
            db.execSQL(CREATE_ALT_NAMES)
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE Manga ADD COLUMN Author TEXT")
            db.execSQL("ALTER TABLE Manga ADD COLUMN Artist TEXT")
        }
        if (oldVersion < 6) {
            db.execSQL("CREATE TABLE IF NOT EXISTS RetiredManga (MangaID INTEGER PRIMARY KEY)")
            db.execSQL("ALTER TABLE Manga ADD COLUMN IsTrashed INTEGER NOT NULL DEFAULT 0 CHECK (IsTrashed IN (0, 1))")
            for (field in listOf("OriginalLocation", "OriginalParentUri", "OriginalFolderName")) {
                db.execSQL("ALTER TABLE Manga ADD COLUMN $field TEXT")
            }
        }
    }
}
