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
        private const val DATABASE_VERSION = 1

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
    }

    // ========== MIGRATIONS ==========

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) {
        error(
            "Missing database migration from $oldVersion to $newVersion.",
        )
    }
}
