package com.company.gymme.widget

import android.app.PendingIntent
import android.content.Context
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.company.gymme.R
import com.company.gymme.home.model.DayState
import com.company.gymme.home.model.WeekDay
import com.company.gymme.navigation.LaunchTarget
import com.company.gymme.navigation.launchIntent
import com.company.gymme.plan.PlanLabels
import com.company.gymme.plan.StringLabel
import com.company.gymme.profile.model.fullLabelRes
import com.company.gymme.today.TodayMode
import com.company.gymme.ui.theme.Accent
import com.company.gymme.ui.theme.NightBody
import com.company.gymme.ui.theme.NightCard
import com.company.gymme.ui.theme.NightRaised
import com.company.gymme.ui.theme.NightText
import com.company.gymme.ui.theme.NightTextDim
import java.time.format.TextStyle
import java.util.Locale

/** The widget's texts; null lines are hidden. */
internal data class TodayWidgetTexts(val label: String, val title: String, val details: String?, val week: String?)

internal fun todayWidgetTexts(context: Context, state: TodayWidgetState): TodayWidgetTexts {
    val label = context.getString(R.string.home_session_label)
    return when (state) {
        TodayWidgetState.NoProfile ->
            TodayWidgetTexts(context.getString(R.string.app_name), context.getString(R.string.widget_open_app), null, null)
        TodayWidgetState.NoPlan ->
            TodayWidgetTexts(context.getString(R.string.app_name), context.getString(R.string.today_get_plan_title), null, null)
        is TodayWidgetState.Today -> {
            val plan = state.plan
            val dayName = plan?.let { PlanLabels.dayName(it.dayIndex, it.dayName).text(context) }
            val week = context.resources.getQuantityString(
                R.plurals.home_week_progress, state.weekDone, number(state.weekDone), number(state.weekTarget),
            )
            when {
                state.inProgress || plan == null -> TodayWidgetTexts(label, context.getString(R.string.today_resume_title), null, week)
                plan.mode == TodayMode.TRAIN -> {
                    val exercises = context.resources.getQuantityString(R.plurals.plural_exercises, plan.exerciseCount, number(plan.exerciseCount))
                    val minutes = context.getString(R.string.minutes_value, number(plan.estimatedMinutes))
                    TodayWidgetTexts(label, dayName.orEmpty(), context.getString(R.string.widget_session_details, exercises, minutes), week)
                }
                else -> {
                    val title = if (plan.mode == TodayMode.REST) R.string.today_rest_title else R.string.today_done_title
                    TodayWidgetTexts(label, context.getString(title), context.getString(R.string.today_next, dayName), week)
                }
            }
        }
    }
}

/** The widget's colours: the session card of Home when there is something to do, else a dark card. Same in both themes. */
private class WidgetColors(accent: Accent, filled: Boolean) {
    val card = if (filled) accent.color else NightCard
    val text = if (filled) accent.onColor else NightText
    val dim = if (filled) accent.onColor else NightTextDim
    val label = if (filled) accent.onColor else accent.color

    /** Done and planned days, and the start button. */
    val mark = if (filled) accent.onColor else accent.color
    val onMark = if (filled) accent.color else accent.onColor
    val quiet = if (filled) accent.onColor.copy(alpha = 0.16f) else NightBody
}

/** SMALL: the session and its button. MEDIUM adds the week's days. LARGE adds the week's count or, on a rest day, the walk. */
internal enum class WidgetSize { SMALL, MEDIUM, LARGE }

/** The least room each version needs, in dp: the texts grow with the phone's text size, the rest does not. */
internal fun widgetSizes(config: Configuration): Map<WidgetSize, SizeF> {
    // Arabic lines are taller.
    val lines = config.fontScale * if (config.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1.3f else 1.05f
    return mapOf(
        WidgetSize.SMALL to SizeF(110f, 60f),
        WidgetSize.MEDIUM to SizeF(240f, 90f + 62f * lines),
        WidgetSize.LARGE to SizeF(280f * maxOf(1f, config.fontScale), 108f + 84f * lines),
    )
}

/** Android shows the largest version that fits the place the user gave it. */
internal fun todayWidget(context: Context, state: TodayWidgetState, accent: Accent) = RemoteViews(
    widgetSizes(context.resources.configuration).entries
        .associate { (size, room) -> room to todayWidgetViews(context, state, accent, size) },
)

internal fun todayWidgetViews(context: Context, state: TodayWidgetState, accent: Accent, size: WidgetSize): RemoteViews {
    val large = size == WidgetSize.LARGE
    val views = RemoteViews(context.packageName, R.layout.widget_today)
    // The app may be in another language than the home screen: the widget follows the app, direction included.
    views.setInt(android.R.id.background, "setLayoutDirection", context.resources.configuration.layoutDirection)
    val today = state as? TodayWidgetState.Today
    val canStart = today?.canStart == true
    val showDays = today != null && size != WidgetSize.SMALL
    val colors = WidgetColors(accent, filled = canStart)
    fun text(id: Int, color: Color) = views.setTextColor(id, color.toArgb())
    fun tint(id: Int, method: String, color: Color) = views.setColorStateList(id, method, ColorStateList.valueOf(color.toArgb()))

    val texts = todayWidgetTexts(context, state)
    fun line(id: Int, text: String?) {
        views.setTextViewText(id, text.orEmpty())
        views.setViewVisibility(id, if (text == null) View.GONE else View.VISIBLE)
    }
    line(R.id.widget_label, texts.label)
    line(R.id.widget_title, texts.title)
    // Next to the button the small one only has room for the title.
    line(R.id.widget_details, texts.details.takeIf { size != WidgetSize.SMALL || !canStart })
    views.setInt(R.id.widget_title, "setMaxLines", if (showDays) 1 else 2)
    // On a rest day the walk takes the place of the count, which the days show too.
    val walk = large && today != null && !today.inProgress && today.plan?.mode == TodayMode.REST
    line(R.id.widget_week, texts.week.takeIf { large && !walk })
    views.setViewVisibility(R.id.widget_walk, if (walk) View.VISIBLE else View.GONE)
    text(R.id.widget_walk_text, colors.text)
    tint(R.id.widget_walk, "setBackgroundTintList", NightRaised)
    tint(R.id.widget_walk_icon, "setImageTintList", colors.label)
    text(R.id.widget_label, colors.label)
    text(R.id.widget_title, colors.text)
    text(R.id.widget_details, colors.text)
    text(R.id.widget_week, colors.dim)
    tint(android.R.id.background, "setBackgroundTintList", colors.card)

    views.setViewVisibility(R.id.widget_bottom, if (showDays) View.VISIBLE else View.GONE)
    views.removeAllViews(R.id.widget_days)
    if (showDays) {
        today.week.forEach { views.addView(R.id.widget_days, dayViews(context, it, colors)) }
        views.setContentDescription(R.id.widget_days, today.week.joinToString(". ") { dayText(context, it) })
    }

    // One button: next to the days when they leave it room, else next to the texts.
    val startCd = context.getString(if (today?.inProgress == true) R.string.nav_resume_cd else R.string.nav_start_cd)
    for ((id, shown) in listOf(R.id.widget_start to !(large && showDays), R.id.widget_start_large to (large && showDays))) {
        views.setViewVisibility(id, if (canStart && shown) View.VISIBLE else View.GONE)
        tint(id, "setBackgroundTintList", colors.mark)
        tint(id, "setImageTintList", colors.onMark)
        views.setContentDescription(id, startCd)
        views.setOnClickPendingIntent(id, open(context, REQUEST_START, LaunchTarget.START))
    }
    views.setOnClickPendingIntent(android.R.id.background, open(context, REQUEST_OPEN, null))
    return views
}

/** "Monday, session done", as on Home. */
private fun dayText(context: Context, day: WeekDay): String = context.getString(
    when (day.state) {
        DayState.DONE -> R.string.home_day_done
        DayState.PLANNED -> R.string.home_day_planned
        DayState.MISSED -> R.string.home_day_missed
        DayState.REST -> R.string.home_day_rest
    },
    context.getString(day.date.dayOfWeek.fullLabelRes()),
)

private fun dayViews(context: Context, day: WeekDay, colors: WidgetColors): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.widget_day)
    val locale = context.resources.configuration.locales[0]
    views.setTextViewText(R.id.widget_day_name, day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale))
    views.setTextColor(R.id.widget_day_name, (if (day.isToday) colors.label else colors.dim).toArgb())
    views.setViewVisibility(R.id.widget_day_today, if (day.isToday) View.VISIBLE else View.INVISIBLE)
    fun tint(id: Int, method: String, color: Color) = views.setColorStateList(id, method, ColorStateList.valueOf(color.toArgb()))
    tint(R.id.widget_day_today, "setBackgroundTintList", colors.label)
    views.setInt(
        R.id.widget_day_dot, "setBackgroundResource",
        if (day.state == DayState.PLANNED) R.drawable.widget_ring else R.drawable.widget_start_background,
    )
    tint(R.id.widget_day_dot, "setBackgroundTintList", if (day.state == DayState.DONE || day.state == DayState.PLANNED) colors.mark else colors.quiet)
    if (day.state == DayState.DONE) {
        views.setImageViewResource(R.id.widget_day_dot, R.drawable.ic_widget_check)
        tint(R.id.widget_day_dot, "setImageTintList", colors.onMark)
    } else if (day.state == DayState.MISSED) {
        views.setImageViewResource(R.id.widget_day_dot, R.drawable.ic_widget_missed)
        tint(R.id.widget_day_dot, "setImageTintList", colors.dim)
    }
    return views
}

private fun open(context: Context, request: Int, target: LaunchTarget?): PendingIntent = PendingIntent.getActivity(
    context, request, launchIntent(context, target), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

private fun StringLabel.text(context: Context): String =
    context.getString(res, *args.toTypedArray()).let { if (suffix == null) it else "$it $suffix" }

private fun number(n: Int): String = String.format(Locale.ROOT, "%d", n)

// Apart from the notifications' request codes: Android ignores the extras when it compares two intents.
private const val REQUEST_OPEN = 300
private const val REQUEST_START = 301
