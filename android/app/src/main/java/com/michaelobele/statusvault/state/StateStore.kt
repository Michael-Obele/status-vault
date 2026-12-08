package com.michaelobele.statusvault.state

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class FolderGrant(
    val uri: String,
    val flavor: String,
    val displayPath: String,
    val grantedAt: Long,
    val lastScanAt: Long? = null
)

data class SeenEntry(val firstSeenAt: Long, val seenAt: Long)

data class PendingEntry(val firstSeenAt: Long)

data class QuietHours(
    val enabled: Boolean = false,
    val start: String = "22:00",
    val end: String = "07:00"
)

data class NotificationSettings(
    val enabled: Boolean = true,
    val mode: String = "instant",
    val onlyAfterSeen: Boolean = false,
    val intervalMinutes: Int = 30,
    val quietHours: QuietHours = QuietHours()
)

data class MonitoringSettings(
    val enabled: Boolean = false,
    val intervalMinutes: Int = 30
)

data class AppSettings(
    val notifications: NotificationSettings = NotificationSettings(),
    val monitoring: MonitoringSettings = MonitoringSettings(),
    /** When set, saves go into this SAF tree instead of the MediaStore albums. */
    val saveFolder: SaveFolder? = null
)

data class SaveFolder(
    val uri: String,
    val displayPath: String
)

data class PersistedState(
    val version: Int = 1,
    val folders: List<FolderGrant> = emptyList(),
    val seen: Map<String, SeenEntry> = emptyMap(),
    val pending: Map<String, PendingEntry> = emptyMap(),
    val settings: AppSettings = AppSettings(),
    /** URIs written by this app, the only files the Saved tab may claim or delete. */
    val saved: Set<String> = emptySet(),
    val lastScanAt: Long? = null,
    val lastNotifiedAt: Long? = null
)

/**
 * One small JSON document, written atomically. Thread-safe because the plugin and the
 * WorkManager worker touch it from different threads.
 *
 * org.json ships with Android and avoids a compiler plugin in a Capacitor project, so the
 * versioned document is hand-mapped instead of using kotlinx.serialization.
 */
class StateStore(context: Context) {
    private val file = File(context.filesDir, "state.json")

    fun snapshot(): PersistedState = synchronized(lock) { read() }

    fun update(block: (PersistedState) -> PersistedState): PersistedState = synchronized(lock) {
        val next = block(read())
        write(next)
        next
    }

    private fun read(): PersistedState {
        if (!file.exists()) return PersistedState()
        return try {
            parse(JSONObject(file.readText()))
        } catch (_: Exception) {
            // A corrupt state file must not brick the app: keep a copy and start over.
            runCatching { file.copyTo(File(file.parentFile, "state.corrupt.json"), overwrite = true) }
            PersistedState()
        }
    }

    private fun write(state: PersistedState) {
        val temp = File(file.parentFile, "state.json.tmp")
        temp.outputStream().use { stream ->
            stream.write(serialize(state).toString().toByteArray(Charsets.UTF_8))
            stream.flush()
            stream.fd.sync()
        }
        if (!temp.renameTo(file)) {
            file.delete()
            if (!temp.renameTo(file)) throw IllegalStateException("Could not persist state")
        }
    }

    // ---- Convenience operations, each one atomic -------------------------------------------

    fun folders(): List<FolderGrant> = snapshot().folders

    fun folderFor(uri: String): FolderGrant? = snapshot().folders.firstOrNull { it.uri == uri }

    fun upsertFolder(grant: FolderGrant): PersistedState = update { state ->
        state.copy(folders = state.folders.filter { it.flavor != grant.flavor } + grant)
    }

    fun removeFolder(uri: String): PersistedState = update { state ->
        state.copy(folders = state.folders.filter { it.uri != uri })
    }

    fun touchFolder(uri: String, at: Long): PersistedState = update { state ->
        state.copy(folders = state.folders.map { if (it.uri == uri) it.copy(lastScanAt = at) else it })
    }

    fun markSeen(keys: Collection<String>, now: Long): PersistedState = update { state ->
        val accepted = keys.asSequence()
            .map { it.take(MAX_KEY_LENGTH) }
            .filter { it.isNotEmpty() }
            .take(MAX_SEEN_KEYS)
            .toList()
        val seen = state.seen.toMutableMap()
        for (key in accepted) {
            val first = seen[key]?.firstSeenAt ?: now
            seen[key] = SeenEntry(firstSeenAt = first, seenAt = now)
        }
        val capped = if (seen.size <= MAX_SEEN_KEYS) seen else seen.entries
            .sortedByDescending { it.value.seenAt }
            .take(MAX_SEEN_KEYS)
            .associate { it.key to it.value }
        state.copy(seen = capped, pending = state.pending - accepted.toSet())
    }

    fun addSaved(names: Collection<String>): PersistedState = update { state ->
        state.copy(saved = state.saved + names)
    }

    fun removeSaved(names: Collection<String>): PersistedState = update { state ->
        state.copy(saved = state.saved - names.toSet())
    }

    fun clearSeen(): PersistedState = update { it.copy(seen = emptyMap(), pending = emptyMap()) }

    fun addPending(keys: Collection<String>, now: Long): PersistedState = update { state ->
        val pending = state.pending.toMutableMap()
        for (key in keys) pending.getOrPut(key) { PendingEntry(firstSeenAt = now) }
        state.copy(pending = pending)
    }

    fun markNotified(now: Long): PersistedState = update { it.copy(lastNotifiedAt = now) }

    fun finishScan(now: Long): PersistedState = update { it.copy(lastScanAt = now) }

    /** Drop keys nobody has touched for 48 hours; WhatsApp has long deleted the files. */
    fun prune(now: Long): PersistedState = update { state ->
        val cutoff = now - FORTY_EIGHT_HOURS
        state.copy(
            seen = state.seen.filterValues { it.seenAt >= cutoff },
            pending = state.pending.filterValues { it.firstSeenAt >= cutoff }
        )
    }

    fun setNotificationSettings(settings: NotificationSettings): PersistedState = update { state ->
        state.copy(settings = state.settings.copy(notifications = settings))
    }

    fun setMonitoring(monitoring: MonitoringSettings): PersistedState = update { state ->
        state.copy(settings = state.settings.copy(monitoring = monitoring))
    }

    fun setSaveFolder(folder: SaveFolder?): PersistedState = update { state ->
        state.copy(settings = state.settings.copy(saveFolder = folder))
    }

    companion object {
        private const val FORTY_EIGHT_HOURS = 48L * 60 * 60 * 1000
        private const val MAX_SEEN_KEYS = 5000
        private const val MAX_KEY_LENGTH = 200

        /** Process-wide: the plugin and the WorkManager worker each construct a store. */
        private val lock = Any()

        fun serialize(state: PersistedState): JSONObject = JSONObject().apply {
            put("version", state.version)
            put("folders", JSONArray().apply {
                state.folders.forEach { folder ->
                    put(JSONObject().apply {
                        put("uri", folder.uri)
                        put("flavor", folder.flavor)
                        put("displayPath", folder.displayPath)
                        put("grantedAt", folder.grantedAt)
                        folder.lastScanAt?.let { put("lastScanAt", it) }
                    })
                }
            })
            put("seen", JSONObject().apply {
                state.seen.forEach { (key, entry) ->
                    put(key, JSONObject().put("firstSeenAt", entry.firstSeenAt).put("seenAt", entry.seenAt))
                }
            })
            put("pending", JSONObject().apply {
                state.pending.forEach { (key, entry) ->
                    put(key, JSONObject().put("firstSeenAt", entry.firstSeenAt))
                }
            })
            put("settings", JSONObject().apply {
                put("notifications", JSONObject().apply {
                    put("enabled", state.settings.notifications.enabled)
                    put("mode", state.settings.notifications.mode)
                    put("onlyAfterSeen", state.settings.notifications.onlyAfterSeen)
                    put("intervalMinutes", state.settings.notifications.intervalMinutes)
                    put("quietHours", JSONObject().apply {
                        put("enabled", state.settings.notifications.quietHours.enabled)
                        put("start", state.settings.notifications.quietHours.start)
                        put("end", state.settings.notifications.quietHours.end)
                    })
                })
                state.settings.saveFolder?.let { folder ->
                    put(
                        "saveFolder",
                        JSONObject().put("uri", folder.uri).put("displayPath", folder.displayPath)
                    )
                }
                put("monitoring", JSONObject().apply {
                    put("enabled", state.settings.monitoring.enabled)
                    put("intervalMinutes", state.settings.monitoring.intervalMinutes)
                })
            })
            put("saved", JSONArray(state.saved.toList()))
            state.lastScanAt?.let { put("lastScanAt", it) }
            state.lastNotifiedAt?.let { put("lastNotifiedAt", it) }
        }

        fun parse(json: JSONObject): PersistedState {
            val settings = json.optJSONObject("settings") ?: JSONObject()
            val notifications = settings.optJSONObject("notifications") ?: JSONObject()
            val quiet = notifications.optJSONObject("quietHours") ?: JSONObject()
            val monitoring = settings.optJSONObject("monitoring") ?: JSONObject()
            return PersistedState(
                version = json.optInt("version", 1),
                folders = json.optJSONArray("folders").mapObjects { folder ->
                    FolderGrant(
                        uri = folder.getString("uri"),
                        flavor = folder.optString("flavor", "whatsapp"),
                        displayPath = folder.optString("displayPath", ""),
                        grantedAt = folder.optLong("grantedAt", 0),
                        lastScanAt = if (folder.has("lastScanAt")) folder.optLong("lastScanAt") else null
                    )
                },
                seen = json.optJSONObject("seen").mapSeenValues { entry ->
                    SeenEntry(entry.optLong("firstSeenAt", 0), entry.optLong("seenAt", 0))
                },
                pending = json.optJSONObject("pending").mapPendingValues { entry ->
                    PendingEntry(entry.optLong("firstSeenAt", 0))
                },
                settings = AppSettings(
                    notifications = NotificationSettings(
                        enabled = notifications.optBoolean("enabled", true),
                        mode = notifications.optString("mode", "instant"),
                        onlyAfterSeen = notifications.optBoolean("onlyAfterSeen", false),
                        intervalMinutes = notifications.optInt("intervalMinutes", 30),
                        quietHours = QuietHours(
                            enabled = quiet.optBoolean("enabled", false),
                            start = quiet.optString("start", "22:00"),
                            end = quiet.optString("end", "07:00")
                        )
                    ),
                    saveFolder = settings.optJSONObject("saveFolder")?.let { folder ->
                        SaveFolder(folder.optString("uri", ""), folder.optString("displayPath", ""))
                    },
                    monitoring = MonitoringSettings(
                        enabled = monitoring.optBoolean("enabled", false),
                        intervalMinutes = monitoring.optInt("intervalMinutes", 30)
                    )
                ),
                saved = json.optJSONArray("saved").mapStrings().toSet(),
                lastScanAt = if (json.has("lastScanAt")) json.optLong("lastScanAt") else null,
                lastNotifiedAt = if (json.has("lastNotifiedAt")) json.optLong("lastNotifiedAt") else null
            )
        }

        private fun JSONArray?.mapObjects(block: (JSONObject) -> FolderGrant): List<FolderGrant> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { index -> optJSONObject(index)?.let(block) }
        }

        private fun JSONObject?.mapSeenValues(block: (JSONObject) -> SeenEntry): Map<String, SeenEntry> {
            if (this == null) return emptyMap()
            return keys().asSequence().associateWith { key -> block(optJSONObject(key) ?: JSONObject()) }.toMap()
        }

        private fun JSONObject?.mapPendingValues(block: (JSONObject) -> PendingEntry): Map<String, PendingEntry> {
            if (this == null) return emptyMap()
            return keys().asSequence().associateWith { key -> block(optJSONObject(key) ?: JSONObject()) }.toMap()
        }

        private fun JSONArray?.mapStrings(): List<String> {
            if (this == null) return emptyList()
            return (0 until length()).mapNotNull { optString(it) }
        }
    }
}
