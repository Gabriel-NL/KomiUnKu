# App Functionalities

## Application navigation

1. Uses a single Android Activity.
2. Uses Jetpack Compose for UI rendering.
3. Contains four primary screens.
    1. Library.
    2. Updates.
    3. Discovery.
    4. Settings.
4. Primary screens are accessible through the bottom navigation bar.
5. Subscreens hide the bottom navigation bar.
6. Subscreens include
    1. View All.
    2. Manga Details.
    3. Reader.
    4. Update Comparison.
7. Supports returning to the originating screen.
8. Preserves supported screen states during navigation.
9. Uses a unified interface for local and future online manga functionality.
10. Does not require manually switching between online and offline application modes.


## Library Screen
> Displays the user's manga collection. Currently supports local
> CBZ archives, with online subscriptions planned for the future.
1. "Continue reading" row on top
    1. left is the most recent one to have its chapters readed, while the right is the oldest.
    2. A config can control how many entries "continue reading" can have. Base 9
    3. After the entries, there will be a card named "View All"
    4. Clicking on the label of the row will directly go to the display of all mangas, but so will the "View All" card
    5. Manga entries appear after at least one page has been displayed.
    6. The same manga cannot appear multiple times.
    7. The View All card does not count towards the configured limit.
    8. Manga with anonymous mode enabled are excluded.

2. "All Mangas" grid
    1. Located below the Continue Reading row.
    2. Displays manga cards using an adaptive grid.
    3. Configurable display limit. Default 30.
    4. Contains a "See All" button at the bottom.
    5. Clicking "See All" opens the View All subscreen.

3. Pull to refresh
    1. Activated by dragging down while at the top of the screen.
    2. Displays a circular loading indicator over the existing layout.
    3. Rescans the selected library directory.
    4. Refreshes metadata, chapters, covers and reading history.
    5. Prevents simultaneous refresh operations.
    6. Preserves previously loaded content during refresh.

4. Library loading
    1. Uses a shared LibraryViewModel.
    2. Maintains an in-memory catalogue of available mangas.
    3. Separates catalogue metadata from decoded cover images.
    4. Reuses previously loaded library information when possible.
    5. Reloads the library when the selected main folder changes.
    6. Displays an initialization loading indicator.
    7. Displays an informative message when no main folder is selected.
    8. Displays an empty state when no mangas are available.
    9. Allows retrying failed scans through pull-to-refresh.
    

### View All Subscreen
1. Row on top with organization options. The 2 options will be in a div at left, button size incresing from right to left. That div shall contain 2 buttons
    1. Left side of div contains button "Sort"
        1. Clicking displays an overlay below it, containing options "Name" (alphabetical order), "Chapters" (Most chapters first), "Updates" (Last updated first), "Recent" (Last opened to read its chapters first) 
        2. Flex layout
        3. At the bottom of that overlay, below (and outside) the flex layout, button "Apply" to apply the sorting

    2. Right side of div contains button "Filter"
        1. Clicking displays an overlay below it, containing the tags we have on the database.
        2. Each tag will be a button with label. Label lenght will determine the button lenght. 
        3. Click tags for them to enter "Whitelist", then again for "Blacklist", again for "default" (no behaviour on search)
            1. Each tag can only show once in the list of tags, being unique is important. And each tag can be in only one of the 3 enum states.
        4. Flex layout
        5. At the bottom of that overlay, below (and outside) the flex layout, button "Apply" to apply the filtering
        6. Included tags must all be present on a matching manga.
        7. Excluded tags must all be absent from a matching manga.
        8. Neutral tags do not affect results.
        9. Contains a "Clear all" button.
        10. Displays the number of active filters.
        11. Removes obsolete filters when tags disappear from the library.

2. Section on bottom, that displays the index of pages for the reader to acess the mangas
    1. Not all mangas will be displayed at once for the user. There will be pages where the user can either go to the end of the page or swipe right to left. (the opposite does the reverse)
    2. View All screen will be "in a different context". When acessed, the navbar is not visible, the only way to go back to usual context is by pressing an arrow at the top bar at left side.
    3. This feature will load some mangas to RAM, while the others can rest on memory without needing to be loaded.
    4. Displays up to 30 mangas per page.
    5. Supports horizontal page swiping.
    6. Supports direct page navigation.
    7. Supports returning through the Android back action.

3. Search
    1. Searches official manga names.
    2. Searches alternative manga names.
    3. Supports case-insensitive matching.
    4. Supports Unicode normalization.
    5. Supports partial name matching.
    6. Search operates alongside sorting and tag filters.
    7. Changing the search query returns to the first page.
    8. Contains a clear search button.

4. Pull to refresh
    1. Rescans the selected library.
    2. Preserves the current search query.
    3. Preserves sorting preferences.
    4. Preserves applicable tag filters.
    5. Supports refreshing empty results.

5. Result processing
    1. Retrieves the complete manga catalogue.
    2. Applies name and alternative name matching.
    3. Applies active tag filters.
    4. Applies the selected sorting mode.
    5. Divides matching entries into pages.
    6. Loads thumbnails for the requested pages.
    7. Displays an empty state when no entries match.
    8. Opening a manga preserves the View All navigation state when returning. 
 
 ### Manga Details Subscreen

1. Manga information
    1. Cover
    2. Official name
    3. Alternative names
    4. Author
    5. Artist
    6. Publication status
    7. Chapter count
    8. Description
    9. Tags
    10. Reading progress

2. Three-dot menu
    1. Edit tags
    2. Edit info
    3. Manage names
        1. Add alternative names.
        2. Remove alternative names.
        3. Select the official name.
    4. Clear reading history
        1. Optionally mark every chapter as unread.
    5. Anonymous mode
        1. Configured individually for each manga.
        2. Disabled by default.
        3. Prevents updating DateLastOpened.
        4. Prevents updating LastOpenedChapter.
        5. Prevents updating LastOpenedPage.
        6. Prevents automatic chapter completion.
        7. Preserves previously stored reading progress.
        8. Excludes the manga from Continue Reading.
        9. Disabling anonymous mode restores its eligibility for reading history.

3. Reading controls
    1. First
        Opens the first available chapter.
    2. Last unread
        Opens the earliest unread chapter.
    3. Continue reading
        Resumes the last opened chapter and page.

4. Chapter list
    1. Supports ascending and descending chapter ordering.
    2. Supports decimal chapter numbers.
    3. Supports manual read/unread marking.
    4. Supports pagination.
    5. Configurable chapter limit per page. Default 10.
    6. Sorting is controlled by a single toggle button.
    7. The sorting button displays the currently selected ordering mode.
    8. Changing the sorting mode resets chapter pagination.
    9. Manual chapter completion does not overwrite the last opened page.
    10. Reading progress considers all available chapters regardless of the current page.
    11. Displays the number of completed chapters relative to the total chapter count.

5. Suggestions
    1. Displays mangas with similar tags.
    2. Calculates similarity using shared tags divided
       by the total number of distinct tags.
    3. Excludes the currently selected manga.
    4. Displays up to 10 suggestions.
    5. Excludes mangas without shared tags.
    6. Orders suggestions by descending similarity.
    7. Resolves equal similarity scores alphabetically.
    8. Uses MangaID as the final ordering criterion.
    9. Hides the Suggestions row when no suitable mangas exist.
    10. Clicking a suggestion opens its Manga Details subscreen.
    11. Returning from a suggestion restores the previously selected manga.
    12. Supports navigating through multiple consecutive suggestions.

6. Pull to refresh
    1. Reimports only the selected manga.
    2. Preserves reading progress and chapter completion.
    7. Metadata editing
    1. Confirmed modifications are written to ComicInfo.xml.
    2. The modified manga is reimported after saving.
    3. Changes propagate to the library and other visible screens.
    4. Cancelling an edit discards the draft.
    5. Existing reading history is preserved.
    6. Supports recovery from interrupted metadata writes.
    7. Metadata modifications are registered in version history.
    8. Successful modifications update DateLastUpdated.

### Reader Subscreen

1. Reading modes
    1. Left to right
    2. Right to left
    3. Vertical
    4. Continuous scrolling

2. Image interaction
    1. Page navigation through gestures and taps.
    2. Zoom and pan.
    3. Configurable image scaling.

3. Reading history
    1. Registers progress after displaying a page.
    2. Stores the last opened chapter and page.
    3. Automatically marks completed chapters as read.
    4. Respects anonymous mode.

4. Custom cover
    1. Allows selecting the currently displayed page as cover.
    2. Requires confirmation.
    3. Generates a downscaled WebP thumbnail.
    4. Refreshes the manga's displayed cover.

5. Reader preferences
    1. Configured individually for each manga.
    2. Persisted between reading sessions.
    3. Default reading mode is Left to right.
    4. Supports edge tapping for page navigation.
    5. Supports keeping the screen awake.
    6. Image scaling options
        1. Fit screen.
        2. Fit width.
        3. Fit height.
        4. Decoded size.
        5. Smart fit.

6. Memory management
    1. Uses a temporary cached copy of the selected chapter.
    2. Decodes pages as required by the reader.
    3. Limits decoded image dimensions.
    4. Releases temporary chapter files when the reading session ends.
    5. Separates thumbnail resolution from reader resolution.

## Manga card rendering

1. Uses reusable manga card components.
2. Displays the manga cover with rounded corners.
3. Displays the official manga name.
4. Uses a gray placeholder when a cover cannot be decoded.
5. Allows opening mangas even when their thumbnails are unavailable.
6. Uses downsampled cover images.
7. Maintains an in-memory cover cache.
    1. Maximum cache size of 24 MiB.
    2. Uses least recently used eviction.
    3. Cache identification considers MangaID, cover revision, file location and thumbnail dimensions.
8. Invalidates cached covers following relevant modifications.
9. Loads cover images outside the main UI thread.

## Updates
1. Updates feed
    1. Displays changes related to the user's manga collection.
    2. Entries are ordered from newest to oldest.
    3. Equal timestamps are resolved alphabetically.
    4. Each entry contains
        1. Manga cover.
        2. Official manga name.
        3. Summary of changes.
        4. Date and time.
        5. Origin icon.
    5. Groups entries by MangaID and update origin.
    6. A manga can have one local and one online entry simultaneously.

2. Local updates
    1. Generated from the versioning history.
    2. Represent metadata and cover modifications.
    3. Include restoration events.
    4. Do not generate Android notifications.
    5. Clicking an entry opens the comparison subscreen.
    6. Uses the latest modification timestamp belonging to the individual manga.
    7. Multiple mangas modified within the same daily version retain independent update timestamps.
    8. Displays the distinct properties modified across visible revisions.
    9. Compiled copies of existing versions do not generate duplicate entries.
    10. Previously dismissed changes remain accessible through version history.

3. Online updates
    1. Intended for mangas connected to external sources.
    2. Groups multiple unread chapters into a single entry.
    3. Displays the number of unread chapters.
    4. Clicking an entry opens Manga Details.
    5. Live source integration is pending.

4. Filter buttons
    1. Phone icon controls local updates.
    2. Globe icon controls online updates.
    3. Disabled filters display a crossed icon.
    4. Both filters operate independently.
    5. Both filters are enabled by default.
    6. Both filters can be disabled simultaneously.

5. Temporary message overlay
    1. Appears whenever a filter is toggled.
    2. Indicates the resulting filter state.
    3. Remains visible for 3 seconds before fading.
    4. A new message replaces the previous message.
    5. Resets opacity and duration on each activation.
    6. Does not displace existing UI components.

6. Swipe deletion
    1. Swiping an entry from right to left reveals a red square.
    2. The red square contains a black trash icon.
    3. Swiping in the opposite direction closes the action.
    4. Multiple entries can remain expanded simultaneously.
    5. Vertical scrolling preserves expanded entries.
    6. Clicking outside the deletion actions closes expanded entries.
    7. Clicking a trash icon dismisses that entry without confirmation.
    8. Dismissing one entry preserves the other expanded entries.
    9. Dismissed updates remain hidden between sessions.
    10. New changes allow the manga to appear again.
    11. Dismissal preserves version history, manga files and reading progress.
    12. Local dismissal identification includes
        1. Library identifier.
        2. MangaID.
        3. VersionID.
        4. Modified property.
        5. Modification timestamp.
    13. Additional modifications within an existing daily version can generate new visible updates.
    14. Dismissing a local entry does not dismiss its corresponding online entry.
    15. Failed dismissal operations attempt to restore the previously visible entry.

### Update Comparison Subscreen

1. Displays the selected manga's recorded changes.
2. Versions are ordered from newest to oldest.
3. Each version is independently expandable.
4. Displays the date and time of each recorded change.
5. Identifies restoration events.
6. Supports before/after comparisons.
    1. Official name.
    2. Alternative names.
    3. Author.
    4. Artist.
    5. Publication status.
    6. Description.
    7. Tags.
    8. Cover.
7. Collection changes are categorized as
    1. Added.
    2. Removed.
    3. Unchanged.
8. Cover comparisons display historical images side by side.
9. Restoration is performed through Settings.
10. Identifies the latest recorded revision.
11. Displays historical values independently of the current manga metadata.
12. Distinguishes absent properties from explicitly empty collections.
13. Displays a fallback message when a historical cover is unavailable.
14. Includes changes recorded before previous update dismissals.
15. Supports returning through the Android back action.
16. Hides the bottom navigation bar while displaying comparisons.

## Discovery
> Currently a placeholder. Online source integration has not yet been implemented.
## Settings
1. Main Folder
    1. Expandable section.
    2. Allows selecting the application's main directory.
    3. Persists the selected directory between sessions.
    4. Contains a "Scan CBZ Files" button.
        1. Creates CBZFiles if it does not exist.
        2. Recursively searches for CBZ archives.
        3. Displays the paths of discovered archives.
    5. Scan results are displayed in a scrollable area.
    6. Clicking the results exports them to the Debug directory.
        1. Creates Debug if necessary.
        2. Generates a timestamped text file.
        3. Clears and disables the results area after successful export.
        4. Another scan enables the results area again.
    

2. Constants
    1. Expandable section.
    2. Continue Reading display limit.
        1. Default 9.
    3. All Mangas display limit.
        1. Default 30.
    4. Chapters per page.
        1. Default 10.
    5. Stores user-defined values between sessions.
    6. Contains a "Restore defaults" button.

3. Versioning
    1. Expandable section.
    2. Displays the first registration timestamp.
    3. Displays the latest monthly compilation.
    4. Displays the latest yearly compilation.
    5. Contains a "Restore version" button.
    6. Contains a "Clear Older entries" button.

### Restore version

1. Opens a scrollable selection overlay.
2. Supports three levels of restoration.
    1. Daily.
    2. Monthly.
    3. Yearly.
3. Allows restoration to the state before the first recorded edit.
4. Displays a preview of affected mangas and changes.
5. Requires confirmation.
6. Creates a backup before applying changes.
7. Generates a new restoration record.
8. Preserves previously recorded versions.
9. Preserves reading progress and chapter files.
10. Refreshes the library after restoration.

### Clear Older entries

1. Opens a scrollable overlay containing eligible cleanup operations.
2. Monthly compilations allow deletion of their covered daily reports.
3. Yearly compilations allow deletion of their covered monthly and daily reports.
4. Only displays operations with eligible files.
5. Requires a second confirmation before deletion.
6. Displays the number and combined size of selected files.
7. Verifies compilation coverage and file integrity before deletion.
8. Preserves restoration backups and referenced cover assets.
9. Never automatically deletes historical reports.

# Filesystem

## Main folder structure

```text
MainFolder/
├── CBZFiles/
│   ├── MangaName [MangaID]/
│   │   ├── ComicInfo.xml
│   │   ├── cover.webp
│   │   ├── Chapter 1.cbz
│   │   └── Chapter 2.cbz
│   └── Standalone Manga.cbz
├── Constants/
│   └── Versioning.xml
├── Covers/
├── Debug/
└── Versioning/
    ├── Daily/
    ├── Monthly/
    ├── Yearly/
    ├── Restorations/
    └── Covers/
```


### Directory responsibilities

1. CBZFiles/
    1. Contains the user's active manga collection.
    2. Supports standardized manga folders and standalone archives.

2. Constants/
    1. Contains Versioning.xml.
    2. Stores library identification and versioning information.

3. Covers/
    1. Stores existing standalone manga thumbnails.
    2. Uses MangaID to associate thumbnails with mangas.

4. Debug/
    1. Stores exported diagnostic information.

5. Versioning/
    1. Daily/ contains daily changesets.
    2. Monthly/ contains monthly compilations.
    3. Yearly/ contains yearly compilations.
    4. Restorations/ contains restoration backups and restoration records.
    5. Covers/ contains historical cover assets.

## Manga storage

1. Supports standalone CBZ files.
2. Supports standardized manga folders containing multiple chapters.
3. Recursively searches the CBZFiles directory.
4. Uses ComicInfo.xml to determine chapter relationships.
5. Uses cover.webp as the preferred manga thumbnail.
6. Falls back to the first readable image when necessary.
7. Supports JPG, JPEG, PNG and WebP images.
8. Supports nested directories.
9. CBZ filename extension matching is case-insensitive.
10. Archives referenced by ComicInfo.xml are grouped under their corresponding manga.
11. Unreferenced CBZ archives are treated as standalone mangas.
12. A standardized folder may contain additional standalone archives.
13. Previously registered manga folders with missing metadata generate a warning.
14. Invalid manga metadata does not necessarily prevent other folders from being scanned.
15. Preserves previously loaded entries from individual folders that failed to refresh.
16. Uses Android Storage Access Framework for accessing user-selected directories.
17. Uses document URIs to identify file locations.

## Automatic standardization

1. Standalone manga can be read without conversion.
2. The first confirmed metadata or cover modification triggers conversion.
3. Creates a folder using the manga's name and unique ID.
4. Creates ComicInfo.xml.
5. Copies the original CBZ into the new folder.
6. Preserves existing metadata and reading progress.
7. Verifies the copied archive before completing conversion.
8. Attempts to preserve the original archive as a backup.
9. Supports recovery from interrupted conversions.

## ComicInfo.xml

1. OfficialName
2. AlternativeNames
3. Writer
4. Penciller
5. Summary
6. KomiUnKuStatus
7. KomiUnKuTags
8. Chapters
    1. ID
    2. Number
    3. File
9. Preserves unrelated XML properties during metadata edits.
10. Chapter element order determines reading order.
11. Manga title fallback priority
    1. OfficialName
    2. Series
    3. Title
    4. Folder name

## Versioning system

### General behavior

1. Maintains a version history for the selected library.
2. Each library has its own unique identifier.
3. Version IDs are sequential.
4. Version records contain timestamps.
5. Timestamps are intentionally present in both filenames and XML contents.
6. Calendar boundaries use the registered time zone.
7. Historical data is stored independently from the active ComicInfo.xml files.
8. Historical reports are never automatically deleted.

### Versioned properties

1. Official manga name.
2. Alternative names.
3. Author.
4. Artist.
5. Description.
6. Publication status.
7. Tags.
8. Custom cover.

### Properties excluded from versioning

1. Reading progress.
2. Chapter completion.
3. Anonymous mode.
4. Reader preferences.
5. Application settings.
6. CBZ archive contents.
7. Downloaded chapter files.

### Daily versions

1. Stored inside Versioning/Daily/.
2. Filename format
    1. YYYY-MM-DD HH-mm-ss.xml
3. The filename represents the creation timestamp.
4. The XML contains the creation and latest modification timestamps.
5. A daily version can contain modifications from multiple mangas.
6. Each modification contains
    1. MangaID.
    2. Modified property.
    3. Previous value.
    4. New value.
    5. Modification timestamp.
7. Multiple modifications to the same property are squashed.
    1. The original Before value is preserved.
    2. The latest After value replaces the previous After value.
    3. Returning to the original value removes the resulting property change.
8. Restoration operations close the active daily version.
9. Subsequent modifications create a new daily version, even on the same day.

### Monthly compilations

1. Stored inside Versioning/Monthly/.
2. Filename example
    1. December2026 AllChanges compilation.xml
3. Become eligible on the first day of the following month.
4. Support partially registered months.
5. Contain the original daily version records.
6. Contain the squashed result of the entire month.
7. Preserve individual daily restoration targets.
8. Do not automatically delete the original daily files.

### Yearly compilations

1. Stored inside Versioning/Yearly/.
2. Filename example
    1. 2026 AllChanges compilation.xml
3. Become eligible on January 1 of the following year.
4. Support partially registered years.
5. Contain monthly summaries.
6. Contain individual historical version records.
7. Contain the squashed result of the entire year.
8. Preserve individual daily and monthly restoration targets.
9. Do not automatically delete the original monthly or daily files.

### Automatic compilation

1. Checks for missing compilations when the application starts.
2. Performs periodic background checks using Android JobScheduler.
    1. Configured interval of 6 hours.
    2. Actual execution depends on Android scheduling.
3. Checks for overdue compilations before versioning operations.
4. Generates missing completed calendar periods.
5. Generates monthly compilations before yearly compilations.
6. Recognizes periods already covered by yearly compilations.
7. Does not require a minimum number of registered days.

### Restoration behavior

1. Validates the selected restoration target.
2. Verifies the availability of referenced cover assets.
3. Compares the current metadata against the expected historical state.
4. Prevents restoration when conflicting metadata is detected.
5. Creates a backup before applying modifications.
    1. Includes the current day's historical records.
    2. Includes the current metadata of all affected mangas.
    3. Filename format
        1. YYYY-MM-DD restore backup HH-mm-ss.xml
6. Reverses historical changes in reverse chronological order.
7. Squashes the resulting modifications before applying them.
8. Applies the resulting metadata to the affected mangas.
9. Reimports affected mangas into the database.
10. Creates a new restoration record.
    1. Filename format
        1. YYYY-MM-DD HH-mm-ss Restored changes.xml
11. Preserves previously existing historical records.
12. Allows a previous restoration to be reversed.
13. Supports recovery from interrupted restoration operations.

### Historical integrity

1. Historical records contain checksums.
2. Duplicate copies of the same version are consolidated when reading history.
3. Missing or conflicting version IDs prevent unsafe restoration.
4. Compilations must contain matching historical records before cleanup.
5. Cleanup verifies selected files again after user confirmation.
6. Modified files invalidate the previous cleanup selection.
7. Interrupted deletion does not automatically resume.
8. Previously compiled records remain accessible after authorized cleanup.

### Versioned covers

1. Stored inside Versioning/Covers/.
2. Identified using MangaID and an SHA-256 hash of the image.
3. Identical cover contents can reuse existing historical assets for the same manga.
4. Historical records reference the corresponding cover files.
5. Cover assets are verified before restoration.
6. Cover assets are preserved during historical report cleanup.


# Databases

1. Uses SQLite.
2. Current database version: 5.
3. Database filename: KomiUnKu.db.
4. Stored in the application's private storage.
5. Foreign key constraints are enabled.
6. Supports database migrations between versions.
7. Manga metadata is imported from ComicInfo.xml.
8. Reading progress is maintained independently of XML metadata.
9. Reimporting an existing manga preserves its identity and reading progress.
10. Reading history is indexed by last opened date and MangaID.
11. Manga IDs can be inherited from standardized folder names when available.
12. Missing chapters retain their database records for possible recovery.

## Tables

1. Manga
    1. MangaID (Random)
        1. Positive 64-bit integer.
        2. Randomly generated when no existing identity is available.
        3. Checked against existing database entries before insertion.
        4. Can be inherited from a standardized manga folder.
        5. Remains unchanged when editing the official manga name.
        6. Remains unchanged during automatic standardization.
        7. Used to associate reading history, chapters, tags and alternative names.
    2. MangaName
    3. MangaFileLocation
    4. Description
    5. Status (Integer)
        1. 0 = Unknown (Default)
        2. 1 = Ongoing
        3. 2 = Completed
        4. 3 = Hiatus
        5. 4 = Cancelled
        6. 5 = One-shot
    6. DateLastUpdated
        1. Stores the latest known modification timestamp.
        2. Considers chapter archive modification dates.
        3. Considers confirmed metadata modifications made through the application.
        4. Considers custom cover modifications.
        5. Considers version restorations.
        6. Preserves newer recorded timestamps during library reimport.
        7. Reading a manga does not update this property.
    7. DateLastOpened
    8. LastOpenedChapter
    9. LastOpenedPage
    10. ChapterCount
    11. Anonymous mode (Boolean, default false)
    12. Author
    13. Artist

2. Manga alt names (WITHOUT ROWID.)
    1. MangaID
    2. AltName
    - PK (MangaID, AltName)

3. MangaTag (WITHOUT ROWID)
    1. MangaID
    2. TagName
        1. Stored in lowercase.
        2. Leading and trailing whitespace is removed.
        3. Duplicate tags are prevented.
    - PK (MangaID, TagName)

4. MangaChapter (WITHOUT ROWID)
    1. MangaID
    2. ChapterID (Stable identifier within the manga)
    3. ChapterNumber (Text, allowing decimal numbers)
    4. ReadingOrder
        1. Determines the actual reading sequence.
        2. Independent of ChapterID.
        3. Zero represents an unavailable chapter.
    5. ChapterFileLocation
    6. IsRead (Boolean, default false)
    7. CBZHash
        1. Calculated using SHA-256.
        2. Includes image contents and page boundaries.
        3. Excludes metadata and unrelated archive entries.
        4. Respects page reading order.        
        5. Uses the uncompressed image bytes.
        6. Includes the byte length of each image before its contents.
        7. Allows identifying renamed chapter archives within the same manga folder.
        8. Automatic reassociation requires an unambiguous hash match.
        9. Identical archives are not automatically merged into a single manga.
        10. Hash calculation failures do not automatically remove the manga from the library.
    - PK (MangaID, ChapterID)
    

## SharedPreferences

1. Application settings
    1. Selected main folder URI.
    2. User-defined display limits.

2. Update dismissals
    1. Stores dismissed update identifiers.
    2. Separates local and online dismissals.
    3. Separates dismissals between libraries.
    4. Allows subsequent changes to generate new entries.
    5. Does not modify the original version history.

3. Chapter hash cache
    1. Stores previously calculated chapter hashes.
    2. Associates hashes with file location, modification date and size.
    3. Avoids recalculating unchanged archives during ordinary scans.

4. Recovery information
    1. Pending XML modifications.
    2. Interrupted standalone manga conversions.
    3. Pending versioning operations.
    4. Interrupted restoration operations.

5. Versioning information
    1. First application registration timestamp.
    2. Pending version file writes.
    3. Records of manually removed historical reports.
