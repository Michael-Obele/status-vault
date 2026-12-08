package com.michaelobele.statusvault.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.michaelobele.statusvault.MainActivity
import com.michaelobele.statusvault.R

/** One channel, one grouped private notification, no file names and no thumbnails. */
class NotificationPublisher(private val context: Context) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "New statuses", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Alerts when new status files appear"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    /** Returns false when the notification could not be posted (permission denied). */
    fun post(count: Int, whatsapp: Boolean, business: Boolean): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        ensureChannel()
        val body = when {
            whatsapp && business -> "From WhatsApp and WhatsApp Business"
            business -> "From WhatsApp Business"
            else -> "From WhatsApp"
        }
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("statussaver://statuses?new=1"),
            context,
            MainActivity::class.java
        ).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_status)
            .setContentTitle("New statuses")
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_status)
            .setContentTitle("$count new status${if (count == 1) "" else "es"}")
            .setContentText(body)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }

    companion object {
        const val CHANNEL_ID = "new_statuses"
        const val NOTIFICATION_ID = 1001
        private const val REQUEST_CODE = 1001
    }
}
