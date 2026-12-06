package com.kimi.englishlessonapp.ui

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.R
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
            "Lekcja 3, Poproszę kilo sera, poziom A1",
            A11y.lessonRow(resources, 3, "Poproszę kilo sera", "A1"),
        )
        assertEquals(
            "Lekcja 3, Poproszę kilo sera, poziom A1, zrobiona",
            A11y.lessonRowDone(resources, 3, "Poproszę kilo sera", "A1"),
        )
        assertEquals("Nic do powtórki dziś", A11y.dueHero(resources, 0))
        assertEquals("Fiszki do powtórki dziś: 7", A11y.dueHero(resources, 7))
        assertEquals("Znane słowa: 12", A11y.statTile(resources, resources.getString(R.string.home_words_known), "12"))
        assertEquals(
            "Kontynuuj lekcję Poproszę kilo sera",
            A11y.continueCard(resources, "Poproszę kilo sera"),
        )
    }

    @Test
    fun gradeButtonsAnnounceTheirNextInterval() {
        assertEquals("Jeszcze raz, następna za <10 min", A11y.gradeButton(resources, "Jeszcze raz", "<10 min"))
        assertEquals("Dobrze", A11y.gradeButton(resources, "Dobrze", ""))
    }

    @Test
    fun questAndStreakAreFramedGently() {
        assertEquals(
            "Cel tygodnia: nauka przez 3 z 7 dni, cel 5",
            A11y.quest(resources, 3, 5, 7),
        )
        assertEquals("Brak serii — to w porządku", A11y.streak(resources, 0))
        assertEquals("Seria 4 dni — dobre tempo", A11y.streak(resources, 4))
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
