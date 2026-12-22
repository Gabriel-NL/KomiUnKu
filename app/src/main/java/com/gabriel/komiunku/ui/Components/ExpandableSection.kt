package com.gabriel.komiunku.ui.Components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ========== COMPONENTS ==========

@Composable
fun ExpandableSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by rememberSaveable {
        mutableStateOf(false)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                SectionStyle.header.clickable {
                    expanded = !expanded
                },
        ) {
            Text(
                text = if (expanded) "▼" else "▶",
            )

            Spacer(
                modifier = Modifier.width(12.dp),
            )

            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        AnimatedVisibility(
            visible = expanded,
        ) {
            Column(
                modifier = SectionStyle.content,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }

        HorizontalDivider()
    }
}

// ========== STYLES ==========

private object SectionStyle {
    val header =
        Modifier
            .fillMaxWidth()
            .padding(16.dp)

    val content =
        Modifier
            .fillMaxWidth()
            .padding(16.dp)
}
