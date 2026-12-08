package com.michaelobele.statusvault.gallery

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GallerySaverTest {
    private val modifiedAt = 1_700_000_000_000L

    private fun name(
        key: String,
        raw: String = "IMG.jpg",
        mime: String = "image/jpeg"
    ): String = GallerySaver.displayName(key, raw, mime, modifiedAt)

    @Test
    fun `same second and extension still get unique names`() {
        val first = name("a1b2c3d4e5f6")
        val second = name("9f8e7d6c5b4a")
        assertNotEquals(first, second)
        assertTrue(
            first.matches(Regex("""\d{4}-\d{2}-\d{2} \d{2}-\d{2}-\d{2}-a1b2c3d4\.jpg"""))
        )
        assertTrue(second.contains("-9f8e7d6c.jpg"))
    }

    @Test
    fun `provider names cannot inject path segments`() {
        val traversal = name("a1b2c3d4", "../../secrets.jpg", "image/png")
        assertFalse(traversal.contains("/"))
        assertFalse(traversal.contains("\\"))
        assertFalse(traversal.contains(".."))
        assertTrue(traversal.endsWith(".png"))

        val windows = name("a1b2c3d4", "C:\\secrets\\clip.jpg", "video/mp4")
        assertFalse(windows.contains("/"))
        assertFalse(windows.contains("\\"))
        assertTrue(windows.endsWith(".mp4"))
    }

    @Test
    fun `unknown extension falls back to a MIME allow-listed one`() {
        assertTrue(name("a1b2c3d4", "status.exe", "video/mp4").endsWith(".mp4"))
        assertTrue(name("a1b2c3d4", "status.bin", "audio/ogg").endsWith(".ogg"))
    }
}
