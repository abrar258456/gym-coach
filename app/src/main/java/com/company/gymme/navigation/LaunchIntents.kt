package com.company.gymme.navigation

import android.content.Context
import android.content.Intent
import com.company.gymme.MainActivity

/**
 * Opens the app from a notification or the widget, on [target] if any. It is the launcher's own intent plus an extra,
 * so the app icon finds this task again instead of stacking a second one.
 */
fun launchIntent(context: Context, target: LaunchTarget? = null): Intent = Intent(context, MainActivity::class.java)
    .setAction(Intent.ACTION_MAIN)
    .addCategory(Intent.CATEGORY_LAUNCHER)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .apply { if (target != null) putExtra(LaunchTarget.EXTRA, target.name) }
