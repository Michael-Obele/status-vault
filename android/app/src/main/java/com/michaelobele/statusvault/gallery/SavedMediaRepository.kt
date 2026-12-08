package com.michaelobele.statusvault.gallery

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.michaelobele.statusvault.core.ErrorCodes
import com.michaelobele.statusvault.core.MimeTypes
import com.michaelobele.statusvault.core.VaultException
import com.michaelobele.statusvault.core.sha1
import com.michaelobele.statusvault.media.StatusKind
import com.michaelobele.statusvault.saf.TreeGuard
import com.michaelobele.statusvault.state.SaveFolder
import com.michaelobele.statusvault.state.StateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class SavedMedia(
    val uri: Uri,
    val name: String,
    val mime: String,
    val kind: StatusKind,
    val size: Long,
    val savedAt: Long,
    val album: String,
    val thumbFile: File?,
    /** The "-<key8>" marker in the file name, or null for a legacy/foreign name. */
    val keyToken: String? = SaveLocations.keyTokenOf(name)
)

/**
 * Reads back only what Status Vault saved: either the app's gallery albums or the
 * folder the user chose for saves. Deleting and opening work for both.
 */
class SavedMediaRepository(private val context: Context, private val store: StateStore) {
    private val resolver = context.contentResolver
    private val thumbDir = File(context.cacheDir, "thumbs/saved").apply { mkdirs() }
    private val shareDir = File(context.cacheDir, "share").apply { mkdirs() }

    private val buckets = SaveLocations.buckets(SaveLocations.DEFAULT_ALBUM)

    /** Bounded stripe locks: concurrent renders of one thumbnail path are serialised. */
    private val thumbLocks = Array(64) { Any() }

    private fun lockFor(file: File): Any = thumbLocks[(file.path.hashCode() and Int.MAX_VALUE) % thumbLocks.size]

    /** [withThumbnails] is false for callers that only need names or URIs. */
    fun list(saveFolder: SaveFolder?, withThumbnails: Boolean = true): List<SavedMedia> =
        if (saveFolder != null) listTree(saveFolder, withThumbnails) else listGallery(withThumbnails)

    /** URIs this app wrote, kept as defence-in-depth for delete authorisation. */
    private fun recorded(): Set<String> = store.snapshot().saved

    private fun listTree(folder: SaveFolder, withThumbnails: Boolean): List<SavedMedia> {
        val tree = DocumentFile.fromTreeUri(context, Uri.parse(folder.uri)) ?: return emptyList()
        return tree.listFiles()
            .filter { it.isFile && !(it.name?.startsWith(".") ?: true) }
            .map { file ->
                val name = file.name ?: "status"
                val mime = file.type ?: MimeTypes.mimeOfName(name)
                SavedMedia(
                    uri = file.uri,
                    name = name,
                    mime = mime,
                    kind = StatusKind.fromMime(mime),
                    size = file.length(),
                    savedAt = file.lastModified(),
                    album = folder.displayPath,
                    thumbFile = if (withThumbnails) thumbnail(file.uri, name, mime) else null
                )
            }
            .sortedByDescending { it.savedAt }
    }

    private fun listGallery(withThumbnails: Boolean): List<SavedMedia> {
        val result = mutableListOf<SavedMedia>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        for (bucket in buckets) {
            try {
                resolver.query(
                    bucket.collection,
                    projection,
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
                    arrayOf("${bucket.relativePath}%"),
                    "${MediaStore.MediaColumns.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                    val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                    val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
                    while (cursor.moveToNext()) {
                        val uri = ContentUris.withAppendedId(bucket.collection, cursor.getLong(idColumn))
                        val mime = cursor.getString(mimeColumn) ?: MimeTypes.OCTET_STREAM
                        val name = cursor.getString(nameColumn) ?: "status"
                        result += SavedMedia(
                            uri = uri,
                            name = name,
                            mime = mime,
                            kind = StatusKind.fromMime(mime),
                            size = cursor.getLong(sizeColumn),
                            savedAt = cursor.getLong(dateColumn) * 1000,
                            album = cursor.getString(pathColumn)?.trimEnd('/') ?: bucket.relativePath,
                            thumbFile = if (withThumbnails) thumbnail(uri, name, mime) else null
                        )
                    }
                }
            } catch (_: Exception) {
                // A bucket that cannot be read is not worth failing the whole tab over.
            }
        }
        return result.sortedByDescending { it.savedAt }
    }

    /** Only URIs in the current listing, under the configured folder, may be deleted. */
    fun delete(uris: List<String>) {
        val folder = store.snapshot().settings.saveFolder
        val listed = list(folder, withThumbnails = false).associateBy { it.uri.toString() }
        val tree = folder?.let { Uri.parse(it.uri) }
        val recorded = recorded()
        for (value in uris) {
            val entry = listed[value] ?: throw VaultException(ErrorCodes.PERMISSION_DENIED)
            // The listing alone is not enough: the file must look like ours, live in an
            // app album, or be a custody record left by an earlier save.
            val allowed = entry.keyToken != null || isInAppAlbum(entry) || value in recorded
            if (!allowed) throw VaultException(ErrorCodes.PERMISSION_DENIED)
            val uri = entry.uri
            if (tree != null && !TreeGuard.isUnder(uri, tree)) {
                throw VaultException(ErrorCodes.PERMISSION_DENIED)
            }
            try {
                if (uri.scheme == "content" && uri.authority?.startsWith("com.android.externalstorage") == true) {
                    val file = DocumentFile.fromSingleUri(context, uri)
                    if (file?.delete() != true) throw VaultException(ErrorCodes.PERMISSION_DENIED)
                } else {
                    resolver.delete(uri, null, null)
                }
                store.removeSaved(listOf(value))
            } catch (error: SecurityException) {
                throw VaultException(ErrorCodes.PERMISSION_DENIED, error.message, error)
            }
        }
    }

    /** Whether this entry sits in one of the albums Status Vault writes to. */
    private fun isInAppAlbum(media: SavedMedia): Boolean = buckets.any { bucket ->
        val path = bucket.relativePath.trimEnd('/')
        media.album == path || media.album.startsWith("$path/")
    }

    /**
     * Opening a document URI in another app is unreliable, so copy to our share
     * cache and hand that to the viewer through FileProvider. The copy runs on IO
     * and only the chooser touches the main thread.
     */
    suspend fun open(uri: Uri) {
        val mime = resolver.getType(uri) ?: MimeTypes.mimeOfName(GallerySaver.nameOf(context, uri) ?: "")
        val name = safeName(uri, mime)
        val target = withContext(Dispatchers.IO) {
            shareDir.listFiles()?.forEach { it.delete() }
            val file = File(shareDir, name)
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file).use { output -> input.copyTo(output) }
            } ?: throw VaultException(ErrorCodes.FILE_GONE)
            file
        }
        val shared = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(shared, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        withContext(Dispatchers.Main) {
            context.startActivity(
                Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** A provider name may only contribute an allow-listed extension, never a path. */
    private fun safeName(uri: Uri, mime: String): String {
        val raw = GallerySaver.nameOf(context, uri) ?: "status"
        val base = raw.substringBeforeLast('.', raw)
            .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == ' ' }
            .trim()
            .take(80)
            .ifEmpty { "status-${System.currentTimeMillis()}" }
        val extension = MimeTypes.extensionFor(raw, mime)
        return if (extension.isEmpty()) base else "$base.$extension"
    }

    private fun thumbnail(uri: Uri, name: String, mime: String): File? {
        val file = File(thumbDir, sha1(uri.toString()) + ".jpg")
        synchronized(lockFor(file)) {
            if (file.exists() && file.length() > 0) return file
            if (mime.startsWith("audio/")) return null
            val bitmap = try {
                resolver.loadThumbnail(uri, Size(256, 256), null)
            } catch (error: Exception) {
                Log.w(TAG, "No system thumbnail for $name, decoding instead", error)
                fallbackThumbnail(uri, mime)
            } ?: return null
            return try {
                writeJpeg(bitmap, file)
                file
            } finally {
                bitmap.recycle()
            }
        }
    }

    /** Unique temp plus an atomic rename: a concurrent render can never truncate the cache. */
    private fun writeJpeg(bitmap: Bitmap, file: File) {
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

    /** Some MediaStore and document entries refuse loadThumbnail; decode the frame ourselves. */
    private fun fallbackThumbnail(uri: Uri, mime: String): Bitmap? = try {
        if (mime.startsWith("video/")) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(
                    stream,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = 4 }
                )
            }
        }
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val TAG = "SavedMedia"
    }
}
