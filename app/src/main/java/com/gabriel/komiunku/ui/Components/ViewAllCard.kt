package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ========== COMPONENTS ==========

@Composable
fun ViewAllCard(onViewAllClickEvent: () -> Unit) {
    Box(
        modifier =
            ViewAllCardStyle.card.clickable(
                onClick = onViewAllClickEvent,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "View All",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

// ========== STYLES ==========

private object ViewAllCardStyle {
    val card =
        Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Gray.copy(alpha = 0.3f))
}
