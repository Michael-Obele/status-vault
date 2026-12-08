package com.michaelobele.statusvault.core

import java.util.Locale

/**
 * The one place that knows which media types and extensions Status Vault accepts.
 * Both directions are derived from the same table so they cannot drift apart.
 */
object MimeTypes {
    /** One format: its MIME, canonical extension and any alias names (extensions or MIMEs). */
    private data class Format(val mime: String, val extension: String, val aliases: List<String> = emptyList())

    private val formats = listOf(
        Format("image/jpeg", "jpg", listOf("jpeg")),
        Format("image/png", "png"),
        Format("image/webp", "webp"),
        Format("image/gif", "gif"),
        Format("image/heic", "heic", listOf("heif", "image/heif")),
        Format("video/mp4", "mp4"),
        Format("video/3gpp", "3gp"),
        Format("video/x-matroska", "mkv"),
        Format("video/webm", "webm"),
        Format("audio/mpeg", "mp3"),
        Format("audio/ogg", "ogg", listOf("opus")),
        Format("audio/mp4", "m4a"),
        Format("audio/aac", "aac"),
        Format("audio/wav", "wav")
    )

    private val mimeToExtension: Map<String, String> = buildMap {
        for (format in formats) {
            put(format.mime, format.extension)
            format.aliases.filter { it.contains('/') }.forEach { put(it, format.extension) }
        }
    }

    private val extensionToMime: Map<String, String> = buildMap {
        for (format in formats) {
            put(format.extension, format.mime)
            format.aliases.filterNot { it.contains('/') }.forEach { put(it, format.mime) }
        }
    }

    /** Extensions that are safe to place in a file name. */
    val extensions: Set<String> = extensionToMime.keys

    const val OCTET_STREAM = "application/octet-stream"

    fun extensionOf(mime: String?): String =
        mimeToExtension[mime?.lowercase(Locale.US)] ?: ""

    fun mimeOf(extension: String?): String =
        extensionToMime[extension?.lowercase(Locale.US)] ?: OCTET_STREAM

    fun mimeOfName(name: String): String = mimeOf(name.substringAfterLast('.', ""))

    /** A provider-controlled name is trusted only for a known, plain extension. */
    fun extensionFor(name: String, mime: String): String {
        val fromMime = extensionOf(mime)
        if (name.contains('/') || name.contains('\\') || name.contains("..")) return fromMime
        val candidate = name.substringAfterLast('.', "").lowercase(Locale.US)
        return if (candidate in extensions) candidate else fromMime
    }
}
