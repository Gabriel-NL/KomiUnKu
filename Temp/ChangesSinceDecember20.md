# Review scope

Compared the December 20 commit `628d3b6` with the December 22 working tree. December 21 commits `a50e75f` and `29f3e37` changed 13 build and source files. Two uncommitted documentation edits bring the total to 15 files, 1,032 added lines and 81 removed lines.

This is a source review. The checks below are suggested tests. No build or emulator test was run for this review. Each heading starts an independent section.




# Registering an archive

[MangaRepository.kt](../app/src/main/java/com/gabriel/komiunku/BackEnd/Database/MangaRepository.kt)

getOrRegisterManga looks up a manga by its file URI. An existing URI returns the stored ID. A new URI gets a positive random Long checked against existing IDs. The repository inserts both the manga and chapter 1 in one transaction, using the same URI for both.

**Check** by loading the same folder twice. Each unchanged URI should retain its ID. A changed URI can create another record for identical content. Each CBZ currently becomes a separate manga, even when several files share a folder.

# Reading history and anonymous mode

[MangaRepository.kt](../app/src/main/java/com/gabriel/komiunku/BackEnd/Database/MangaRepository.kt)

updateReadingProgress records the opening time, chapter and page. It skips the write when the caller requests anonymous mode or the manga's AnonymousMode flag is set. It leaves IsRead unchanged.

getReadingHistory returns up to nine manga IDs by default, excludes unopened records and breaks timestamp ties by descending MangaID. The limit must be nonnegative.

**Pending** — connect the reader to the write method, populate Continue Reading from the query and expose the anonymous preference in Settings.

# Extracting a cover from a CBZ

[CBZReader.kt](../app/src/main/java/com/gabriel/komiunku/ui/Components/CBZReader.kt)

The reader opens the archive through its URI and walks ZIP entries in archive order. It skips directories and selects the first JPG, JPEG, PNG or WebP candidate, ignoring case. It reads image dimensions first, then reopens the archive to decode with a power-of-two sample size targeting 360 by 540 pixels. Actual bitmap dimensions can be larger.

**Review** a CBZ whose first stored image differs from its alphabetically first page. A corrupt first candidate can leave the archive without a cover. The code does not retry later images or cache thumbnails. The source file lives under ui/Components but declares the BackEnd package.

# Loading the offline library

[MyMangasScreen.kt](../app/src/main/java/com/gabriel/komiunku/ui/Screens/MyMangasScreen.kt)

Replaced the temporary picker with a loader keyed to the saved main folder. It prompts for Settings when unset, shows a loading indicator while working and handles errors or an empty readable collection. A successful load sends the cards into LibraryScreen through allMangas.

Folder scanning and cover decoding run on Dispatchers.IO. The loop checks for cancellation. The title comes from the filename without its final extension, with Unknown as the fallback. A missing cover skips that card. Cover exceptions are logged and processing continues. A registration exception can stop the entire load.

**Check** with an empty folder, a readable CBZ and a damaged archive. The library waits for the list to finish loading before showing cards.

# Registering files beyond the display limit

[MyMangasScreen.kt](../app/src/main/java/com/gabriel/komiunku/ui/Screens/MyMangasScreen.kt)

Commit `29f3e37` changed the initial December 21 loader. Each discovered URI now goes through getOrRegisterManga before the display-limit check. Card IDs come from SQLite instead of the file's position in the scan.

Once 30 cards have been collected, the loop continues registering remaining files and skips their cover decoding. Registered files with unreadable covers can also be absent from the grid.

**Check** with 34 distinct readable CBZs in a fresh library. Expect 34 registered manga and 30 displayed cards at the default limit.


# Library and navigation plans

[Documentation/WhatIWish.md](../Documentation/WhatIWish.md)

The uncommitted edit removes the opening mode-by-mode outline, promotes Library Screen and Updates to headings and adds filterable local and online updates to the Mihon import idea. The requested page list now names My library, Updates, Discovery and Settings.

**Review** whether the older Sources, Tags and switch entries still belong in the plan. The navigation implementation and the database planning section were unchanged in this diff.
