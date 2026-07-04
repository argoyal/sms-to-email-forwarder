package com.otpforwarder.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat

object ForwarderNotification {
    const val CHANNEL_ID = "forwarder_status"
    const val NOTIFICATION_ID = 1

    fun statusText(pending: Int, batteryExempt: Boolean): String {
        val base = when {
            pending > 0 -> "Running — $pending pending"
            else -> "Running — all OTPs forwarded"
        }
        return if (batteryExempt) base else "$base (enable: battery optimization off)"
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Forwarder status",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Shows whether OTP forwarding is running" }
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    fun build(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("OTP Forwarder")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
}
