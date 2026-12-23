package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.BackEnd.*
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.*

// ========== COMPONENTS ==========

@Composable
fun ReaderPages(
    archive: File,
    entries: List<String>,
    initialIndex: Int,
    options: ReaderOptions,
    onVisible: (Int) -> Unit,
    onToggle: () -> Unit,
    controls: @Composable (Int, (Int) -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val continuous = options.mode == ReadingMode.CONTINUOUS
    val pager = rememberPagerState(initialPage = initialIndex, pageCount = { entries.size })
    val list = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val current = if (continuous) {
        if (!list.canScrollForward && list.canScrollBackward && !list.isScrollInProgress) {
            entries.lastIndex
        } else {
            list.firstVisibleItemIndex
        }
    } else {
        pager.settledPage
    }

    fun seek(index: Int) {
        if (index !in entries.indices) {
            onToggle()
            return
        }
        scope.launch {
            if (continuous) {
                list.scrollToItem(index)
            } else {
                pager.animateScrollToPage(index)
            }
        }
    }

    @Composable
    fun page(index: Int) {
        ReaderImage(
            archive = archive,
            name = entries[index],
            index = index,
            active = current == index && (!continuous || !list.isScrollInProgress),
            options = options,
            onVisible = onVisible,
            onTap = { fraction ->
                val step = options.tapStep(fraction)
                if (step == 0) {
                    onToggle()
                } else {
                    seek(current + step)
                }
            },
        )
    }

    when (options.mode) {
        ReadingMode.CONTINUOUS -> {
            LazyColumn(Modifier.fillMaxSize(), state = list) {
                items(entries.size) { page(it) }
            }
        }
        ReadingMode.VERTICAL -> {
            VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page(it) }
        }
        else -> {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                reverseLayout = options.mode == ReadingMode.RIGHT_TO_LEFT,
            ) { page(it) }
        }
    }
    controls(current, ::seek)
}

@Composable
private fun ReaderImage(
    archive: File,
    name: String,
    index: Int,
    active: Boolean,
    options: ReaderOptions,
    onVisible: (Int) -> Unit,
    onTap: (Float) -> Unit,
) {
    var bitmap by remember(archive, name) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(archive, name) { mutableStateOf(false) }
    LaunchedEffect(archive, name) {
        try {
            bitmap = withContext(Dispatchers.IO) {
                ZipFile(archive).use { zip ->
                    CBZReader.decodePage(zip, requireNotNull(zip.getEntry(name))).asImageBitmap()
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            failed = true
        }
    }
    LaunchedEffect(active, bitmap) {
        if (active && bitmap != null) {
            onVisible(index)
        }
    }

    val tap by rememberUpdatedState(onTap)
    val image = bitmap
    val continuous = options.mode == ReadingMode.CONTINUOUS
    val bounds = if (!continuous) {
        Modifier.fillMaxSize()
    } else if (image == null) {
        Modifier.fillMaxWidth().height(480.dp)
    } else {
        Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height)
    }

    var zoom by remember(options.scale) { mutableFloatStateOf(1f) }
    var offset by remember(options.scale) { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        bounds.clipToBounds().pointerInput(name) {
            detectTapGestures(
                onTap = { tap(it.x / size.width) },
                onDoubleTap = {
                    zoom = if (zoom > 1f) { 1f } else { 2f }
                    offset = Offset.Zero
                },
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        if (image == null) {
            if (failed) {
                Text("Cannot decode page ${index + 1}", color = Color.White)
            } else {
                CircularProgressIndicator()
            }
            return@BoxWithConstraints
        }

        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val fitWidth = width / image.width
        val fitHeight = height / image.height
        val fit = minOf(fitWidth, fitHeight)
        val base = if (continuous) {
            fit
        } else {
            when (options.scale) {
                PageScale.FIT -> fit
                PageScale.WIDTH -> fitWidth
                PageScale.HEIGHT -> fitHeight
                PageScale.ORIGINAL -> 1f
                PageScale.SMART -> if (image.width > image.height) { fitHeight } else { fitWidth }
            }
        }
        fun limit(value: Offset, scale: Float): Offset {
            val x = ((image.width * scale - width) / 2).coerceAtLeast(0f)
            val y = ((image.height * scale - height) / 2).coerceAtLeast(0f)
            return Offset(value.x.coerceIn(-x, x), value.y.coerceIn(-y, y))
        }
        val transform = rememberTransformableState { change, movement, _ ->
            zoom = (zoom * change).coerceIn(1f, 5f)
            offset = limit(offset + movement, base * zoom)
        }
        Image(
            bitmap = image,
            contentDescription = "Page ${index + 1}",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .transformable(transform, canPan = { delta ->
                    limit(offset + delta, base * zoom) != offset
                })
                .graphicsLayer {
                    scaleX = base * zoom / fit
                    scaleY = scaleX
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
