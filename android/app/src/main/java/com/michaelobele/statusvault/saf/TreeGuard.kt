package com.michaelobele.statusvault.saf

import android.net.Uri
import android.provider.DocumentsContract

/**
 * A URI handed in from JS must live under a persisted tree grant before any stream is opened.
 * This is what stops the plugin becoming a confused deputy.
 */
object TreeGuard {
    fun isUnder(uri: Uri, treeUri: Uri): Boolean {
        if (uri == treeUri) return true
        if (uri.authority != treeUri.authority) return false
        return try {
            val documentId = DocumentsContract.getDocumentId(uri)
            val treeId = DocumentsContract.getTreeDocumentId(treeUri)
            documentId == treeId || documentId.startsWith("$treeId/")
        } catch (_: Exception) {
            false
        }
    }
}
