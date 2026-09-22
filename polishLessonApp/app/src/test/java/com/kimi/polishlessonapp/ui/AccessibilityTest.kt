package com.kimi.polishlessonapp.ui

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
    private val resources: Resources =
        ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun everyInteractiveSurfaceHasASpokenLabel() {
        assertEquals(
            "Lesson 3, Poproszę kilo sera, level A1",
            A11y.lessonRow(resources, 3, "Poproszę kilo sera", "A1"),
        )
        assertEquals(
            "Lesson 3, Poproszę kilo sera, level A1, done",
            A11y.lessonRowDone(resources, 3, "Poproszę kilo sera", "A1"),
        )
        assertEquals("Nothing due today", A11y.dueHero(resources, 0))
        assertEquals("7 cards due today", A11y.dueHero(resources, 7))
        assertEquals("Words known: 12", A11y.statTile(resources, "Words known", "12"))
        assertEquals(
            "Continue lesson Poproszę kilo sera",
            A11y.continueCard(resources, "Poproszę kilo sera"),
        )
    }

    @Test
    fun gradeButtonsAnnounceTheirNextInterval() {
        assertEquals("Again, next <10 min", A11y.gradeButton(resources, "Again", "<10 min"))
        assertEquals("Good", A11y.gradeButton(resources, "Good", ""))
    }

    @Test
    fun questAndStreakAreFramedGently() {
        assertEquals(
            "Weekly quest: studied 3 of 7 days, target 5",
            A11y.quest(resources, 3, 5, 7),
        )
        assertEquals("No streak yet — that is okay", A11y.streak(resources, 0))
        assertEquals("4 day streak — nice pace", A11y.streak(resources, 4))
    }

    @Test
    fun theUiContentDescriptionsComeFromResources() {
        listOf(
            R.string.a11y_back_to_lessons,
            R.string.a11y_mark_lesson_done,
            R.string.a11y_answer_key,
            R.string.settings_role_toggle,
            R.string.settings_reminder_enable,
        ).forEach { id ->
            assertFalse(resources.getString(id).isBlank())
        }
    }
}
