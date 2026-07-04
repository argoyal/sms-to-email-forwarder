package com.otpforwarder.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.data.MessageStatus
import com.otpforwarder.otp.OtpClassifier
import com.otpforwarder.service.ForwarderService
import com.otpforwarder.settings.SettingsStore
import com.otpforwarder.work.ForwardScheduler
import kotlinx.coroutines.runBlocking

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return
        val sender = messages.first().originatingAddress ?: "Unknown"
        val parts = messages.map { it.messageBody ?: "" }
        val timestamp = messages.first().timestampMillis
        val pending = goAsync()
        val appContext = context.applicationContext
        Thread {
            try {
                handle(appContext, sender, parts, timestamp)
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        fun handle(context: Context, sender: String, parts: List<String>, timestamp: Long) {
            val body = SmsAssembler.assemble(parts)
            val settings = SettingsStore.create(context)
            val classifier = OtpClassifier(settings.keywords)
            val repo = MessageRepository(AppDatabase.get(context).messageDao())
            val isOtp = classifier.isOtp(body)
            runBlocking {
                repo.recordIfNew(
                    sender, body, timestamp,
                    if (isOtp) MessageStatus.PENDING else MessageStatus.IGNORED,
                )
            }
            if (isOtp) {
                ForwardScheduler.enqueue(context)
                runCatching { ForwarderService.start(context) }
            }
        }
    }
}
