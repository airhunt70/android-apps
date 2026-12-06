package com.kimi.englishlessonapp.ui

import android.content.res.Resources
import com.kimi.englishlessonapp.R

/**
 * Shared accessibility contract (SPEC "Accessibility"): every actionable element carries a spoken
 * label, decorative art is silenced with `clearAndSetSemantics`, and nothing is smaller than 48dp.
 * The label builders live here so the UI and its tests share one source of truth; the strings are
 * resource-backed so they can be localized.
 */
object A11y {
    fun lessonRow(resources: Resources, number: Int, title: String, level: String): String =
        resources.getString(R.string.a11y_lesson_row, number, title, level)

    /** A completed lesson row additionally announces that it is done. */
    fun lessonRowDone(resources: Resources, number: Int, title: String, level: String): String =
        resources.getString(R.string.a11y_lesson_row_done, number, title, level)

    fun dueHero(resources: Resources, due: Int): String = if (due <= 0) {
        resources.getString(R.string.a11y_due_hero_none)
    } else {
        resources.getString(R.string.a11y_due_hero, due)
    }

    fun statTile(resources: Resources, label: String, value: String): String =
        resources.getString(R.string.a11y_stat_tile, label, value)

    fun quest(resources: Resources, studied: Int, target: Int, window: Int): String =
        resources.getString(R.string.a11y_quest, studied, window, target)

    fun streak(resources: Resources, days: Int): String =
        if (days <= 0) {
            resources.getString(R.string.a11y_streak_none)
        } else {
            resources.getString(R.string.a11y_streak, days)
        }

    /** The whole grade button is one target: name + the interval it will schedule. */
    fun gradeButton(resources: Resources, label: String, intervalLabel: String): String =
        if (intervalLabel.isBlank()) {
            label
        } else {
            resources.getString(R.string.a11y_grade_button, label, intervalLabel)
        }

    fun continueCard(resources: Resources, title: String): String =
        resources.getString(R.string.a11y_continue_card, title)
}
