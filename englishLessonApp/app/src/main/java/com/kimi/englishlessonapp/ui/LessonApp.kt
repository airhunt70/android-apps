package com.kimi.englishlessonapp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.content.PackEntity
import com.kimi.englishlessonapp.data.local.overlay.lessonProgressKey
import com.kimi.englishlessonapp.initializer.InstallStatus
import com.kimi.englishlessonapp.json.Json
import com.kimi.englishlessonapp.json.JsonValue
import com.kimi.englishlessonapp.lesson.Lesson
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.prefs.userPreferencesDataStore
import com.kimi.englishlessonapp.reader.LessonProgressRepository
import com.kimi.englishlessonapp.reader.LessonReaderRepository
import com.kimi.englishlessonapp.reminder.ReminderScheduler
import com.kimi.englishlessonapp.reminder.ReminderStatus
import com.kimi.englishlessonapp.srs.HomeStats
import com.kimi.englishlessonapp.srs.ReviewRepository
import com.kimi.englishlessonapp.ui.onboarding.OnboardingScreen
import com.kimi.englishlessonapp.ui.reader.LessonListScreen
import com.kimi.englishlessonapp.ui.reader.LessonReaderScreen
import com.kimi.englishlessonapp.ui.review.ReviewScreen
import com.kimi.englishlessonapp.ui.settings.SettingsScreen
import com.kimi.englishlessonapp.ui.theme.LocalReduceMotion
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LessonApp(modifier: Modifier = Modifier, navigation: DeepLinkEvent? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val database = remember(context) { AppDatabase.get(context) }
    val repository = remember(database) { LessonReaderRepository(database.contentDao()) }
    val progressRepository = remember(database) { LessonProgressRepository(database.overlayDao()) }
    val preferences = remember(context) {
        PreferencesRepository(context.userPreferencesDataStore)
    }
    val reviewRepository = remember(database) { ReviewRepository(database) }

    // `null` until DataStore answers, so first-run onboarding never flashes while loading.
    val prefsState by preferences.preferences.collectAsStateWithLifecycle(initialValue = null)
    val lessons by repository.observeLessons().collectAsStateWithLifecycle(initialValue = emptyList())
    val packs by repository.observePacks().collectAsStateWithLifecycle(initialValue = emptyList())
    val inProgress by progressRepository.observeInProgress().collectAsStateWithLifecycle(initialValue = null)
    val completedKeys by progressRepository.observeCompletedKeys()
        .collectAsStateWithLifecycle(initialValue = emptySet())
    val installMessage by InstallStatus.message.collectAsStateWithLifecycle()
    val installFinished by InstallStatus.finished.collectAsStateWithLifecycle()

    val prefs = prefsState
    if (prefs == null) {
        LoadingScreen(stringResource(R.string.app_loading))
        return
    }

    if (shouldShowOnboarding(prefs.onboardingComplete)) {
        OnboardingScreen(
            defaultRole = prefs.role,
            onDone = { role -> scope.launch { preferences.completeOnboarding(role) } },
            modifier = modifier,
        )
        return
    }

    val reduceMotion = rememberReduceMotion(prefs.reduceMotion)
    // Keep the scheduled reminder aligned with the preference and the live system gates. Re-running
    // on every STARTED transition re-arms the reminder after the user returns from system settings
    // or turns the channel back on (F4).
    val lifecycleOwner = LocalLifecycleOwner.current
    ReminderRearmEffect(lifecycleOwner, prefs) {
        val status = withContext(Dispatchers.IO) {
            ReminderStatus.read(context, prefs.dailyReminderEnabled, prefs.reminderTime)
        }
        ReminderScheduler.refresh(context, prefs, status)
    }

    var tab by rememberSaveable { mutableStateOf<AppTab?>(null) }
    var selectedPack by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedLesson by rememberSaveable { mutableStateOf<String?>(null) }
    val readerOpen = selectedPack != null && selectedLesson != null
    // A reminder tap routes to Review/Home; otherwise the role picks the landing tab once. The
    // event id changes on every tap, so a repeat tap re-routes even to the same tab (F3).
    LaunchedEffect(navigation?.eventId) {
        navigation?.let { tab = it.tab }
    }
    LaunchedEffect(Unit) {
        if (tab == null) tab = defaultTabForRole(prefs.role)
    }
    val currentTab = tab ?: defaultTabForRole(prefs.role)
    // Lives above the reader branch so the reader's section reveal and practice answers survive
    // closing (Back) and reopening the lesson.
    val readerStateHolder = rememberSaveableStateHolder()

    StudyTimer(studying = readerOpen || currentTab == AppTab.REVIEW, preferences = preferences)

    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        val packId = selectedPack
        val lessonKey = selectedLesson
        if (packId != null && lessonKey != null) {
            val lesson by produceState<Lesson?>(initialValue = null, packId, lessonKey) {
                value = withContext(Dispatchers.IO) { repository.loadLesson(packId, lessonKey) }
            }
            LaunchedEffect(packId, lessonKey) {
                withContext(Dispatchers.IO) {
                    progressRepository.markViewed(packId, lessonKey, Instant.now())
                }
            }
            ReaderHost(
                lesson = lesson,
                packId = packId,
                lessonKey = lessonKey,
                role = prefs.role,
                onBack = {
                    selectedPack = null
                    selectedLesson = null
                },
                onMarkDone = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            progressRepository.markDone(packId, lessonKey, Instant.now())
                        }
                    }
                },
                stateHolder = readerStateHolder,
                done = lessonProgressKey(packId, lessonKey) in completedKeys,
                modifier = modifier,
            )
            return@CompositionLocalProvider
        }

        val stats by produceState<HomeStats?>(initialValue = null, currentTab, prefs) {
            value = withContext(Dispatchers.IO) { reviewRepository.homeStats(prefs) }
        }
        val packTitles = remember(packs) { packs.associate { it.packId to packTitle(it) } }
        val continueLesson = inProgress?.let { progress ->
            lessons.firstOrNull { it.packId == progress.packId && it.lessonKey == progress.lessonKey }
        }

        Scaffold(
            modifier = modifier.fillMaxSize(),
            bottomBar = {
                NavigationBar {
                    AppTab.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = currentTab == destination,
                            onClick = { tab = destination },
                            icon = { Text(destination.glyph, modifier = Modifier.clearAndSetSemantics { }) },
                            label = { Text(stringResource(destination.labelRes())) },
                        )
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                installMessage?.let { message ->
                    Text(
                        text = stringResource(R.string.install_failed, message),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                when (currentTab) {
                    AppTab.HOME -> LessonListScreen(
                        lessons = lessons,
                        packTitles = packTitles,
                        doneKeys = completedKeys,
                        onOpen = { lesson ->
                            selectedPack = lesson.packId
                            selectedLesson = lesson.lessonKey
                        },
                        stats = stats,
                        continueLesson = continueLesson,
                        onContinue = { lesson ->
                            selectedPack = lesson.packId
                            selectedLesson = lesson.lessonKey
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AppTab.REVIEW -> if (installFinished) {
                        ReviewScreen(
                            database = database,
                            preferences = preferences,
                            role = prefs.role,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        LoadingScreen(stringResource(R.string.review_loading))
                    }

                    AppTab.SETTINGS -> SettingsScreen(
                        database = database,
                        preferences = preferences,
                        onBack = { tab = AppTab.HOME },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * Brings the scheduled reminder back in line with the prefs + live system gates every time the app
 * reaches STARTED. Re-running on each STARTED transition is what re-arms the reminder after the user
 * returns from the system permission/channel settings (F4). Extracted so the lifecycle-driven
 * behavior can be exercised directly; [refresh] is the suspend side effect (the real implementation
 * reads [com.kimi.englishlessonapp.reminder.ReminderStatus] and calls
 * [com.kimi.englishlessonapp.reminder.ReminderScheduler.refresh]).
 */
@Composable
internal fun ReminderRearmEffect(
    lifecycleOwner: LifecycleOwner,
    prefs: UserPreferences,
    refresh: suspend () -> Unit,
) {
    LaunchedEffect(lifecycleOwner, prefs.dailyReminderEnabled, prefs.reminderTime) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { refresh() }
    }
}

private fun AppTab.labelRes(): Int = when (this) {
    AppTab.HOME -> R.string.nav_home
    AppTab.REVIEW -> R.string.nav_review
    AppTab.SETTINGS -> R.string.nav_settings
}

/** Add-on packs display as "PackName · Lsn N": prefer the manifest title, fall back to the id. */
internal fun packTitle(pack: PackEntity): String {
    val title = runCatching {
        (Json.parse(pack.manifestJson) as? JsonValue.Obj)
            ?.let { it["title"] as? JsonValue.Str }
            ?.value
    }.getOrNull()
    return title?.takeIf { it.isNotBlank() } ?: pack.packId
}

/**
 * Hosts the lesson reader under a [SaveableStateHolder] keyed by `packId/lessonKey`, so the reader's
 * scroll/answer state is retained while the lesson is closed and restored when it is reopened.
 * [stateHolder] must outlive this composable (it is owned by [LessonApp]).
 */
@Composable
internal fun ReaderHost(
    lesson: Lesson?,
    packId: String,
    lessonKey: String,
    role: String,
    onBack: () -> Unit,
    onMarkDone: () -> Unit,
    stateHolder: SaveableStateHolder,
    modifier: Modifier = Modifier,
    done: Boolean = false,
) {
    stateHolder.SaveableStateProvider("$packId/$lessonKey") {
        if (lesson == null) {
            LoadingScreen(stringResource(R.string.reader_missing_lesson))
        } else {
            LessonReaderScreen(
                lesson = lesson,
                packId = packId,
                role = role,
                onBack = onBack,
                onMarkDone = onMarkDone,
                modifier = modifier,
                done = done,
            )
        }
    }
}

@Composable
private fun LoadingScreen(message: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(message, modifier = Modifier.padding(top = 12.dp))
    }
}
