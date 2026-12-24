package com.gabriel.komiunku.ui.Screens

import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.gabriel.komiunku.BackEnd.*
import com.gabriel.komiunku.BackEnd.Database.ChapterData
import com.gabriel.komiunku.BackEnd.Database.MangaRepository
import com.gabriel.komiunku.ui.Components.ReaderControls
import com.gabriel.komiunku.ui.Components.ReaderPages
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.*

// ========== SCREENS ==========

@Composable
fun ReaderScreen(
    readOnly: Boolean = false,
    mangaID: Long,
    title: String,
    chapter: ChapterData,
    chapters: List<ChapterData>,
    initialPage: Int,
    onChangeCover: suspend (Bitmap) -> Unit,
    onChapter: (ChapterData) -> Unit,
    onBackClickEvent: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val preferences = remember(mangaID) { ReaderPreferences(context, mangaID) }
    var options by remember(mangaID) { mutableStateOf(preferences.load()) }
    var page by rememberSaveable { mutableIntStateOf(initialPage) }
    var visible by rememberSaveable { mutableStateOf(false) }
    var archive by remember { mutableStateOf<File?>(null) }
    var entries by remember { mutableStateOf<List<String>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var displayed by remember { mutableIntStateOf(0) }
    var coverIndex by remember { mutableStateOf<Int?>(null) }
    val position = chapters.indexOfFirst { it.chapterID == chapter.chapterID }
    val repository = remember { MangaRepository(context) }

    BackHandler { onBackClickEvent() }
    ReaderWindow(options.keepAwake)

    // ========== ARCHIVE SESSION ==========

    // A cover conversion may move the CBZ while this session still owns its cached copy.
    LaunchedEffect(mangaID, chapter.chapterID) {
        try {
            withContext(Dispatchers.IO) {
                val cache = File.createTempFile("reader-", ".cbz", context.cacheDir)
                try {
                    val input = context.contentResolver.openInputStream(Uri.parse(chapter.fileLocation))
                        ?: error("Cannot open chapter.")
                    input.use { source ->
                        cache.outputStream().use { output -> source.copyTo(output) }
                    }
                    ensureActive()
                    val names = ZipFile(cache).use { zip -> CBZReader.pages(zip).map { it.name } }
                    check(names.isNotEmpty()) { "No supported pages found." }
                    withContext(Dispatchers.Main) {
                        entries = names
                        page = page.coerceIn(1, names.size)
                        archive = cache
                    }
                    snapshotFlow { displayed }.collect { number ->
                        if (!readOnly && number > 0) {
                            repository.updateReadingProgress(
                                mangaID = mangaID,
                                chapterID = chapter.chapterID,
                                page = number,
                                completed = number == names.size,
                            )
                        }
                    }
                } finally {
                    cache.delete()
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            errorMessage = exception.message ?: "Cannot read chapter."
        }
    }

    // ========== LAYOUT ==========

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val file = archive
        if (errorMessage != null) {
            TextButton(onClick = onBackClickEvent) { Text("← ${errorMessage.orEmpty()}", color = Color.White) }
        } else if (file == null) {
            CircularProgressIndicator()
        } else {
            coverIndex?.takeUnless { readOnly }?.let { selected ->
                CoverDialog(
                    archive = file,
                    entry = entries[selected],
                    pageNumber = selected + 1,
                    onConfirm = onChangeCover,
                    onDismiss = { coverIndex = null },
                )
            }
            key(options.mode) {
                ReaderPages(
                    archive = file,
                    entries = entries,
                    initialIndex = page - 1,
                    options = options,
                    onVisible = {
                        page = it + 1
                        displayed = page
                    },
                    onToggle = { visible = !visible },
                ) { index, seek ->
                    if (visible) {
                        ReaderControls(
                            readOnly = readOnly,
                            title = title,
                            chapter = chapter.chapterNumber,
                            index = index,
                            count = entries.size,
                            onChooseCover = { if (!readOnly) { coverIndex = index } },
                            options = options,
                            onOptions = {
                                if (!readOnly) {
                                    preferences.save(it)
                                    options = it
                                }
                            },
                            onBack = onBackClickEvent,
                            onSeek = seek,
                            previousChapter = chapters.getOrNull(position - 1)?.let { previous ->
                                { onChapter(previous) }
                            },
                            nextChapter = chapters.getOrNull(position + 1)?.let { next ->
                                { onChapter(next) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverDialog(
    archive: File,
    entry: String,
    pageNumber: Int,
    onConfirm: suspend (Bitmap) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(archive, entry) {
        try {
            preview = withContext(Dispatchers.IO) { MangaCover.preview(archive, entry) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = "Could not load page $pageNumber."
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Change manga cover?") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val image = preview
                if (image != null) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "Page $pageNumber",
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                    )
                    Text("Use page $pageNumber as the new cover for this manga?")
                } else if (failure == null) {
                    CircularProgressIndicator()
                }
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = preview != null && !saving,
                onClick = {
                    val image = preview ?: return@TextButton
                    saving = true
                    failure = null
                    scope.launch {
                        try {
                            onConfirm(image)
                            Toast.makeText(context, "Cover updated", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            android.util.Log.e("ReaderScreen", "Cover update failed", error)
                            failure = "Could not save the cover. Check folder access and free space."
                            saving = false
                        }
                    }
                },
            ) { Text(if (saving) "Saving…" else "Confirm") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
        },
    )
}

// ========== WINDOW ==========

@Composable
private fun ReaderWindow(keepAwake: Boolean) {
    val view = LocalView.current
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(view, window) {
        val controller = WindowCompat.getInsetsController(window, view)
        val previous = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.systemBarsBehavior = previous
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(view, keepAwake) {
        val previous = view.keepScreenOn
        view.keepScreenOn = previous || keepAwake
        onDispose { view.keepScreenOn = previous }
    }
}
