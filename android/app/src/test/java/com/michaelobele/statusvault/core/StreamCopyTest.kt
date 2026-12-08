package com.michaelobele.statusvault.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Covers the copy path GallerySaver uses for both MediaStore and SAF saves.
 * StreamCopy is plain Kotlin, so none of this needs the Android framework.
 */
class StreamCopyTest {
    @Test
    fun `copies every byte across buffer boundaries`() {
        val data = ByteArray(200_000) { (it % 251).toByte() }
        val target = ByteArrayOutputStream()

        copyStream(ByteArrayInputStream(data), target)

        assertArrayEquals(data, target.toByteArray())
    }

    @Test
    fun `empty source produces empty output`() {
        val target = ByteArrayOutputStream()

        copyStream(ByteArrayInputStream(ByteArray(0)), target)

        assertEquals(0, target.size())
    }

    @Test
    fun `cancellation throws JOB_CANCELLED`() {
        val error = assertThrows(VaultException::class.java) {
            copyStream(ByteArrayInputStream(ByteArray(10)), ByteArrayOutputStream()) { true }
        }

        assertEquals(ErrorCodes.JOB_CANCELLED, error.code)
    }

    @Test
    fun `cancellation between reads stops mid-stream`() {
        val data = ByteArray(200_000)
        val target = ByteArrayOutputStream()
        var checks = 0

        val error = assertThrows(VaultException::class.java) {
            copyStream(ByteArrayInputStream(data), target) { checks++ >= 1 }
        }

        assertEquals(ErrorCodes.JOB_CANCELLED, error.code)
        assertTrue("expected a partial copy, got ${target.size()}", target.size() in 1 until data.size)
    }
}
