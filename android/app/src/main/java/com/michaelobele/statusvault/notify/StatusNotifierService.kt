package com.michaelobele.statusvault.notify

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.michaelobele.statusvault.state.StateStore
import com.michaelobele.statusvault.work.ScanScheduler

/**
 * Event-driven instant detection. A WhatsApp notification triggers a scan right away instead of
 * waiting for WorkManager's 15-minute periodic minimum. Reads the package name only: no notification
 * text or extras are inspected, stored, or sent anywhere.
 */
class StatusNotifierService : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { StateStore(applicationContext) }
    private var lastEventAt = 0L

    private val enqueueScan = Runnable { ScanScheduler.runNow(applicationContext) }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val packageName = sbn?.packageName ?: return
        if (!ScanTrigger.isWhatsApp(packageName)) return
        val settings = store.snapshot().settings.notifications
        val now = SystemClock.elapsedRealtime()
        if (!ScanTrigger.shouldRun(settings.mode, settings.enabled, now, lastEventAt)) return
        lastEventAt = now
        handler.removeCallbacks(enqueueScan)
        handler.postDelayed(enqueueScan, ScanTrigger.DEBOUNCE_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(enqueueScan)
        super.onDestroy()
    }
}

/** Framework-free trigger policy, so the detection rules can be unit tested without mocks. */
internal object ScanTrigger {
    const val DEBOUNCE_MS = 2_000L

    fun isWhatsApp(packageName: String): Boolean =
        packageName == WHATSAPP || packageName == BUSINESS

    fun shouldRun(
        mode: String,
        notificationsEnabled: Boolean,
        now: Long,
        lastEventAt: Long
    ): Boolean = notificationsEnabled && mode == "instant" && now - lastEventAt >= DEBOUNCE_MS

    private const val WHATSAPP = "com.whatsapp"
    private const val BUSINESS = "com.whatsapp.w4b"
}
