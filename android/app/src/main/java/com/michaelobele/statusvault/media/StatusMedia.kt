package com.michaelobele.statusvault.media

import android.net.Uri

enum class StatusKind(val wire: String) {
    IMAGE("image"),
    VIDEO("video"),
    AUDIO("audio"),
    OTHER("other");

    companion object {
        fun fromMime(mime: String?): StatusKind = when {
            mime == null -> OTHER
            mime.startsWith("image/") -> IMAGE
            mime.startsWith("video/") -> VIDEO
            mime.startsWith("audio/") -> AUDIO
            else -> OTHER
        }
    }
}

/** One cached WhatsApp status file, resolved through the SAF tree. */
data class StatusItem(
    val key: String,
    val name: String,
    val uri: Uri,
    val mime: String,
    val kind: StatusKind,
    val flavor: String,
    val size: Long,
    val modifiedAt: Long,
    val expiresAt: Long
)

/** In-memory key to item index; rebuilt by every listStatuses call. */
class LibraryIndex {
    private val lock = Any()
    private var byKey: Map<String, StatusItem> = emptyMap()

    fun replace(items: List<StatusItem>) = synchronized(lock) {
        byKey = items.associateBy { it.key }
    }

    fun merge(items: List<StatusItem>) = synchronized(lock) {
        byKey = byKey + items.associateBy { it.key }
    }

    fun get(key: String): StatusItem? = synchronized(lock) { byKey[key] }
}
