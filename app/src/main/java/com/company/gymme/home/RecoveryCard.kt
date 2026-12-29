package com.company.gymme.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.company.gymme.R
import com.company.gymme.home.model.MuscleLoad
import com.company.gymme.home.model.RecoveryMap
import com.company.gymme.profile.model.Sex
import com.company.gymme.ui.body.BesideBodyMap
import com.company.gymme.ui.body.BodyMap
import com.company.gymme.ui.body.ColorKey
import com.company.gymme.ui.body.bodyMapWidth
import com.company.gymme.ui.body.muscleNames
import com.company.gymme.ui.kit.GymCard
import com.company.gymme.ui.theme.GymTheme

/** "Your muscles this week": what each muscle did in the last 7 days, and which ones still recover. */
@Composable
internal fun RecoveryCard(recovery: RecoveryMap, sex: Sex?) {
    GymCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.recovery_title), style = MaterialTheme.typography.titleMedium)
        val colors = MuscleLoad.entries.associateWith { it.color() }
        BesideBodyMap(
            mapWidth = bodyMapWidth(150.dp),
            map = {
                BodyMap(
                    sex = sex,
                    colorOf = { muscle -> colors[recovery.loads[muscle]] },
                    description = recoveryDescription(recovery),
                    modifier = Modifier.height(150.dp),
                )
            },
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MuscleLoad.entries.reversed().forEach { ColorKey(colors.getValue(it), stringResource(it.labelRes())) }
            }
        }
        // The shades are close to each other, so the most worked muscles are also named.
        val most = recovery.loads.filterValues { it == MuscleLoad.HIGH }.keys
        if (most.isNotEmpty()) {
            Text(
                stringResource(R.string.recovery_level_cd, stringResource(MuscleLoad.HIGH.labelRes()), muscleNames(most)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        Text(
            when {
                recovery.isEmpty -> stringResource(R.string.recovery_none)
                recovery.recovering.isNotEmpty() -> stringResource(R.string.recovery_recovering, muscleNames(recovery.recovering))
                recovery.workedRecently -> stringResource(R.string.recovery_light)
                else -> stringResource(R.string.recovery_rested)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = GymTheme.colors.textDim,
            modifier = Modifier.padding(top = if (most.isEmpty()) 12.dp else 4.dp),
        )
    }
}

/** "Worked: chest. A little: triceps." for the levels in use; the most worked muscles are already shown as text. */
@Composable
private fun recoveryDescription(recovery: RecoveryMap): String? {
    val lines = listOf(MuscleLoad.MEDIUM, MuscleLoad.LOW).mapNotNull { level ->
        val muscles = recovery.loads.filterValues { it == level }.keys
        if (muscles.isEmpty()) null else stringResource(R.string.recovery_level_cd, stringResource(level.labelRes()), muscleNames(muscles))
    }
    return lines.joinToString(" ").ifEmpty { null }
}

@Composable
private fun MuscleLoad.color(): Color {
    val g = GymTheme.colors
    return when (this) {
        MuscleLoad.REST -> g.bodyBase
        MuscleLoad.LOW -> lerp(g.bodyBase, g.bodyMain, 0.33f)
        MuscleLoad.MEDIUM -> lerp(g.bodyBase, g.bodyMain, 0.66f)
        MuscleLoad.HIGH -> g.bodyMain
    }
}

@StringRes
private fun MuscleLoad.labelRes(): Int = when (this) {
    MuscleLoad.REST -> R.string.recovery_rest
    MuscleLoad.LOW -> R.string.recovery_low
    MuscleLoad.MEDIUM -> R.string.recovery_medium
    MuscleLoad.HIGH -> R.string.recovery_high
}
