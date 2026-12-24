package com.gabriel.komiunku.ui.Components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// ========== COMPONENTS ==========

@Composable
fun NumericSetting(
    label: String,
    value: Int,
    step: Int = 1,
    minimum: Int = step,
    onValueChangedEvent: (Int) -> Unit,
) {
    Row(
        modifier = NumericSettingStyle.container,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
        )

        TextButton(
            onClick = {
                onValueChangedEvent(value - step)
            },
            enabled = value - step >= minimum,
        ) {
            Text("−")
        }

        Text(
            text = value.toString(),
            textAlign = TextAlign.Center,
            modifier = NumericSettingStyle.value,
        )

        TextButton(
            onClick = {
                onValueChangedEvent(value + step)
            },
            enabled = value <= Int.MAX_VALUE - step,
        ) {
            Text("+")
        }
    }
}

// ========== STYLES ==========

private object NumericSettingStyle {
    val container = Modifier.fillMaxWidth()

    val value = Modifier.width(40.dp)
}
