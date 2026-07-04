package com.otpforwarder.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ForwarderService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ForwarderNotification.ensureChannel(this)

        // Call startForeground synchronously and immediately with a best-effort
        // initial status (no DB read yet) to avoid the system killing the
        // service for not promptly entering the foreground state.
        val initialText = ForwarderNotification.statusText(pending = 0, batteryExempt = isBatteryExempt())
        val initialNotification = ForwarderNotification.build(applicationContext, initialText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                ForwarderNotification.NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(ForwarderNotification.NOTIFICATION_ID, initialNotification)
        }

        // Then asynchronously refresh the notification with the real pending count.
        scope.launch {
            val repo = MessageRepository(AppDatabase.get(applicationContext).messageDao())
            val pending = repo.pending().size
            val exempt = isBatteryExempt()
            val text = ForwarderNotification.statusText(pending, exempt)
            val updatedNotification = ForwarderNotification.build(applicationContext, text)
            NotificationManagerCompat.from(this@ForwarderService)
                .notify(ForwarderNotification.NOTIFICATION_ID, updatedNotification)
        }

        return START_STICKY
    }

    private fun isBatteryExempt(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, ForwarderService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ForwarderService::class.java))
        }
    }
}
