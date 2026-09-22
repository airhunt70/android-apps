package com.kimi.polishlessonapp

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.kimi.polishlessonapp.reminder.Notifications
import com.kimi.polishlessonapp.ui.DeepLinkEvent
import com.kimi.polishlessonapp.ui.DeepLinkRouter
import com.kimi.polishlessonapp.ui.LessonApp
import com.kimi.polishlessonapp.ui.theme.PolishLessonAppTheme

class MainActivity : ComponentActivity() {

    private val router = DeepLinkRouter()

    /** The latest reminder-tap event; the monotonic id makes a repeat tap re-route (F3). */
    private val navigation = mutableStateOf<DeepLinkEvent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        routeReminder(intent)
        setContent {
            PolishLessonAppTheme {
                LessonApp(navigation = navigation.value)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        routeReminder(intent)
    }

    private fun routeReminder(intent: Intent?) {
        if (router.onTap(intent?.getStringExtra(Notifications.EXTRA_OPEN_TAB))) {
            navigation.value = router.current
        }
    }
}
