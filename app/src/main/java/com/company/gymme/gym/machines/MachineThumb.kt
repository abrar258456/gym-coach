package com.company.gymme.gym.machines

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.company.gymme.gym.add.MachinePhoto
import java.util.Locale

/** A machine photo ([photo] is a local path or a URL), or a placeholder icon without one. */
@Composable
fun MachineThumb(photo: String?, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (photo == null) {
            Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val isUrl = photo.startsWith("http://") || photo.startsWith("https://")
            MachinePhoto(
                path = photo.takeUnless { isUrl },
                url = photo.takeIf { isUrl },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

// Latin digits in every language.
internal fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)
