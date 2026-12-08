package com.michaelobele.statusvault.media

import android.net.Uri
import com.michaelobele.statusvault.core.MimeTypes
import com.michaelobele.statusvault.core.sha1
import com.michaelobele.statusvault.saf.SafRepository
import com.michaelobele.statusvault.state.FolderGrant
import java.util.concurrent.TimeUnit

/** Turns SAF documents into the metadata the bridge is allowed to carry. */
class MediaRepository {

    fun list(folder: FolderGrant, saf: SafRepository): List<StatusItem> {
        val tree = Uri.parse(folder.uri)
        val now = System.currentTimeMillis()
        return saf.listFiles(tree)
            .mapNotNull { document ->
                val name = document.name ?: return@mapNotNull null
                if (name.startsWith(".")) return@mapNotNull null
                val size = document.length()
                if (size <= 0) return@mapNotNull null
                val modifiedAt = document.lastModified().takeIf { it > 0 } ?: now
                val mime = mimeOf(document.type, name)
                StatusItem(
                    key = keyOf(folder.uri, name, size, modifiedAt),
                    name = name,
                    uri = document.uri,
                    mime = mime,
                    kind = StatusKind.fromMime(mime),
                    flavor = folder.flavor,
                    size = size,
                    modifiedAt = modifiedAt,
                    expiresAt = modifiedAt + DAY
                )
            }
            .sortedByDescending { it.modifiedAt }
    }

    companion object {
        private val DAY = TimeUnit.HOURS.toMillis(24)

        fun keyOf(folderUri: String, name: String, size: Long, modifiedAt: Long): String =
            sha1("$folderUri|$name|$size|$modifiedAt")

        fun mimeOf(type: String?, name: String): String {
            if (!type.isNullOrBlank() && type != MimeTypes.OCTET_STREAM) return type
            return MimeTypes.mimeOfName(name)
        }
    }
}
