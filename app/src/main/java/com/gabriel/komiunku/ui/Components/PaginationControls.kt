package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// ========== COMPONENTS ==========

@Composable
fun PaginationControls(pagerState: PagerState) {
    // ========== STATE ==========

    val scope = rememberCoroutineScope()

    val currentPage = pagerState.currentPage
    val totalPages = pagerState.pageCount

    if (totalPages == 0) {
        return
    }

    // ========== ACTIONS ==========

    fun navigateToPage(page: Int) {
        if (page in 0 until totalPages) {
            scope.launch {
                pagerState.animateScrollToPage(page)
            }
        }
    }

    // ========== LAYOUT ==========

    Row(
        modifier = PaginationStyle.container,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        TextButton(
            onClick = {
                navigateToPage(currentPage - 1)
            },
            enabled = currentPage > 0,
        ) {
            Text("<")
        }

        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val visiblePages =
                getVisiblePages(
                    currentPage,
                    totalPages,
                )

            for (page in visiblePages) {
                item {
                    if (page == null) {
                        Text("...")
                    } else {
                        PageButton(
                            page = page,
                            selected = page == currentPage,
                            onPageClickEvent = {
                                navigateToPage(page)
                            },
                        )
                    }
                }
            }
        }

        TextButton(
            onClick = {
                navigateToPage(currentPage + 1)
            },
            enabled = currentPage < totalPages - 1,
        ) {
            Text(">")
        }
    }
}

// ========== COMPONENTS ==========

@Composable
private fun PageButton(
    page: Int,
    selected: Boolean,
    onPageClickEvent: () -> Unit,
) {
    val colors =
        if (selected) {
            ButtonDefaults.filledTonalButtonColors()
        } else {
            ButtonDefaults.textButtonColors()
        }

    TextButton(
        onClick = onPageClickEvent,
        colors = colors,
        modifier = PaginationStyle.pageButton,
        contentPadding = PaddingValues(0.dp),
    ) {
        Text((page + 1).toString())
    }
}

// ========== HELPERS ==========

private fun getVisiblePages(
    currentPage: Int,
    totalPages: Int,
): List<Int?> {
    if (totalPages <= 7) {
        return (0 until totalPages).toList()
    }

    val lastPage = totalPages - 1

    return when {
        currentPage <= 3 -> {
            listOf(
                0,
                1,
                2,
                3,
                4,
                null,
                lastPage,
            )
        }

        currentPage >= lastPage - 3 -> {
            listOf(
                0,
                null,
                lastPage - 4,
                lastPage - 3,
                lastPage - 2,
                lastPage - 1,
                lastPage,
            )
        }

        else -> {
            listOf(
                0,
                null,
                currentPage - 1,
                currentPage,
                currentPage + 1,
                null,
                lastPage,
            )
        }
    }
}

// ========== STYLES ==========

private object PaginationStyle {
    val container =
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)

    val pageButton =
        Modifier
            .widthIn(min = 40.dp)
}
