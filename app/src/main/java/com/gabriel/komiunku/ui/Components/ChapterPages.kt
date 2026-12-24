package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gabriel.komiunku.BackEnd.Database.ReadingPlan
import com.gabriel.komiunku.BackEnd.Database.ReadingTarget

// ========== COMPONENTS ==========

@Composable
fun ChapterPages(
    plan: ReadingPlan,
    chaptersPerPage: Int,
    newest: Boolean,
    onMark: ((Int, Boolean) -> Unit)?,
    onRead: (ReadingTarget) -> Unit,
) {
    val count = plan.pageCount(chaptersPerPage)
    if (count == 0) {
        Text("No chapters available.")
        return
    }
    key(newest, chaptersPerPage) {
        val pager = rememberPagerState(pageCount = { count })
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column {
                for (chapter in plan.page(page, chaptersPerPage, newest)) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable { onRead(ReadingTarget(chapter)) }
                            .padding(horizontal = 8.dp, vertical = 14.dp),
                    ) {
                        Text("Chapter ${chapter.chapterNumber}", Modifier.weight(1f))
                        if (onMark != null) { TextButton(onClick = { onMark(chapter.chapterID, !chapter.isRead) }) {
                            Text(if (chapter.isRead) { "Read - undo" } else { "Mark read" }) }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
        PaginationControls(pager)
    }
}
