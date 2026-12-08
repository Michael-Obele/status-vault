package com.michaelobele.statusvault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MimeTypesTest {
    @Test
    fun `every allow-listed extension maps to a MIME that maps back to an allow-listed extension`() {
        for (extension in MimeTypes.extensions) {
            val mime = MimeTypes.mimeOf(extension)
            assertNotEquals("no MIME mapping for '$extension'", MimeTypes.OCTET_STREAM, mime)
            val roundTrip = MimeTypes.extensionOf(mime)
            assertTrue(
                "'$extension' -> '$mime' -> '$roundTrip' is not allow-listed",
                roundTrip in MimeTypes.extensions
            )
        }
    }

    @Test
    fun `canonical extensions round trip exactly`() {
        val canonical = listOf(
            "jpg", "png", "webp", "gif", "heic", "mp4", "3gp", "mkv", "webm",
            "mp3", "ogg", "m4a", "aac", "wav"
        )
        for (extension in canonical) {
            assertEquals(extension, MimeTypes.extensionOf(MimeTypes.mimeOf(extension)))
        }
    }

    @Test
    fun `alias extensions resolve to their canonical extension`() {
        assertEquals("jpg", MimeTypes.extensionOf(MimeTypes.mimeOf("jpeg")))
        assertEquals("heic", MimeTypes.extensionOf(MimeTypes.mimeOf("heif")))
        assertEquals("ogg", MimeTypes.extensionOf(MimeTypes.mimeOf("opus")))
    }

    @Test
    fun `unknown MIME and extension fall back safely`() {
        assertEquals("", MimeTypes.extensionOf("application/x-nope"))
        assertEquals(MimeTypes.OCTET_STREAM, MimeTypes.mimeOf("exe"))
        assertEquals("", MimeTypes.extensionOf(null))
        assertEquals(MimeTypes.OCTET_STREAM, MimeTypes.mimeOf(null))
    }

    @Test
    fun `lookups are case insensitive`() {
        assertEquals("jpg", MimeTypes.extensionOf("IMAGE/JPEG"))
        assertEquals("image/jpeg", MimeTypes.mimeOf("JPG"))
    }

    @Test
    fun `mimeOfName uses the last extension`() {
        assertEquals("video/mp4", MimeTypes.mimeOfName("clip.final.mp4"))
        assertEquals(MimeTypes.OCTET_STREAM, MimeTypes.mimeOfName("no-extension"))
    }

    @Test
    fun `extensionFor trusts only allow-listed plain names`() {
        assertEquals("png", MimeTypes.extensionFor("photo.png", "image/jpeg"))
        assertEquals("jpg", MimeTypes.extensionFor("../../evil", "image/jpeg"))
        assertEquals("mp4", MimeTypes.extensionFor("clip.exe", "video/mp4"))
    }
}
