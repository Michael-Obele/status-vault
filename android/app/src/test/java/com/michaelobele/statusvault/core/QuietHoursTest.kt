package com.michaelobele.statusvault.core

import com.michaelobele.statusvault.state.QuietHours
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class QuietHoursTest {
    private fun at(hour: Int, minute: Int): Long {
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, hour)
        calendar.set(Calendar.MINUTE, minute)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    @Test
    fun `disabled window is never quiet`() {
        assertFalse(isQuiet(QuietHours(false, "22:00", "07:00"), at(23, 0)))
    }

    @Test
    fun `overnight window wraps midnight`() {
        val window = QuietHours(true, "22:00", "07:00")
        assertTrue(isQuiet(window, at(23, 30)))
        assertTrue(isQuiet(window, at(2, 0)))
        assertFalse(isQuiet(window, at(12, 0)))
    }

    @Test
    fun `day window is bounded`() {
        val window = QuietHours(true, "13:00", "15:00")
        assertTrue(isQuiet(window, at(14, 0)))
        assertFalse(isQuiet(window, at(16, 0)))
        assertFalse(isQuiet(window, at(12, 59)))
    }

    @Test
    fun `equal ends mean no quiet window`() {
        assertFalse(isQuiet(QuietHours(true, "08:00", "08:00"), at(8, 0)))
    }

    @Test
    fun `malformed time is not quiet`() {
        assertFalse(isQuiet(QuietHours(true, "nope", "07:00"), at(23, 0)))
    }
}
