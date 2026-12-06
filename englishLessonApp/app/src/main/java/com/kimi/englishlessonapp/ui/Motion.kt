package com.kimi.englishlessonapp.ui

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Reduced-motion policy (SPEC "Reduced motion"): honored when **either** the user's Settings toggle
 * is on **or** the system animation scale is disabled. Pure so both branches are unit-tested.
 */
object MotionPolicy {
    const val ANIMATOR_OFF = 0f

    fun reduceMotion(prefReduceMotion: Boolean, animatorDurationScale: Float): Boolean =
        prefReduceMotion || animatorDurationScale <= ANIMATOR_OFF

    fun animationsEnabled(prefReduceMotion: Boolean, animatorDurationScale: Float): Boolean =
        !reduceMotion(prefReduceMotion, animatorDurationScale)

    fun systemAnimatorScale(context: Context): Float = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
    }.getOrDefault(1f)
}

/** Reads the pref + system scale once, collapsing them into the effective reduce-motion flag. */
@Composable
fun rememberReduceMotion(prefReduceMotion: Boolean): Boolean {
    val context = LocalContext.current
    return remember(prefReduceMotion, context) {
        MotionPolicy.reduceMotion(prefReduceMotion, MotionPolicy.systemAnimatorScale(context))
    }
}
