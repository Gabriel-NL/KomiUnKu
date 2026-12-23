package com.gabriel.komiunku.ui.Screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gabriel.komiunku.ui.Components.PaginationControls

// ========== SCREENS ==========

@Composable
fun AllMangasScreen(onBackClickEvent: () -> Unit) {
    val pagerState =
        rememberPagerState(
            initialPage = 0,
            pageCount = { 14 },
        )
    BackHandler {
        onBackClickEvent()
    }

    Column(
        modifier = AllMangasStyle.container,
    ) {
        Header(
            onBackClickEvent = onBackClickEvent,
        )

        OrganizationOptions()

        HorizontalPager(
            state = pagerState,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
        ) { page ->

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Page ${page + 1}",
                    fontSize = 32.sp,
                )
            }
        }

        PaginationControls(
            pagerState = pagerState,
        )
    }
}

// ========== COMPONENTS ==========

@Composable
private fun Header(onBackClickEvent: () -> Unit) {
    Row(
        modifier = AllMangasStyle.header,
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
            text = "All Mangas",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun OrganizationOptions() {
    Row(
        modifier = AllMangasStyle.options,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = {},
            enabled = false,
        ) {
            Text("Sort ▼")
        }

        OutlinedButton(
            onClick = {},
            enabled = false,
        ) {
            Text("Filter ▼")
        }
    }
}

// ========== STYLES ==========

private object AllMangasStyle {
    val container = Modifier.fillMaxSize()

    val header =
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)

    val options =
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
}
