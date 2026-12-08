package com.michaelobele.statusvault.work

import android.content.Context
import android.net.Uri
import android.util.Log
import com.michaelobele.statusvault.core.isQuiet
import com.michaelobele.statusvault.media.MediaRepository
import com.michaelobele.statusvault.media.StatusItem
import com.michaelobele.statusvault.notify.NotificationPublisher
import com.michaelobele.statusvault.saf.SafRepository
import com.michaelobele.statusvault.state.StateStore

data class ScanResult(val newCount: Int, val hadAccess: Boolean)

/**
 * One scan, shared by the periodic worker, the instant trigger and runScanNow.
 * Pure Android APIs, no bridge, so it can run with the WebView long gone.
 */
class ScanEngine(private val context: Context) {

    fun scan(): ScanResult {
        val store = StateStore(context)
        val state = store.snapshot()
        if (state.folders.isEmpty()) return ScanResult(0, false)

        val saf = SafRepository(context, store)
        val media = MediaRepository()
        val items = mutableListOf<StatusItem>()
        val lost = mutableListOf<String>()
        val now = System.currentTimeMillis()
        for (folder in state.folders) {
            val tree = Uri.parse(folder.uri)
            if (!saf.hasPermission(tree)) {
                lost += folder.uri
                continue
            }
            try {
                items += media.list(folder, saf)
                store.touchFolder(folder.uri, now)
            } catch (error: Exception) {
                Log.w(TAG, "Could not read ${folder.displayPath}", error)
                lost += folder.uri
            }
        }
        if (items.isEmpty() && state.folders.all { it.uri in lost }) return ScanResult(0, false)

        val current = store.snapshot()
        if (current.lastScanAt == null) {
            // Seeding: the first scan must never announce the whole folder.
            store.markSeen(items.map { it.key }, now)
            store.prune(now)
            store.finishScan(now)
            return ScanResult(0, true)
        }

        val known = current.seen.keys + current.pending.keys
        val newKeys = items.map { it.key }.filter { it !in known }
        val previouslyPendingUnseen = current.pending.keys.any { it !in current.seen }
        if (newKeys.isNotEmpty()) store.addPending(newKeys, now)

        val after = store.snapshot()
        val settings = after.settings.notifications
        val pendingUnseen = after.pending.keys.filter { it !in after.seen }
        val neverAnnounced = pendingUnseen.any { key ->
            (after.pending[key]?.firstSeenAt ?: 0) > (after.lastNotifiedAt ?: 0)
        }
        val quiet = isQuiet(settings.quietHours, now)
        val blockedByUnseen = settings.onlyAfterSeen && previouslyPendingUnseen
        if (settings.enabled && !quiet && !blockedByUnseen && neverAnnounced) {
            val flavors = after.folders.map { it.flavor }.toSet()
            val posted = NotificationPublisher(context).post(
                count = pendingUnseen.size,
                whatsapp = flavors.contains("whatsapp"),
                business = flavors.contains("business")
            )
            // A denied permission must not consume the announcement: retry after it is granted.
            if (posted) store.markNotified(now)
        }

        store.prune(now)
        store.finishScan(now)
        return ScanResult(newKeys.size, true)
    }

    private companion object {
        const val TAG = "ScanEngine"
    }
}
