package com.company.gymme.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.dp
import com.company.gymme.ui.theme.GymTheme

/**
 * The standard card. With [containerColor] unspecified it is the card colour with a 1 dp border;
 * a specified [containerColor] (for example the error container) is used without the border.
 */
@Composable
fun GymCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val color = if (containerColor.isSpecified) containerColor else GymTheme.colors.card
    val onColor = if (contentColor.isSpecified) contentColor else MaterialTheme.colorScheme.onSurface
    val border = if (containerColor.isSpecified) null else BorderStroke(1.dp, GymTheme.colors.cardBorder)
    val inner: @Composable () -> Unit = { Column(Modifier.padding(contentPadding), content = content) }
    if (onClick != null) {
        Surface(onClick = onClick, modifier = modifier, shape = shape, color = color, contentColor = onColor, border = border, content = inner)
    } else {
        Surface(modifier = modifier, shape = shape, color = color, contentColor = onColor, border = border, content = inner)
    }
}

@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = GymTheme.colors.accent,
        contentColor = GymTheme.colors.onAccent,
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}
