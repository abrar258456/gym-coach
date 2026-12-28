package com.company.gymme.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.company.gymme.ui.theme.GymTheme

enum class PillTone { NEUTRAL, ACCENT, INFO, WARN, ON_HERO }

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, tone: PillTone = PillTone.NEUTRAL) {
    val g = GymTheme.colors
    val (container: Color, content: Color) = when (tone) {
        PillTone.NEUTRAL -> g.raised to MaterialTheme.colorScheme.onSurface
        PillTone.ACCENT -> g.accent to g.onAccent
        PillTone.INFO -> g.raised to g.info
        PillTone.WARN -> g.raised to g.warn
        PillTone.ON_HERO -> g.onAccent.copy(alpha = 0.12f) to g.onAccent
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(container)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
