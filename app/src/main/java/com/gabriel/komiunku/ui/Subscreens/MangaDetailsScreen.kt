package com.gabriel.komiunku.ui.Screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gabriel.komiunku.ui.Components.MangaCardData
import com.gabriel.komiunku.ui.ViewModels.LibraryViewModel

// ========== ENUMS ==========

enum class ChapterSortOrder {
    LOWEST,
    NEWEST,
}

// ========== SCREENS ==========

@Composable
fun MangaDetailsScreen(
    mangaID: Long,
    onBackClickEvent: () -> Unit,
    libraryViewModel: LibraryViewModel = viewModel(),
) {
    // ========== STATE ==========

    val context = LocalContext.current

    val libraryState by libraryViewModel.state
        .collectAsStateWithLifecycle()

    val manga =
        libraryState.mangas.firstOrNull {
            it.mangaID == mangaID
        }

    // ========== INITIALIZATION ==========

    LaunchedEffect(Unit) {
        libraryViewModel.loadLibrary(context)
    }

    BackHandler {
        onBackClickEvent()
    }

    // ========== LAYOUT ==========

    Column(
        modifier = DetailsStyle.container,
    ) {
        DetailsHeader(
            onBackClickEvent = onBackClickEvent,
        )

        if (manga != null) {
            MangaDetailsContent(manga)
        } else if (libraryState.isLoading) {
            CircularProgressIndicator()
        } else {
            Text("Manga unavailable.")
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun MangaDetailsContent(manga: MangaCardData) {
    Column(
        modifier =
            DetailsStyle.content
                .verticalScroll(rememberScrollState()),
        verticalArrangement = DetailsStyle.spacing,
    ) {
        MangaInformation(manga)

        MangaDescription()

        MangaTags()

        ReadingControls()

        HorizontalDivider()

        ChaptersSection()

        HorizontalDivider()

        SuggestionsSection()
    }
}

@Composable
private fun DetailsHeader(onBackClickEvent: () -> Unit) {
    var menuExpanded by remember {
        mutableStateOf(false)
    }

    Row(
        modifier = DetailsStyle.header,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = onBackClickEvent,
        ) {
            Text(
                text = "←",
                fontSize = 24.sp,
            )
        }

        Text(
            text = "Manga Details",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )

        Box {
            IconButton(
                onClick = {
                    menuExpanded = true
                },
            ) {
                Text(
                    text = "⋮",
                    fontSize = 28.sp,
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = {
                    menuExpanded = false
                },
            ) {
                DropdownMenuItem(
                    text = { Text("Refresh") },
                    onClick = {},
                    enabled = false,
                )

                DropdownMenuItem(
                    text = { Text("Edit tags") },
                    onClick = {},
                    enabled = false,
                )

                DropdownMenuItem(
                    text = { Text("Edit info") },
                    onClick = {},
                    enabled = false,
                )

                DropdownMenuItem(
                    text = { Text("Clear reading history") },
                    onClick = {},
                    enabled = false,
                )

                HorizontalDivider()

                DropdownMenuItem(
                    text = { Text("Anonymous mode") },
                    trailingIcon = {
                        Checkbox(
                            checked = false,
                            onCheckedChange = null,
                            enabled = false,
                        )
                    },
                    onClick = {},
                    enabled = false,
                )
            }
        }
    }
}

@Composable
private fun MangaInformation(manga: MangaCardData) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Image(
            bitmap = manga.cover,
            contentDescription = manga.mangaName,
            modifier = DetailsStyle.cover,
            contentScale = ContentScale.Crop,
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = manga.mangaName,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )

            Text("Author: Unknown")
            Text("Artist: Unknown")
            Text("Status: Unknown")
            Text("Chapters: —")
        }
    }
}

@Composable
private fun MangaDescription() {
    Column {
        Text(
            text = "Description",
            fontWeight = FontWeight.Bold,
        )

        Text("No description available.")
    }
}

@Composable
private fun MangaTags() {
    Text(
        text = "No tags available.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ReadingControls() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedButton(
            onClick = {},
            enabled = false,
            modifier = Modifier.weight(0.7f),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("First")
        }

        OutlinedButton(
            onClick = {},
            enabled = false,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("Last unread")
        }

        Button(
            onClick = {},
            enabled = false,
            modifier = Modifier.weight(1.4f),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("Continue reading")
        }
    }
}

@Composable
private fun ChaptersSection() {
    var sortOrder by rememberSaveable {
        mutableStateOf(ChapterSortOrder.LOWEST)
    }

    val sortLabel =
        when (sortOrder) {
            ChapterSortOrder.LOWEST -> {
                "Lowest"
            }

            ChapterSortOrder.NEWEST -> {
                "Newest"
            }
        }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Chapters",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )

            TextButton(
                onClick = {
                    if (sortOrder == ChapterSortOrder.LOWEST) {
                        sortOrder = ChapterSortOrder.NEWEST
                    } else {
                        sortOrder = ChapterSortOrder.LOWEST
                    }
                },
            ) {
                Text("Sort by: $sortLabel")
            }
        }

        Text("Chapter list")
    }
}

@Composable
private fun SuggestionsSection() {
    Column {
        Text(
            text = "Suggestions",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )

        Text("Not implemented yet.")
    }
}

// ========== STYLES ==========

private object DetailsStyle {
    val container = Modifier.fillMaxSize()

    val header =
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)

    val content =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)

    val cover =
        Modifier
            .width(130.dp)
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(12.dp))

    val spacing = Arrangement.spacedBy(16.dp)
}
