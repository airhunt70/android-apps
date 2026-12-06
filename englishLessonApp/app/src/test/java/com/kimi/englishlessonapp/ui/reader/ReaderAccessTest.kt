package com.kimi.englishlessonapp.ui.reader

import com.kimi.englishlessonapp.prefs.UserPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderAccessTest {

    @Test
    fun aLearnerCannotSeeTeacherContentOrAnswerKeys() {
        assertFalse(ReaderAccess.canSeeTeacherContent(UserPreferences.ROLE_LEARNER))
        assertFalse(ReaderAccess.showsAnswerKeys(UserPreferences.ROLE_LEARNER))
    }

    @Test
    fun aTeacherSeesTeacherContentAndAnswerKeys() {
        assertTrue(ReaderAccess.canSeeTeacherContent(UserPreferences.ROLE_TEACHER))
        assertTrue(ReaderAccess.showsAnswerKeys(UserPreferences.ROLE_TEACHER))
    }

    @Test
    fun anUnknownRoleIsTreatedAsALearner() {
        assertFalse(ReaderAccess.canSeeTeacherContent("ADMIN"))
        assertFalse(ReaderAccess.showsAnswerKeys(""))
    }
}
