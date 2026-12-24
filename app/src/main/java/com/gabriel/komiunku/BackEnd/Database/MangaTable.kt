package com.gabriel.komiunku.BackEnd.Database

// ========== TABLES ==========

object MangaTable {
    const val TABLE_NAME = "Manga"

    // ========== SCHEMA ==========

    const val CREATE_TABLE = """
        CREATE TABLE IF NOT EXISTS Manga (
            MangaID INTEGER PRIMARY KEY,
            MangaName TEXT NOT NULL,
            MangaFileLocation TEXT NOT NULL UNIQUE,
            Description TEXT,
            Author TEXT,
            Artist TEXT,
            Status INTEGER DEFAULT 0,
            DateLastUpdated INTEGER,
            DateLastOpened INTEGER,
            LastOpenedChapter INTEGER,
            LastOpenedPage INTEGER,
            ChapterCount INTEGER NOT NULL DEFAULT 1,
            AnonymousMode INTEGER NOT NULL DEFAULT 0
                CHECK (AnonymousMode IN (0, 1)),
            IsTrashed INTEGER NOT NULL DEFAULT 0 CHECK (IsTrashed IN (0, 1)),
            OriginalLocation TEXT,
            OriginalParentUri TEXT,
            OriginalFolderName TEXT
        )
    """

    // ========== INDEXES ==========

    const val CREATE_HISTORY_INDEX = """
        CREATE INDEX IF NOT EXISTS MangaHistoryIndex
        ON Manga(DateLastOpened DESC, MangaID DESC)
    """
}
