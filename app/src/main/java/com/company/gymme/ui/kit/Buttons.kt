package com.company.gymme.ui.kit

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.company.gymme.ui.theme.GymTheme

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 56.dp), enabled = enabled) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp))
    }
}

@Composable
fun HeroButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = GymTheme.colors
    FilledKitButton(
        text, onClick, modifier, enabled, 56, colors.onAccent, colors.accent,
        disabledContainer = colors.onAccent.copy(alpha = 0.38f),
        disabledLabel = colors.accent.copy(alpha = 0.6f),
    )
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    FilledKitButton(text, onClick, modifier, enabled, 52, GymTheme.colors.raised, MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun FilledKitButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    minHeightDp: Int,
    container: Color,
    label: Color,
    disabledContainer: Color = Color.Unspecified,
    disabledLabel: Color = Color.Unspecified,
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = minHeightDp.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = label,
            disabledContainerColor = disabledContainer,
            disabledContentColor = disabledLabel,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp))
    }
}
