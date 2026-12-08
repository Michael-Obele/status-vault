package com.michaelobele.statusvault.work

import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters

/** Runs the shared scan off the main thread; WorkManager owns the process lifetime. */
class ScanWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        ScanEngine(applicationContext).scan()
        Result.success()
    } catch (error: Exception) {
        Log.w(TAG, "Scan failed; asking WorkManager to retry", error)
        Result.retry()
    }

    private companion object {
        const val TAG = "ScanWorker"
    }
}
