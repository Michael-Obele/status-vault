package com.michaelobele.statusvault.core

import java.io.InputStream
import java.io.OutputStream

private const val BUFFER_SIZE = 64 * 1024

/** Copies [source] into [target] in 64 KiB chunks, checking cancellation between reads. */
fun copyStream(
    source: InputStream,
    target: OutputStream,
    isCancelled: () -> Boolean = { false }
) {
    val buffer = ByteArray(BUFFER_SIZE)
    while (true) {
        if (isCancelled()) throw VaultException(ErrorCodes.JOB_CANCELLED)
        val read = source.read(buffer)
        if (read < 0) break
        target.write(buffer, 0, read)
    }
    target.flush()
}
