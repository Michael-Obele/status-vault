package com.michaelobele.statusvault.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MediaRepositoryTest {
    @Test
    fun `key is stable for the same file`() {
        assertEquals(
            MediaRepository.keyOf("folder", "a.jpg", 10, 20),
            MediaRepository.keyOf("folder", "a.jpg", 10, 20)
        )
    }

    @Test
    fun `key changes when size or time changes`() {
        val base = MediaRepository.keyOf("folder", "a.jpg", 10, 20)
        assertNotEquals(base, MediaRepository.keyOf("folder", "a.jpg", 11, 20))
        assertNotEquals(base, MediaRepository.keyOf("folder", "a.jpg", 10, 21))
        assertNotEquals(base, MediaRepository.keyOf("other", "a.jpg", 10, 20))
    }

    @Test
    fun `mime falls back to the extension`() {
        assertEquals("video/mp4", MediaRepository.mimeOf(null, "clip.mp4"))
        assertEquals("audio/ogg", MediaRepository.mimeOf("application/octet-stream", "voice.opus"))
        assertEquals("image/jpeg", MediaRepository.mimeOf("image/jpeg", "whatever.bin"))
    }
}
