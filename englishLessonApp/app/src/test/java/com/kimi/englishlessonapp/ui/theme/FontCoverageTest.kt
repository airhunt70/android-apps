package com.kimi.englishlessonapp.ui.theme

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.awt.Font
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Guards against tofu: every bundled face must contain all **18** Polish diacritics, lowercase and
 * uppercase (SPEC "Theme & type"). Reading through the packaged `assets/` also proves the fonts
 * ship in the APK — nothing is downloaded at runtime.
 */
@RunWith(AndroidJUnit4::class)
class FontCoverageTest {

    private val lowercase = "\u0105\u0107\u0119\u0142\u0144\u00f3\u015b\u017a\u017c" // ą ć ę ł ń ó ś ź ż
    private val uppercase = "\u0104\u0106\u0118\u0141\u0143\u00d3\u015a\u0179\u017b" // Ą Ć Ę Ł Ń Ó Ś Ź Ż

    @Test
    fun thereAreExactlyEighteenPolishDiacritics() {
        assertEquals(18, lowercase.length + uppercase.length)
    }

    @Test
    fun everyBundledFaceCoversEveryPolishDiacritic() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val faces = context.assets.list("fonts").orEmpty().filter { it.endsWith(".ttf") }.sorted()
        assertTrue("expected bundled font assets", faces.isNotEmpty())
        assertTrue(faces.contains("Lato-Regular.ttf"))
        assertTrue(faces.contains("Lato-Bold.ttf"))
        assertTrue(faces.contains("Inter-Variable.ttf"))

        for (name in faces) {
            val bytes = context.assets.open("fonts/$name").use { it.readBytes() }
            val temp = File.createTempFile("face-", ".ttf")
            try {
                temp.writeBytes(bytes)
                val font = Font.createFont(Font.TRUETYPE_FONT, temp)
                for (char in lowercase + uppercase) {
                    assertTrue("$name is missing '$char'", font.canDisplay(char))
                }
            } finally {
                temp.delete()
            }
        }
    }
}
