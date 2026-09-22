package com.kimi.reminderapp.notifications

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ReminderAlarmAssetTest {
    @Test
    fun bundledAlarmIsAValidFiveSecondPcmWavThatSoundsThroughout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = context.resources.openRawResource(R.raw.reminder_alarm).use { it.readBytes() }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(bytes, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(bytes, 36, 4, Charsets.US_ASCII))

        assertEquals(1, buffer.getShort(20).toInt())
        assertEquals(1, buffer.getShort(22).toInt())
        assertEquals(44_100, buffer.getInt(24))
        assertEquals(16, buffer.getShort(34).toInt())

        val dataSize = buffer.getInt(40)
        assertEquals(bytes.size - 44, dataSize)
        val frameCount = dataSize / 2
        val durationSeconds = frameCount.toDouble() / 44_100.0
        assertTrue("expected ~5s but was $durationSeconds", durationSeconds in 4.9..5.1)

        val firstSample = 44
        val lastSample = firstSample + dataSize
        var anySound = false
        var soundAfterHalfway = false
        var offset = firstSample
        while (offset + 1 < lastSample) {
            if (buffer.getShort(offset).toInt() != 0) {
                anySound = true
                if (offset - firstSample >= dataSize / 2) soundAfterHalfway = true
            }
            offset += 2
        }
        assertTrue("alarm asset is silent", anySound)
        assertTrue("second half of the alarm asset is silent", soundAfterHalfway)
    }
}
