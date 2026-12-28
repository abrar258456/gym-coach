package com.company.gymme.ui.kit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.company.gymme.ui.theme.GymTheme

data class NavBarItem(val label: String, val icon: ImageVector)

/** Height of the fade the bar draws above itself; content may scroll under it. */
val NavBarFadeHeight = 24.dp

/**
 * The floating pill bar: exactly 4 [items], two on each side of the centre start button. It draws a fade
 * above itself and keeps 12 dp above the system navigation bar.
 */
@Composable
fun FloatingNavBar(
    items: List<NavBarItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onStart: () -> Unit,
    startDescription: String,
    modifier: Modifier = Modifier,
) {
    require(items.size == 4) { "FloatingNavBar takes exactly 4 items" }
    val background = MaterialTheme.colorScheme.background
    val colors = GymTheme.colors
    Column(modifier.fillMaxWidth()) {
        Spacer(
            Modifier
                .fillMaxWidth()
                .height(NavBarFadeHeight)
                .background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background))),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .background(background)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colors.navBar,
                border = BorderStroke(1.dp, colors.navBarBorder),
                modifier = Modifier.fillMaxWidth().height(64.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxHeight().padding(horizontal = 4.dp).selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    items.forEachIndexed { index, item ->
                        if (index == 2) StartButton(onStart, startDescription)
                        BarItem(item, index == selected, { onSelect(index) }, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun BarItem(item: NavBarItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val color = if (selected) GymTheme.colors.navBarSelected else GymTheme.colors.navBarContent
    Column(
        modifier = modifier
            .widthIn(min = 56.dp)
            .heightIn(min = 64.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(item.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Text(
            item.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun StartButton(onClick: () -> Unit, description: String) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = GymTheme.colors.accent,
        contentColor = GymTheme.colors.onAccent,
        modifier = Modifier.size(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            // The play icon keeps its direction in RTL.
            Icon(Icons.Filled.PlayArrow, contentDescription = description, modifier = Modifier.size(28.dp))
        }
    }
}
