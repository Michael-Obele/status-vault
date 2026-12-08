package com.michaelobele.statusvault.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanTriggerTest {
    @Test
    fun `only WhatsApp packages trigger a scan`() {
        assertTrue(ScanTrigger.isWhatsApp("com.whatsapp"))
        assertTrue(ScanTrigger.isWhatsApp("com.whatsapp.w4b"))
        assertFalse(ScanTrigger.isWhatsApp("com.example.another.app"))
    }

    @Test
    fun `disabled notifications do not trigger a scan`() {
        assertFalse(ScanTrigger.shouldRun("instant", false, 10_000L, 0L))
    }

    @Test
    fun `periodic mode leaves instant detection off`() {
        assertFalse(ScanTrigger.shouldRun("periodic", true, 10_000L, 0L))
        assertFalse(ScanTrigger.shouldRun("unknown", true, 10_000L, 0L))
    }

    @Test
    fun `debounces a burst but accepts a later event`() {
        assertTrue(ScanTrigger.shouldRun("instant", true, 2_000L, 0L))
        assertFalse(ScanTrigger.shouldRun("instant", true, 3_999L, 2_000L))
        assertTrue(ScanTrigger.shouldRun("instant", true, 4_000L, 2_000L))
    }
}
