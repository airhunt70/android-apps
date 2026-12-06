package com.kimi.englishlessonapp.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {

    @Test
    fun thePreferenceAloneReducesMotion() {
        assertTrue(MotionPolicy.reduceMotion(prefReduceMotion = true, animatorDurationScale = 1f))
        assertFalse(MotionPolicy.animationsEnabled(prefReduceMotion = true, animatorDurationScale = 1f))
    }

    @Test
    fun aDisabledSystemAnimationScaleReducesMotion() {
        assertTrue(MotionPolicy.reduceMotion(prefReduceMotion = false, animatorDurationScale = 0f))
        assertFalse(MotionPolicy.animationsEnabled(prefReduceMotion = false, animatorDurationScale = 0f))
    }

    @Test
    fun normalMotionStaysEnabled() {
        assertFalse(MotionPolicy.reduceMotion(prefReduceMotion = false, animatorDurationScale = 1f))
        assertTrue(MotionPolicy.animationsEnabled(prefReduceMotion = false, animatorDurationScale = 1f))
    }
}
