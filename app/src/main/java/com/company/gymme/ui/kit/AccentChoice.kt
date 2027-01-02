package com.company.gymme.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.ui.theme.Accent
import com.company.gymme.ui.theme.GymTheme

/** The app's colour, two per row: a dot in the colour and its name, the chosen one outlined. */
@Composable
fun AccentChoice(selected: Accent, onSelect: (Accent) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Accent.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { accent ->
                    val chosen = accent == selected
                    val outline = if (chosen) BorderStroke(2.dp, GymTheme.colors.accentText) else BorderStroke(1.dp, GymTheme.colors.cardBorder)
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(shape)
                            .background(GymTheme.colors.raised)
                            .border(outline, shape)
                            .selectable(selected = chosen, onClick = { onSelect(accent) }, role = Role.RadioButton)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(24.dp).background(accent.color, CircleShape).border(1.dp, GymTheme.colors.cardBorder, CircleShape))
                        Text(stringResource(accent.labelRes()), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

private fun Accent.labelRes(): Int = when (this) {
    Accent.LIME -> R.string.accent_lime
    Accent.BLUE -> R.string.accent_blue
    Accent.PINK -> R.string.accent_pink
    Accent.VIOLET -> R.string.accent_violet
}
