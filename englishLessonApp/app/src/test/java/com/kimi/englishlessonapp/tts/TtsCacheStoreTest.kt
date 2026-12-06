package com.kimi.englishlessonapp.tts

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TtsCacheStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store(maxBytes: Long = TtsCacheStore.DEFAULT_MAX_BYTES): Pair<TtsCacheStore, File> {
        val primary = File(tmp.root, "cache/tts")
        val external = File(tmp.root, "external/tts")
        return TtsCacheStore(primary, external, maxBytes) to primary
    }

    @Test
    fun writeCandidatesOffersPrimaryThenExternalAndCreatesThem() {
        val (cache, primary) = store()

        val candidates = cache.writeCandidates()

        assertEquals(2, candidates.size)
        assertEquals(primary, candidates[0])
        assertTrue(candidates[0].isDirectory)
        assertTrue(candidates[1].isDirectory)
    }

    @Test
    fun findSearchesPrimaryFirstThenExternal() {
        val (cache, primary) = store(maxBytes = 1)
        val external = File(tmp.root, "external/tts")
        external.mkdirs()
        File(external, "clip.wav").writeBytes(byteArrayOf(1))

        assertEquals(File(external, "clip.wav"), cache.find("clip.wav"))

        primary.mkdirs()
        File(primary, "clip.wav").writeBytes(byteArrayOf(1, 2))
        assertEquals(File(primary, "clip.wav"), cache.find("clip.wav"))
    }

    @Test
    fun findIgnoresEmptyAndMissingFiles() {
        val (cache, primary) = store()
        primary.mkdirs()
        File(primary, "empty.wav").writeBytes(ByteArray(0))

        assertNull(cache.find("empty.wav"))
        assertNull(cache.find("missing.wav"))
    }

    @Test
    fun pruneDeletesOldestFilesUntilUnderBudget() {
        val (cache, primary) = store(maxBytes = 5)
        primary.mkdirs()
        val oldest = File(primary, "old.wav").apply { writeBytes(ByteArray(4)) }
        val newest = File(primary, "new.wav").apply { writeBytes(ByteArray(4)) }
        oldest.setLastModified(1_000L)
        newest.setLastModified(2_000L)

        cache.prune()

        assertFalse(oldest.exists())
        assertTrue(newest.exists())
    }

    @Test
    fun deleteRemovesTheClipFromEveryDirectory() {
        val (cache, _) = store()
        val external = File(tmp.root, "external/tts")
        external.mkdirs()
        File(external, "clip.wav").writeBytes(byteArrayOf(1))

        cache.delete("clip.wav")

        assertNull(cache.find("clip.wav"))
    }
}
