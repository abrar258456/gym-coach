package com.company.gymme.ui.kit

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder

/** Icons the Material core set lacks, drawn on the Material 24 dp viewport (tinted by `Icon`). */
object GymIcons {
    /** Three rounded bars rising from left to right; the icon is not mirrored in RTL. */
    val Chart: ImageVector by lazy {
        materialIcon(name = "GymChart", autoMirror = false) {
            materialPath {
                bar(left = 4f, top = 13f)
                bar(left = 10f, top = 8f)
                bar(left = 16f, top = 3f)
            }
        }
    }

    // A 4-unit-wide bar from [top] down to y = 21, with 2-unit rounded corners.
    private fun PathBuilder.bar(left: Float, top: Float) {
        val right = left + 4f
        val bottom = 21f
        val r = 2f
        moveTo(left + r, top)
        lineTo(right - r, top)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = right, y1 = top + r)
        lineTo(right, bottom - r)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = right - r, y1 = bottom)
        lineTo(left + r, bottom)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = left, y1 = bottom - r)
        lineTo(left, top + r)
        arcTo(r, r, 0f, isMoreThanHalf = false, isPositiveArc = true, x1 = left + r, y1 = top)
        close()
    }
}
