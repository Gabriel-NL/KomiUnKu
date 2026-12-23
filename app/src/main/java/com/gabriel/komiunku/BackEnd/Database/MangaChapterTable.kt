package com.gabriel.komiunku.BackEnd.Database

// ========== TABLES ==========

object MangaChapterTable {
    const val TABLE_NAME = "MangaChapter"

    // ========== SCHEMA ==========

    const val CREATE_TABLE = """
        CREATE TABLE IF NOT EXISTS MangaChapter (
            MangaID INTEGER NOT NULL,
            ChapterID INTEGER NOT NULL,
            ChapterNumber TEXT NOT NULL,
            ReadingOrder INTEGER NOT NULL,
            ChapterFileLocation TEXT NOT NULL,
            IsRead INTEGER NOT NULL DEFAULT 0
                CHECK (IsRead IN (0, 1)),
            CBZHash TEXT,

            PRIMARY KEY (MangaID, ChapterID),

            FOREIGN KEY (MangaID)
                REFERENCES Manga(MangaID)
                ON DELETE CASCADE
        ) WITHOUT ROWID
    """
}
