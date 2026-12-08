package com.michaelobele.statusvault.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveLocationsTest {

    // ---- keyTokenOf(name): the marker carried by a saved file name ------------------------

    @Test
    fun `token is read from the end of a saved file name`() {
        assertEquals("a1b2c3d4", SaveLocations.keyTokenOf("2026-12-08 11-06-12-a1b2c3d4.jpg"))
        assertEquals("9f8e7d6c", SaveLocations.keyTokenOf("2026-12-08 11-06-12-9f8e7d6c.mp4"))
    }

    @Test
    fun `a name with no marker returns null`() {
        assertNull(SaveLocations.keyTokenOf("status.jpg"))
        assertNull(SaveLocations.keyTokenOf("IMG-20240101-WA0001.jpg"))
    }

    @Test
    fun `a numbered duplicate name returns null`() {
        assertNull(SaveLocations.keyTokenOf("2026-12-08 11-06-12 (3).jpg"))
    }

    @Test
    fun `a token must be exactly eight alphanumeric characters`() {
        assertNull(SaveLocations.keyTokenOf("2026-12-08 11-06-12-a1b2.jpg"))
        assertNull(SaveLocations.keyTokenOf("2026-12-08 11-06-12-a1b2c3d4e5.jpg"))
        assertNull(SaveLocations.keyTokenOf("2026-12-08 11-06-12-a1b2c3 4.jpg"))
    }

    // ---- keyTokenOf(key): the key side of the same convention ------------------------------

    @Test
    fun `key token is the first eight alphanumeric characters`() {
        assertEquals("a1b2c3d4", SaveLocations.StatusKey.keyTokenOf("a1b2c3d4e5f6"))
        assertEquals("a1b2c3d4", SaveLocations.StatusKey.keyTokenOf("a1-b2-c3-d4-e5"))
        assertEquals("0", SaveLocations.StatusKey.keyTokenOf("---"))
    }

    @Test
    fun `the file name marker and the key token agree`() {
        val key = "a1b2c3d4e5f6"
        val name = GallerySaver.displayName(key, "IMG.jpg", "image/jpeg", 1_700_000_000_000L)
        assertEquals(SaveLocations.StatusKey.keyTokenOf(key), SaveLocations.keyTokenOf(name))
    }

    // ---- matching: a token on disk marks the key ------------------------------------------

    @Test
    fun `a saved file token marks the corresponding key`() {
        assertTrue(SaveLocations.tokenMatches("2026-12-08 11-06-12-a1b2c3d4.jpg", "a1b2c3d4e5f6"))
    }

    @Test
    fun `a name without a token does not mark a key`() {
        assertFalse(SaveLocations.tokenMatches("status.jpg", "a1b2c3d4e5f6"))
        assertFalse(SaveLocations.tokenMatches("2026-12-08 11-06-12 (3).jpg", "a1b2c3d4e5f6"))
    }

    @Test
    fun `a different token does not mark a key`() {
        assertFalse(SaveLocations.tokenMatches("2026-12-08 11-06-12-deadbeef.jpg", "a1b2c3d4e5f6"))
    }

    @Test
    fun `matching ignores case`() {
        assertTrue(SaveLocations.tokenMatches("2026-12-08 11-06-12-A1B2C3D4.JPG", "a1b2c3d4e5f6"))
    }
}
