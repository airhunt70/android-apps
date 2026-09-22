package com.kimi.reminderapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDraftRulesTest {
    @Test
    fun titleIsRequiredAndTrimmed() {
        assertTrue(TaskDraftRules.isValidTitle("Take vitamin D"))
        assertTrue(TaskDraftRules.isValidTitle("  ok  "))
        assertFalse(TaskDraftRules.isValidTitle(""))
        assertFalse(TaskDraftRules.isValidTitle("   "))
    }

    @Test
    fun blankMaxRepeatsMeansUnlimited() {
        assertTrue(TaskDraftRules.isValidMaxRepeats(""))
        assertNull(TaskDraftRules.parseMaxRepeats("  "))
    }

    @Test
    fun positiveMaxRepeatsParses() {
        assertTrue(TaskDraftRules.isValidMaxRepeats("3"))
        assertEquals(3, TaskDraftRules.parseMaxRepeats("3"))
    }

    @Test
    fun nonPositiveMaxRepeatsIsInvalid() {
        assertFalse(TaskDraftRules.isValidMaxRepeats("0"))
        assertFalse(TaskDraftRules.isValidMaxRepeats("-2"))
        assertFalse(TaskDraftRules.isValidMaxRepeats("two"))
        assertNull(TaskDraftRules.parseMaxRepeats("0"))
    }

    @Test
    fun notesNormalizeToNullWhenBlank() {
        assertNull(TaskDraftRules.normalizedNotes("   "))
        assertEquals("with breakfast", TaskDraftRules.normalizedNotes(" with breakfast "))
    }
}
