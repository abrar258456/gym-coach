package com.company.gymme.widget

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import com.company.gymme.R
import com.company.gymme.home.model.HomeStats
import com.company.gymme.today.TodayMode
import com.company.gymme.today.TodayPlan
import com.company.gymme.ui.theme.Accent
import com.company.gymme.ui.theme.NightCard
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class TodayWidgetViewsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun today(mode: TodayMode? = TodayMode.TRAIN, inProgress: Boolean = false) = TodayWidgetState.Today(
        inProgress = inProgress,
        plan = mode?.let { TodayPlan("p", 1, emptyList(), it, walkTip = false, exerciseCount = 6, estimatedMinutes = 45) },
        week = HomeStats.week(listOf(MONDAY), TRAINING, MONDAY.plusDays(1)),
        weekTarget = 3,
    )

    private fun draw(state: TodayWidgetState, accent: Accent = Accent.LIME, size: WidgetSize = WidgetSize.SMALL): View =
        todayWidgetViews(context, state, accent, size).apply(context, FrameLayout(context))

    private fun View.text(id: Int) = findViewById<TextView>(id)
    private fun View.shown(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    @Test fun `a training day shows the session and the start button`() {
        val view = draw(today())
        assertThat(view.text(R.id.widget_title).text.toString()).isEqualTo("Full body B")
        assertThat(view.shown(R.id.widget_details)).isFalse()
        assertThat(draw(today(), size = WidgetSize.LARGE).text(R.id.widget_details).text.toString()).isEqualTo("6 exercises · about 45 min")
        assertThat(view.shown(R.id.widget_start)).isTrue()
        assertThat(view.findViewById<View>(R.id.widget_start).contentDescription).isEqualTo("Start a session")
    }

    @Test fun `a rest day and a finished day have no start button`() {
        val rest = draw(today(TodayMode.REST))
        assertThat(rest.text(R.id.widget_title).text.toString()).isEqualTo("Rest day")
        assertThat(rest.text(R.id.widget_details).text.toString()).isEqualTo("Next: Full body B")
        assertThat(rest.shown(R.id.widget_start)).isFalse()
        assertThat(draw(today(TodayMode.DONE)).shown(R.id.widget_start)).isFalse()
    }

    @Test fun `a session in progress is resumed, with or without a plan`() {
        for (mode in listOf(TodayMode.REST, null)) {
            val view = draw(today(mode, inProgress = true))
            assertThat(view.text(R.id.widget_title).text.toString()).isEqualTo("Workout in progress")
            assertThat(view.shown(R.id.widget_details)).isFalse()
            assertThat(view.findViewById<View>(R.id.widget_start).contentDescription).isEqualTo("Resume the session")
        }
    }

    @Test fun `without a profile or a plan it only opens the app`() {
        for (state in listOf(TodayWidgetState.NoProfile, TodayWidgetState.NoPlan)) {
            val view = draw(state)
            assertThat(view.shown(R.id.widget_start)).isFalse()
            assertThat(view.shown(R.id.widget_week)).isFalse()
        }
    }

    @Test fun `it is filled with the accent on a training day and dark on the others`() {
        val train = draw(today(), Accent.VIOLET)
        assertThat(train.backgroundTintList?.defaultColor).isEqualTo(Accent.VIOLET.color.toArgb())
        assertThat(train.text(R.id.widget_title).currentTextColor).isEqualTo(Accent.VIOLET.onColor.toArgb())
        for (state in listOf(today(TodayMode.REST), today(TodayMode.DONE), TodayWidgetState.NoPlan, TodayWidgetState.NoProfile)) {
            val dark = draw(state, Accent.VIOLET)
            assertThat(dark.backgroundTintList?.defaultColor).isEqualTo(NightCard.toArgb())
            assertThat(dark.text(R.id.widget_label).currentTextColor).isEqualTo(Accent.VIOLET.color.toArgb())
        }
    }

    @Test fun `the large one adds the week, and the walk on a rest day`() {
        val train = draw(today(), size = WidgetSize.LARGE)
        assertThat(train.findViewById<ViewGroup>(R.id.widget_days).childCount).isEqualTo(7)
        assertThat(train.shown(R.id.widget_walk)).isFalse()
        assertThat(train.shown(R.id.widget_start)).isFalse()
        assertThat(train.shown(R.id.widget_start_large)).isTrue()
        val rest = draw(today(TodayMode.REST), size = WidgetSize.LARGE)
        assertThat(rest.shown(R.id.widget_walk)).isTrue()
        assertThat(rest.shown(R.id.widget_week)).isFalse()
        assertThat(rest.shown(R.id.widget_start_large)).isFalse()
        assertThat(draw(today(TodayMode.DONE), size = WidgetSize.LARGE).shown(R.id.widget_walk)).isFalse()
        assertThat(draw(today(TodayMode.REST, inProgress = true), size = WidgetSize.LARGE).shown(R.id.widget_walk)).isFalse()
        val small = draw(today(TodayMode.REST))
        assertThat(small.shown(R.id.widget_bottom)).isFalse()
        assertThat(small.shown(R.id.widget_walk)).isFalse()
        assertThat(draw(TodayWidgetState.NoPlan, size = WidgetSize.LARGE).shown(R.id.widget_bottom)).isFalse()
    }

    @Test fun `the medium one keeps the days but not the walk`() {
        val rest = draw(today(TodayMode.REST), size = WidgetSize.MEDIUM)
        assertThat(rest.shown(R.id.widget_bottom)).isTrue()
        assertThat(rest.shown(R.id.widget_walk)).isFalse()
        assertThat(draw(today(), size = WidgetSize.MEDIUM).shown(R.id.widget_start)).isTrue()
    }

    @Test fun `each day shows and says its state`() {
        // Thursday: Monday done, Wednesday missed, Friday planned.
        val state = today(TodayMode.REST).copy(week = HomeStats.week(listOf(MONDAY), TRAINING, MONDAY.plusDays(3)))
        val days = draw(state, size = WidgetSize.LARGE).findViewById<ViewGroup>(R.id.widget_days)
        val dots = (0 until 7).map { days.getChildAt(it).findViewById<ImageView>(R.id.widget_day_dot) }
        val icons = dots.map { it.drawable?.let { d -> shadowOf(d).createdFromResId } }
        assertThat(icons).containsExactly(R.drawable.ic_widget_check, null, R.drawable.ic_widget_missed, null, null, null, null).inOrder()
        assertThat((0 until 7).filter { days.getChildAt(it).findViewById<View>(R.id.widget_day_today).visibility == View.VISIBLE })
            .containsExactly(3)
        assertThat(days.contentDescription.toString()).startsWith("Monday, session done. Tuesday, rest. Wednesday, session missed.")
        assertThat(days.contentDescription.toString()).contains("Friday, session planned")
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "fr") fun `nothing is cut in french`() = assertTextsFit()

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "ar") fun `nothing is cut in arabic`() = assertTextsFit()

    /** At the least room of each version with days, at a normal and a large text size. */
    private fun assertTextsFit() {
        for (scale in listOf(0.85f, 1f, 1.3f)) {
            val scaled = context.createConfigurationContext(Configuration(context.resources.configuration).apply { fontScale = scale })
            val density = scaled.resources.displayMetrics.density
            for ((size, room) in widgetSizes(scaled.resources.configuration) - WidgetSize.SMALL) for (mode in TodayMode.entries) {
                val view = todayWidgetViews(scaled, today(mode), Accent.LIME, size).apply(scaled, FrameLayout(scaled))
                fun exactly(dp: Float) = View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
                view.measure(exactly(room.width), exactly(room.height))
                val texts = view.findViewById<View>(R.id.widget_title).parent as View
                val shown = texts.measuredHeight
                texts.measure(
                    View.MeasureSpec.makeMeasureSpec(texts.measuredWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                assertWithMessage("$size $mode at text size $scale").that(shown).isAtLeast(texts.measuredHeight)
            }
        }
    }

    @Test @Config(qualifiers = "ar") fun `arabic is drawn right to left with latin digits`() {
        val view = draw(today(), size = WidgetSize.LARGE)
        assertThat(view.layoutDirection).isEqualTo(View.LAYOUT_DIRECTION_RTL)
        assertThat(view.text(R.id.widget_details).text.toString()).contains("45")
        assertThat(view.text(R.id.widget_week).text.toString()).contains("3")
        for (id in listOf(R.id.widget_details, R.id.widget_week)) {
            assertThat(view.text(id).text.any { it in '\u0660'..'\u0669' }).isFalse()
        }
    }

    private companion object {
        val MONDAY: LocalDate = LocalDate.of(2026, 10, 26)
        val TRAINING = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
    }
}
