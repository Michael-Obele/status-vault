package com.michaelobele.statusvault.saf

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.michaelobele.statusvault.core.ErrorCodes
import com.michaelobele.statusvault.core.VaultException
import com.michaelobele.statusvault.state.FolderGrant
import com.michaelobele.statusvault.state.StateStore
import java.io.InputStream

data class ValidateResult(val ok: Boolean, val fileCount: Int, val reason: String? = null)

class SafRepository(private val context: Context, private val store: StateStore) {
    private val resolver: ContentResolver get() = context.contentResolver

    fun hasPermission(treeUri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == treeUri && it.isReadPermission }

    fun takePersistable(treeUri: Uri) {
        takePersistable(treeUri, write = false)
    }

    fun takePersistable(treeUri: Uri, write: Boolean) {
        val flags = if (write) {
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        } else {
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        try {
            resolver.takePersistableUriPermission(treeUri, flags)
        } catch (_: SecurityException) {
            // Some providers only persist the grant when both flags are requested.
            resolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
    }

    fun release(treeUri: Uri) {
        // A grant may be read-only, read-write, or write-only, so try the widest first.
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val write = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        for (flags in intArrayOf(read or write, read, write)) {
            try {
                resolver.releasePersistableUriPermission(treeUri, flags)
                return
            } catch (_: SecurityException) {
                // Try the narrower flag set.
            }
        }
    }

    /**
     * Drop a role's grant only when no other role still uses the tree. A tree shared by the
     * save folder and a status source keeps the wider flags instead of losing access.
     */
    fun releaseUnused(treeUri: Uri) {
        val state = store.snapshot()
        val usedBySave = state.settings.saveFolder?.uri == treeUri.toString()
        val usedByStatus = state.folders.any { it.uri == treeUri.toString() }
        if (!usedBySave && !usedByStatus) {
            release(treeUri)
            return
        }
        takePersistable(treeUri, write = usedBySave)
    }

    fun grantFor(treeUri: Uri): FolderGrant? = store.folderFor(treeUri.toString())

    fun requireGrant(treeUri: Uri): FolderGrant {
        val grant = grantFor(treeUri) ?: throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED)
        if (!hasPermission(treeUri)) throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED)
        return grant
    }

    fun listFiles(treeUri: Uri): List<DocumentFile> {
        val directory = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED)
        if (!directory.isDirectory) throw VaultException(ErrorCodes.FOLDER_INVALID)
        return directory.listFiles().filter { it.isFile }
    }

    fun openStream(uri: Uri): InputStream {
        val grant = store.snapshot().folders.firstOrNull { TreeGuard.isUnder(uri, Uri.parse(it.uri)) }
            ?: throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED)
        if (!hasPermission(Uri.parse(grant.uri))) {
            throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED)
        }
        return try {
            resolver.openInputStream(uri) ?: throw VaultException(ErrorCodes.FILE_GONE)
        } catch (error: SecurityException) {
            throw VaultException(ErrorCodes.FOLDER_NOT_GRANTED, error.message, error)
        } catch (error: java.io.FileNotFoundException) {
            throw VaultException(ErrorCodes.FILE_GONE, error.message, error)
        }
    }

    /** `requireStoredGrant = false` lets the picker validate a tree before replacing an old grant. */
    fun validate(treeUri: Uri, requireStoredGrant: Boolean = true): ValidateResult {
        if (treeUri.authority != EXTERNAL_STORAGE) {
            return ValidateResult(false, 0, "That is not a device folder")
        }
        if (!hasPermission(treeUri)) {
            return ValidateResult(false, 0, "No folder access")
        }
        if (requireStoredGrant && grantFor(treeUri) == null) {
            return ValidateResult(false, 0, "No folder access")
        }
        // The display path alone is spoofable: require a WhatsApp media path, not any *.Statuses.
        val path = displayPath(treeUri).trimEnd('/')
        if (!WHATSAPP_STATUS_PATH.matches(path)) {
            return ValidateResult(false, 0, "That is not the WhatsApp .Statuses folder")
        }
        val files = listFiles(treeUri).filter { !(it.name?.startsWith(".") ?: true) }
        if (files.isEmpty()) return ValidateResult(false, 0, "No status files found")
        return ValidateResult(true, files.size)
    }

    companion object {
        private const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"

        /** Covers com.whatsapp and com.whatsapp.w4b, both ending in Media/.Statuses. */
        internal val WHATSAPP_STATUS_PATH = Regex("""(^|.*/)com\.whatsapp(\.w4b)?/.*/Media/\.Statuses$""")

        /** "primary:Android/media/..." becomes "Android/media/...". */
        fun displayPath(treeUri: Uri): String = try {
            DocumentsContract.getTreeDocumentId(treeUri).substringAfter(':')
        } catch (_: Exception) {
            treeUri.toString()
        }
    }
}
