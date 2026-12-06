package com.kimi.englishlessonapp.ui.reader

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.prefs.userPreferencesDataStore
import com.kimi.englishlessonapp.tts.SpeechClip
import com.kimi.englishlessonapp.tts.TtsCacheStore
import com.kimi.englishlessonapp.tts.TtsController
import com.kimi.englishlessonapp.tts.TtsStatus
import com.kimi.englishlessonapp.tts.android.AndroidSpeechPlayer
import com.kimi.englishlessonapp.tts.android.AndroidTtsEngine
import java.io.File

/**
 * Reader-side audio facade. Holds the live [TtsController] and the prefs repository so the reader
 * can observe [TtsController.state] and [UserPreferences] for the slow toggle / keep-screen-on.
 */
@Stable
class ReaderAudio internal constructor(
    val controller: TtsController,
    val prefsRepository: PreferencesRepository,
) {
    fun play(text: String) = controller.play(text)
}

/**
 * Builds the TTS graph for the reader and wires its lifecycle: initialize on enter, shut the engine
 * down and release the player on leave. `preferredVoice` and `slowRate` are pushed from
 * DataStore whenever they change.
 */
@Composable
fun rememberReaderAudio(): ReaderAudio {
    val context = LocalContext.current
    val repository = remember(context) { PreferencesRepository(context.userPreferencesDataStore) }
    val prefs by repository.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())

    val engine = remember(context) { AndroidTtsEngine(context) }
    val player = remember(context) { AndroidSpeechPlayer(context) }
    val cache = remember(context) { ttsCacheStore(context) }
    val controller = remember(engine, player, cache) { TtsController(engine, player, cache) }

    DisposableEffect(engine, player) {
        engine.initialize { ready -> controller.onEngineReady(ready) }
        onDispose {
            controller.stop()
            engine.shutdown()
            player.release()
        }
    }

    LaunchedEffect(prefs.preferredVoice) { controller.setPreferredVoice(prefs.preferredVoice) }
    LaunchedEffect(prefs.slowRate) { controller.setSlowRate(prefs.slowRate) }

    return remember(controller, repository) { ReaderAudio(controller, repository) }
}

private fun ttsCacheStore(context: Context): TtsCacheStore =
    TtsCacheStore(
        primaryDir = File(context.cacheDir, "tts"),
        externalDir = context.getExternalFilesDir(null)?.let { File(it, "tts") },
    )

/** Applies the `keepScreenOn` preference to the hosting window while the reader is displayed. */
@Composable
fun KeepScreenOn(enabled: Boolean) {
    val activity = LocalActivity.current
    DisposableEffect(activity, enabled) {
        val window = activity?.window
        if (enabled) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (enabled) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

/**
 * Compact play affordance: a small ▶ icon button (>= 48dp tap target) instead of the old
 * heavy filled button, so tight rows (Story's 5–13 sentences) no longer crowd into each other. The
 * glyph inherits the surrounding content color — `onSectionSurface` on a section card,
 * `onPrimaryContainer` on a word chip — so it always clears 4.5:1 against its background. TalkBack
 * hears the "Play" description from [R.string.reader_audio_play].
 */
@Composable
fun LanguagePlayButton(
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val playDescription = stringResource(R.string.reader_audio_play)
    val tint = LocalContentColor.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = tint),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics { contentDescription = playDescription },
    ) {
        Text(
            text = "\u25B6",
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

/** Replay + 0.75× slow toggle shared by the reader sections. */
@Composable
fun SlowToggle(slow: Boolean, onToggle: (Boolean) -> Unit) {
    FilledTonalButton(onClick = { onToggle(!slow) }, modifier = Modifier.heightIn(min = 48.dp)) {
        val label = if (slow) R.string.reader_audio_slow_on else R.string.reader_audio_slow
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * Play → repeat → play again shadowing (SPEC "Deck extras"). No scoring; each step replays the same
 * dialogue clip. The steps are visible tonal buttons (not the old faint blue text) with a subtle
 * outline so they read as controls on the speaker-tinted Talk rows.
 */
@Composable
fun ShadowingControls(
    clip: SpeechClip,
    enabled: Boolean,
    onPlay: (String) -> Unit,
) {
    var step by rememberSaveable(clip.audioText) { mutableIntStateOf(0) }
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalButton(
            onClick = { onPlay(clip.audioText); step = 1 },
            enabled = enabled,
            modifier = Modifier.minimumInteractiveComponentSize(),
            border = border,
        ) {
            Text(stringResource(R.string.reader_shadow_play), style = MaterialTheme.typography.labelMedium)
        }
        if (step >= 1) {
            FilledTonalButton(
                onClick = { onPlay(clip.audioText); step = 2 },
                enabled = enabled,
                modifier = Modifier.minimumInteractiveComponentSize(),
                border = border,
            ) {
                Text(stringResource(R.string.reader_shadow_repeat), style = MaterialTheme.typography.labelMedium)
            }
        }
        if (step >= 2) {
            FilledTonalButton(
                onClick = { onPlay(clip.audioText); step = 3 },
                enabled = enabled,
                modifier = Modifier.minimumInteractiveComponentSize(),
                border = border,
            ) {
                Text(stringResource(R.string.reader_shadow_again), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** In-app notice + deep link to `Settings.ACTION_TTS_SETTINGS` when audio is unavailable. */
@Composable
fun TtsStatusNotice(status: TtsStatus, modifier: Modifier = Modifier) {
    if (status == TtsStatus.READY || status == TtsStatus.NOT_INITIALIZED) return
    val context = LocalContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(
                    if (status == TtsStatus.NO_ENGLISH_VOICE) R.string.reader_tts_unavailable else R.string.reader_tts_error,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.Start) {
                TextButton(onClick = { openTtsSettings(context) }) {
                    Text(stringResource(R.string.reader_tts_settings))
                }
            }
        }
    }
}

/**
 * Deep link to the system TTS settings. There is no public `Settings.ACTION_TTS_SETTINGS`
 * constant (verified against `android-36`); the Settings app registers this action string, so we
 * try it first and fall back to Accessibility settings when no activity handles it.
 */
internal const val ACTION_TTS_SETTINGS = "com.android.settings.TTS_SETTINGS"

private fun openTtsSettings(context: Context) {
    val candidates = listOf(
        Intent(ACTION_TTS_SETTINGS),
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
}
