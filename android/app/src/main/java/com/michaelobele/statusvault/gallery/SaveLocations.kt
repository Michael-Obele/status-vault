package com.michaelobele.statusvault.gallery

import android.net.Uri
import android.provider.MediaStore
import com.michaelobele.statusvault.media.StatusKind

/**
 * One place that decides where a saved status lands and where the Saved tab reads it
 * back, so the saver and the reader cannot disagree.
 */
object SaveLocations {
    const val DEFAULT_ALBUM = "Status Saver"

    data class Target(val collection: Uri, val relativePath: String)

    fun target(kind: StatusKind, album: String): Target = when (kind) {
        StatusKind.IMAGE -> Target(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/$album")
        StatusKind.VIDEO -> Target(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Pictures/$album")
        StatusKind.AUDIO -> Target(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Music/$album")
        StatusKind.OTHER -> Target(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "Download/$album")
    }

    /** Every collection the Saved tab reads, including Downloads for OTHER files. */
    fun buckets(album: String): List<Target> =
        StatusKind.values().map { target(it, album) }.distinctBy { it.collection }

    /**
     * The durable save marker. A saved file is named
     * "yyyy-MM-dd HH-mm-ss-<token>.<ext>", where <token> is the first eight
     * alphanumeric characters of the status key. Because the marker lives in the
     * file name on disk, it survives cache clears, app-data wipes and reinstalls.
     */
    const val TOKEN_LENGTH = 8

    /** The marker carried by a saved file name, or null for a legacy/foreign name. */
    fun keyTokenOf(name: String): String? {
        val base = name.substringBeforeLast('.', name)
        val token = base.substringAfterLast('-', "")
        if (token.length != TOKEN_LENGTH) return null
        if (!token.all { it.isLetterOrDigit() }) return null
        return token
    }

    /** Whether a saved file name identifies the status with this key. */
    fun tokenMatches(name: String, key: String): Boolean {
        val token = keyTokenOf(name) ?: return false
        return token.equals(StatusKey.keyTokenOf(key), ignoreCase = true)
    }

    /**
     * The key-side of the same convention. It lives in a nested object because Kotlin
     * cannot overload two functions that both take one String; this keeps both
     * helpers named `keyTokenOf` and in one file.
     */
    object StatusKey {
        /** First eight alphanumeric characters of a status key, matching the file name. */
        fun keyTokenOf(key: String): String =
            key.filter { it.isLetterOrDigit() }.take(TOKEN_LENGTH).ifEmpty { "0" }
    }
}
