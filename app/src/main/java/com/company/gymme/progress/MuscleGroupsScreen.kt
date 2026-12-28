package com.company.gymme.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.profile.model.FocusArea
import com.company.gymme.profile.model.labelRes
import com.company.gymme.progress.model.GroupCount
import com.company.gymme.progress.model.GroupPeriod
import com.company.gymme.progress.model.MuscleGroupStats
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.theme.GymTheme
import kotlin.math.abs

/** The radar card and every group with its sets, most trained first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuscleGroupsScreen(
    state: MuscleGroupsUiState,
    onPeriod: (GroupPeriod) -> Unit,
    onOpenGroup: (FocusArea) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.groups_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(52.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "card") { MuscleGroupsCard(state, onPeriod, onOpenDetail = null) }
            if (!state.empty) {
                item(key = "groups") {
                    val order = MuscleGroupStats.RADAR_ORDER
                    val rows = state.counts.sortedWith(compareByDescending<GroupCount> { it.sets }.thenBy { order.indexOf(it.area) })
                    val largest = rows.maxOf { it.sets }
                    GymCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                        Column {
                            rows.forEachIndexed { index, count ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                GroupRow(count, largest, onOpenGroup)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(count: GroupCount, largest: Int, onOpenGroup: (FocusArea) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onOpenGroup(count.area) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(count.area.labelRes()), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    pluralStringResource(R.plurals.plural_sets, count.sets, number(count.sets)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = GymTheme.colors.textDim,
                )
            }
            val shape = RoundedCornerShape(3.dp)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(shape).background(GymTheme.colors.raised)) {
                val fraction = if (largest > 0) count.sets.toFloat() / largest else 0f
                if (fraction > 0f) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(shape).background(GymTheme.colors.accent))
                }
            }
        }
        count.previous?.let { previous -> Change(count.sets - previous) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = GymTheme.colors.textDim)
    }
}

/** The change since the previous period: "+3" in the accent, "−2" dimmed, "=" when equal. */
@Composable
private fun Change(delta: Int) {
    val text = if (delta == 0) "=" else ProgressFormat.signed(delta.toDouble(), number(abs(delta)))
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (delta > 0) GymTheme.colors.accentText else GymTheme.colors.textDim,
    )
}
