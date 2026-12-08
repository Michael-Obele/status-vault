package com.michaelobele.statusvault.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.michaelobele.statusvault.core.ErrorCodes
import com.michaelobele.statusvault.core.MimeTypes
import com.michaelobele.statusvault.core.VaultException
import com.michaelobele.statusvault.core.sha1
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.util.UUID

/**
 * On-demand copies of the item being previewed. Every token owns one file, and releasing
 * the token deletes it, so the cache cannot outlive the viewer.
 */
class PreviewCache(private val context: Context) {
    private val directory = File(context.cacheDir, "preview").apply { mkdirs() }
    private val lock = Any()
    private val tokens = mutableMapOf<String, File>()

    fun prepare(item: StatusItem, open: (Uri) -> InputStream): Pair<File, String> {
        // Only an allow-listed extension from our own MIME table may reach the file name.
        val extension = MimeTypes.extensionOf(item.mime).ifEmpty { "bin" }
        val file = File(directory, "${sha1(item.key)}-${UUID.randomUUID()}.$extension")
        try {
            if (item.kind == StatusKind.IMAGE && item.size > EIGHT_MB) {
                downsample(item.uri, open, file)
            } else {
                open(item.uri).use { input -> file.outputStream().use { output -> input.copyTo(output) } }
            }
        } catch (error: Exception) {
            file.delete()
            throw if (error is VaultException) error else VaultException(ErrorCodes.FILE_GONE, error.message, error)
        }
        val token = UUID.randomUUID().toString()
        synchronized(lock) { tokens[token] = file }
        return file to token
    }

    fun release(token: String) {
        val file = synchronized(lock) { tokens.remove(token) } ?: return
        file.delete()
    }

    fun clear(): Long {
        val files = synchronized(lock) {
            tokens.values.toList().also { tokens.clear() }
        }
        val all = (files + (directory.listFiles()?.toList() ?: emptyList())).distinct()
        var freed = 0L
        for (file in all) {
            val length = file.length()
            if (file.delete()) freed += length
        }
        return freed
    }

    fun size(): Long = directory.listFiles()?.sumOf { it.length() } ?: 0

    /**
     * Reads only the bounds, then samples on a second pass. The stream is capped so a
     * malformed or huge file can never be buffered whole in memory.
     */
    private fun downsample(uri: Uri, open: (Uri) -> InputStream, target: File) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { input ->
            BitmapFactory.decodeStream(CappedInputStream(input, MAX_BYTES), null, bounds)
        }
        val longest = maxOf(bounds.outWidth, bounds.outHeight, 1)
        val sample = maxOf(1, Integer.highestOneBit(maxOf(1, longest / 1440)))
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = open(uri).use { input ->
            BitmapFactory.decodeStream(CappedInputStream(input, MAX_BYTES), null, options)
        } ?: throw VaultException(ErrorCodes.UNSUPPORTED_MEDIA)
        try {
            FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        } finally {
            bitmap.recycle()
        }
    }

    /** Stops handing out bytes past [limit], so a decoder can never read an unbounded file. */
    private class CappedInputStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
        private var consumed = 0L

        override fun read(): Int {
            if (consumed >= limit) return -1
            val value = super.read()
            if (value >= 0) consumed++
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (consumed >= limit) return -1
            val allowed = minOf(length.toLong(), limit - consumed).toInt()
            val count = super.read(buffer, offset, allowed)
            if (count > 0) consumed += count
            return count
        }
    }

    companion object {
        private const val EIGHT_MB = 8L * 1024 * 1024
        private const val MAX_BYTES = 64L * 1024 * 1024
    }
}
