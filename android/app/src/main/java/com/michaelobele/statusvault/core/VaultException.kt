package com.michaelobele.statusvault.core

/**
 * A failure the bridge can name. The code is the contract; the message is for logs only.
 * The UI owns every user-facing sentence.
 */
class VaultException(
    val code: String,
    message: String? = null,
    cause: Throwable? = null
) : Exception(message ?: code, cause)

object ErrorCodes {
    const val FOLDER_NOT_GRANTED = "FOLDER_NOT_GRANTED"
    const val FOLDER_INVALID = "FOLDER_INVALID"
    const val SAVE_FOLDER_CONFLICT = "SAVE_FOLDER_CONFLICT"
    const val PERMISSION_DENIED = "PERMISSION_DENIED"
    const val FILE_GONE = "FILE_GONE"
    const val UNSUPPORTED_MEDIA = "UNSUPPORTED_MEDIA"
    const val STORAGE_FULL = "STORAGE_FULL"
    const val JOB_CANCELLED = "JOB_CANCELLED"
    const val INTERNAL = "INTERNAL"
}
