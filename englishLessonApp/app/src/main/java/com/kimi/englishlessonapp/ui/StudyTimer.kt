package com.kimi.englishlessonapp.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Pure accumulator for real foreground study time. Seconds accrue only while the learner is
 * actually studying **and** the host lifecycle is at least `STARTED`, so time spent with the
 * Activity stopped, the screen off, or the app backgrounded is never counted (F1).
 *
 * The clock is injectable; production uses [SystemClock.uptimeMillis], which — unlike
 * `elapsedRealtime` — does **not** advance during deep sleep.
 */
class StudyTimerSession(
    private val clock: () -> Long = SystemClock::uptimeMillis,
    private val onSeconds: (Int) -> Unit,
) {
    private var studying = false
    private var started = false
    private var accruingSince: Long? = null

    fun setStudying(value: Boolean) {
        studying = value
        sync()
    }

    fun onLifecycleEvent(event: Lifecycle.Event) {
        when (event) {
            // PAUSE/RESUME bound the foreground window so screen-off time is not counted (a
            // screen-off does not always deliver ON_STOP promptly); START/STOP are kept for the
            // STARTED-restart path.
            Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> started = true
            Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_PAUSE -> started = false
            else -> return
        }
        sync()
    }

    /** Flushes any accrued time and stops; call when the surface leaves composition. */
    fun dispose() {
        studying = false
        started = false
        sync()
    }

    private fun sync() {
        if (studying && started) {
            if (accruingSince == null) accruingSince = clock()
        } else {
            val since = accruingSince ?: return
            accruingSince = null
            val seconds = ((clock() - since) / 1000L).toInt()
            if (seconds > 0) onSeconds(seconds)
        }
    }
}

/**
 * Accumulates real foreground study time while [studying] is true (a Review tab or an open lesson)
 * and flushes it to prefs when study stops, the Activity is stopped, or the surface closes. The
 * value feeds the Home "minutes studied" tile (SPEC "Home dashboard").
 */
@Composable
fun StudyTimer(
    studying: Boolean,
    preferences: PreferencesRepository,
    clock: () -> Long = SystemClock::uptimeMillis,
    today: () -> String = { LocalDate.now(ZoneId.systemDefault()).toString() },
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val session = remember {
        StudyTimerSession(clock) { seconds ->
            val day = today()
            scope.launch { preferences.addStudySeconds(seconds, day) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> session.onLifecycleEvent(event) }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.dispose()
        }
    }
    LaunchedEffect(studying) { session.setStudying(studying) }
}
