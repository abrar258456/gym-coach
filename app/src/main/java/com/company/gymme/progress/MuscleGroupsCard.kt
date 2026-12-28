package com.company.gymme.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.labelRes
import com.company.gymme.progress.model.GroupPeriod
import com.company.gymme.progress.model.MuscleGroupStats
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.kit.RadarAxis
import com.company.gymme.ui.kit.RadarChart
import com.company.gymme.ui.kit.SectionHeader
import com.company.gymme.ui.kit.SegmentedChoice
import com.company.gymme.ui.theme.GymTheme

/** Working sets per muscle group as a radar, with the period choice; [onOpenDetail] adds the link to the detail. */
@Composable
fun MuscleGroupsCard(
    state: MuscleGroupsUiState,
    onPeriod: (GroupPeriod) -> Unit,
    onOpenDetail: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    GymCard(modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.groups_title))
        SegmentedChoice(
            options = GroupPeriod.entries,
            selected = state.period,
            label = { stringResource(it.labelRes()) },
            onSelect = onPeriod,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (state.empty) {
            Text(
                stringResource(R.string.groups_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = GymTheme.colors.textDim,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else {
            val axes = state.counts.map { RadarAxis(stringResource(it.area.labelRes()), it.sets, it.previous) }
            val largest = state.counts.maxOf { maxOf(it.sets, it.previous ?: 0) }
            RadarChart(
                axes = axes,
                scaleMax = MuscleGroupStats.scaleMax(largest),
                contentDescription = radarDescription(axes),
                modifier = Modifier.padding(top = 12.dp),
            )
            Legend(showPrevious = state.counts.any { (it.previous ?: 0) > 0 })
        }
        if (onOpenDetail != null) {
            TextButton(
                onClick = onOpenDetail,
                modifier = Modifier.heightIn(min = 48.dp).align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(contentColor = GymTheme.colors.accentText),
            ) {
                Text(stringResource(R.string.groups_detail_link), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Legend(showPrevious: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val shape = RoundedCornerShape(3.dp)
            Box(
                Modifier.size(12.dp)
                    .background(GymTheme.colors.accent.copy(alpha = 0.25f), shape)
                    .border(2.dp, GymTheme.colors.accentText, shape),
            )
            Text(stringResource(R.string.groups_legend_current), style = MaterialTheme.typography.labelMedium)
        }
        if (showPrevious) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val info = GymTheme.colors.info
                Canvas(Modifier.size(width = 16.dp, height = 12.dp)) {
                    drawLine(
                        info, Offset(0f, size.height / 2), Offset(size.width, size.height / 2),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                    )
                }
                Text(stringResource(R.string.groups_legend_previous), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** "Chest: 12, Shoulders: 8, …" for screen readers. */
@Composable
private fun radarDescription(axes: List<RadarAxis>): String {
    val separator = stringResource(R.string.list_separator)
    return axes.map { stringResource(R.string.groups_radar_item, it.label, number(it.value)) }.joinToString(separator)
}

internal fun GroupPeriod.labelRes(): Int = when (this) {
    GroupPeriod.DAYS_30 -> R.string.groups_period_30
    GroupPeriod.DAYS_90 -> R.string.groups_period_90
    GroupPeriod.ALL -> R.string.groups_period_all
}
