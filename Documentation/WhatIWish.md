# App Functionalities
## Library Screen
>It will contain all mangas i am subscribed to
1. "Continue reading" row on top
    1. left is the most recent one to have its chapters readed, while the right is the oldest.
    2. A config can control how many entries "continue reading" can have. Base 9
    3. After the entries, there will be a card named "View All"
    4. Clicking on the label of the row will directly go to the display of all mangas, but so will the "View All" card

>>View All SubScreen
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

2. Section on bottom, that displays the index of pages for the reader to acess the mangas
    1. Not all mangas will be displayed at once for the user. There will be pages where the user can either go to the end of the page or swipe right to left. (the opposite does the reverse)
    2. View All screen will be "in a different context". When acessed, the navbar is not visible, the only way to go back to usual context is by pressing an arrow at the top bar at left side.
    3. This feature will load some mangas to RAM, while the others can rest on memory without needing to be loaded.
 

## Updates
(importar do Mihon)
(Updates de local e online, filtravel)

## Discovery
## Settings
1. Main folder handler
    1. Button to select location of main folder
        1. The button scans for cbzs recursively
        2. Displays the paths of all found cbzs
    

2. Anonymous mode (Boolean, default false)
    1. Prevent updating DateLastOpened
    2. Prevent updating LastOpenedChapter
    3. Prevent updating LastOpenedPage
    4. Prevent automatically changing IsRead
    5. Preserve previously stored reading progress


# Databases

(unique Id= non sequential, only random with verification for duplicates)

## Tables

1. Manga
    1. MangaID (Random)
    2. MangaName
    3. MangaFileLocation
    4. Description
    5. Status (Finished?Hiatus?Ongoing?)
    6. DateLastUpdated
    7. DateLastOpened
    8. LastOpenedChapter
    9. LastOpenedPage
    10. ChapterCount
    11. Anonymous mode (Boolean, default false)

2. Manga alt names (WITHOUT ROWID.)
    1. MangaID
    2. AltName
    - PK (MangaID, AltName)

4. Tag names
    1. TagID (Random)
    2. TagKey (Unique)
 

5. Tag-manga relationship (WITHOUT ROWID)
    1. MangaID
    2. TagID
    - PK (MangaID, TagID)

6. Manga-chapter relationship (WITHOUT ROWID)
    1. ChapterID (Sequential)
    2. ChapterFileLocation
    3. IsRead (Boolean, default false)
    4. CBZHash  (no metadata included in calculation)
    - PK (MangaID, ChapterID)

7. Author
    1. AuthorID (Random)
    2. AuthorName

8. Author-manga relationship (WITHOUT ROWID)
    1. AuthorID
    2. MangaID
    - PK (MangaID, AuthorID)
