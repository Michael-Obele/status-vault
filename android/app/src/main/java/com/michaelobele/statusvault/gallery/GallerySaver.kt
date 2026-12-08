package com.michaelobele.statusvault.gallery

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.michaelobele.statusvault.core.ErrorCodes
import com.michaelobele.statusvault.core.MimeTypes
import com.michaelobele.statusvault.core.VaultException
import com.michaelobele.statusvault.core.copyStream
import com.michaelobele.statusvault.media.StatusItem
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes originals into the gallery with a readable, chronological file name. */
class GallerySaver(private val context: Context) {
    private val resolver = context.contentResolver

    fun save(
        item: StatusItem,
        source: InputStream,
        album: String,
        isCancelled: () -> Boolean
    ): Uri {
        val target = SaveLocations.target(item.kind, album)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName(item))
            put(MediaStore.MediaColumns.MIME_TYPE, item.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, target.relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(target.collection, values)
            ?: throw VaultException(ErrorCodes.STORAGE_FULL, "MediaStore refused the insert")
        try {
            val output = resolver.openOutputStream(uri, "w")
                ?: throw VaultException(ErrorCodes.INTERNAL, "No output stream")
            output.use { out ->
                source.use { input -> copyStream(input, out, isCancelled) }
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw when (error) {
                is VaultException -> error
                is java.io.IOException -> VaultException(
                    if (isStorageFull(error)) ErrorCodes.STORAGE_FULL else ErrorCodes.INTERNAL,
                    error.message,
                    error
                )

                else -> VaultException(ErrorCodes.INTERNAL, error.message, error)
            }
        }
    }

    /** Writes the item into the user's chosen SAF tree, keeping the name and the bytes. */
    fun saveToTree(
        treeUri: Uri,
        item: StatusItem,
        source: InputStream,
        isCancelled: () -> Boolean
    ): Uri {
        val tree = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED, "That save folder is gone")
        if (!tree.isDirectory || !tree.canWrite()) {
            throw VaultException(ErrorCodes.PERMISSION_DENIED, "That save folder is read-only")
        }
        val file = tree.createFile(item.mime, displayName(item))
            ?: tree.createFile(item.mime, uniqueName(displayName(item)))
            ?: throw VaultException(ErrorCodes.STORAGE_FULL, "Could not create the file")
        try {
            val output = resolver.openOutputStream(file.uri)
                ?: throw VaultException(ErrorCodes.INTERNAL, "No output stream")
            output.use { out ->
                source.use { input -> copyStream(input, out, isCancelled) }
            }
            return file.uri
        } catch (error: Exception) {
            file.delete()
            throw when (error) {
                is VaultException -> error
                is java.io.IOException -> VaultException(
                    if (isStorageFull(error)) ErrorCodes.STORAGE_FULL else ErrorCodes.INTERNAL,
                    error.message,
                    error
                )

                else -> VaultException(ErrorCodes.INTERNAL, error.message, error)
            }
        }
    }

    /** "2026-12-08 14-32-05-a1b2c3d4.jpg": readable, unique and safe as one name. */
    fun displayName(item: StatusItem): String =
        displayName(item.key, item.name, item.mime, item.modifiedAt)

    /** Rare filesystem collision fallback, still readable. */
    private fun uniqueName(name: String): String {
        val base = name.substringBeforeLast('.', name)
        val extension = name.substringAfterLast('.', "")
        val numbered = "$base (2)"
        return if (extension.isEmpty()) numbered else "$numbered.$extension"
    }

    /** The provider's display name for a saved URI, with a document fallback. */
    fun nameOf(uri: Uri): String? = nameOf(context, uri)

    companion object {
        /** Shared by the saver and the saved-media reader so the lookup cannot drift. */
        fun nameOf(context: Context, uri: Uri): String? {
            val queried = try {
                context.contentResolver
                    .query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            } catch (_: Exception) {
                null
            }
            return queried ?: DocumentFile.fromSingleUri(context, uri)?.name
        }

        fun displayName(key: String, name: String, mime: String, modifiedAt: Long): String {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date(modifiedAt))
            val safeKey = SaveLocations.StatusKey.keyTokenOf(key)
            val base = "$stamp-$safeKey"
            val extension = MimeTypes.extensionFor(name, mime)
            return if (extension.isEmpty()) base else "$base.$extension"
        }
    }

    private fun isStorageFull(error: java.io.IOException): Boolean {
        val message = error.message?.lowercase() ?: return false
        return message.contains("enospc") || message.contains("no space") || message.contains("full")
    }
}
