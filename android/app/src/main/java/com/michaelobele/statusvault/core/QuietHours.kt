package com.michaelobele.statusvault.core

import java.util.Calendar

/** True when [nowMillis] falls inside a quiet window, including overnight windows. */
fun isQuiet(window: com.michaelobele.statusvault.state.QuietHours, nowMillis: Long = System.currentTimeMillis()): Boolean {
    if (!window.enabled) return false
    val start = minutesOf(window.start) ?: return false
    val end = minutesOf(window.end) ?: return false
    if (start == end) return false
    val calendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val now = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    return if (start < end) now in start until end else now >= start || now < end
}

/** "HH:mm" to minutes since midnight, or null when the value is malformed. */
fun minutesOf(value: String): Int? {
    val parts = value.split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}
