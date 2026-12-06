package com.kimi.englishlessonapp.ui.settings

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.ui.theme.EnglishLessonAppTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Settings role switch is itself the spoken control a TalkBack user toggles, so the label must
 * live on the switch node (not just the adjacent text). A tall qualifier composes the whole
 * `LazyColumn`.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w400dp-h3200dp")
class SettingsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var preferences: PreferencesRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        preferences = PreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { File(tmp.root, "settings.preferences_pb") },
            ),
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    @Test
    fun theRoleSwitchCarriesItsSpokenLabel() {
        compose.setContent {
            EnglishLessonAppTheme {
                SettingsScreen(database = db, preferences = preferences, onBack = {})
            }
        }

        compose.onNodeWithContentDescription("Tryb nauczyciela").assertExists()
        compose.onNodeWithContentDescription("Codzienne przypomnienie").assertExists()
    }
}
