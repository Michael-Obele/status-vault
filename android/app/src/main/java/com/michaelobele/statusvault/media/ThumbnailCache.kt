package com.michaelobele.statusvault.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.michaelobele.statusvault.core.ErrorCodes
import com.michaelobele.statusvault.core.VaultException
import com.michaelobele.statusvault.core.sha1
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/** Samples small JPEG thumbnails into cacheDir/thumbs and keeps the cache bounded. */
class ThumbnailCache(
    private val context: Context,
    private val open: (Uri) -> java.io.InputStream,
    private val maxBytes: Long = 200L * 1024 * 1024
) {
    private val directory = File(context.cacheDir, "thumbs").apply { mkdirs() }

    /** Bounded stripe locks: concurrent renders of one destination path are serialised. */
    private val locks = Array(64) { Any() }

    private fun lockFor(file: File): Any = locks[(file.path.hashCode() and Int.MAX_VALUE) % locks.size]

    /** Returns the cached file, generating it first when missing. */
    fun fileFor(item: StatusItem, size: Int = DEFAULT_SIZE): File {
        val file = pathFor(item, size)
        synchronized(lockFor(file)) {
            // Another render may have finished while this one waited for the lock.
            cachedFile(item, size)?.let { return it }
            val bitmap = render(item, size) ?: throw VaultException(ErrorCodes.UNSUPPORTED_MEDIA)
            try {
                writeJpeg(bitmap, file)
            } finally {
                bitmap.recycle()
            }
            evict()
            return file
        }
    }

    fun isCached(item: StatusItem, size: Int = DEFAULT_SIZE): Boolean = cachedFile(item, size) != null

    /** The already-rendered file for [item], or null when it has not been generated yet. */
    fun cachedFile(item: StatusItem, size: Int = DEFAULT_SIZE): File? =
        pathFor(item, size).takeIf { it.exists() && it.length() > 0 }

    /** Size is part of the key: a 512px request must never reuse a 64px render. */
    private fun pathFor(item: StatusItem, size: Int): File =
        File(directory, sha1("${item.key}:$size") + ".jpg")

    private fun render(item: StatusItem, size: Int): Bitmap? = when (item.kind) {
        StatusKind.IMAGE -> decodeSampled(item.uri, size)
        StatusKind.VIDEO -> videoFrame(item.uri, size)
        StatusKind.AUDIO -> placeholder(size)
        StatusKind.OTHER -> placeholder(size)
    }

    private fun decodeSampled(uri: Uri, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val longest = max(bounds.outWidth, bounds.outHeight)
        val sample = max(1, Integer.highestOneBit(max(1, longest / size)))
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = open(uri).use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return scale(decoded, size)
    }

    private fun videoFrame(uri: Uri, size: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime()
                ?: return null
            return scale(frame, size)
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun placeholder(size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.parseColor("#4F46E5"))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = size / 18f
            strokeCap = Paint.Cap.ROUND
        }
        val center = size / 2f
        for (index in -1..1) {
            val x = center + index * size / 5f
            val half = size / 6f - kotlin.math.abs(index) * size / 20f
            canvas.drawLine(x, center - half, x, center + half, paint)
        }
        return bitmap
    }

    private fun scale(source: Bitmap, maxSize: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxSize) return source
        val ratio = maxSize.toFloat() / longest
        val width = max(1, (source.width * ratio).toInt())
        val height = max(1, (source.height * ratio).toInt())
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        if (scaled !== source) source.recycle()
        return scaled
    }

    private fun writeJpeg(bitmap: Bitmap, file: File) {
        // A unique temp name keeps concurrent writers from interleaving the same file.
        val temp = File.createTempFile("thumb", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { stream ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)) {
                    throw VaultException(ErrorCodes.INTERNAL, "Could not encode thumbnail")
                }
                stream.flush()
                stream.fd.sync()
            }
            if (!temp.renameTo(file)) {
                throw VaultException(ErrorCodes.INTERNAL, "Could not store thumbnail")
            }
        } finally {
            temp.delete()
        }
    }

    private fun evict() {
        val files = directory.walkTopDown().filter { it.isFile }
            .sortedBy { it.lastModified() }
            .toList()
        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= maxBytes) break
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    fun size(): Long = directory.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clear(): Long {
        val freed = size()
        // saved/ lives below thumbs/, so remove whole subtrees rather than direct children.
        directory.listFiles()?.forEach { it.deleteRecursively() }
        return freed
    }

    private companion object {
        const val DEFAULT_SIZE = 256
    }
}
