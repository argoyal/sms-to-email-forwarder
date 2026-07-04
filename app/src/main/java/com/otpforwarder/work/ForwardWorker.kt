package com.otpforwarder.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.mail.EmailBuilder
import com.otpforwarder.mail.EmailContent
import com.otpforwarder.mail.SmtpSender
import com.otpforwarder.settings.SettingsStore

interface MailSender {
    fun send(to: String, content: EmailContent)
}

class ForwardWorker(
    appContext: Context,
    params: WorkerParameters,
    private val senderFactory: (Context) -> MailSender = { ctx ->
        val config = SettingsStore.create(ctx).loadSmtp()!!
        val real = SmtpSender(config)
        object : MailSender {
            override fun send(to: String, content: EmailContent) = real.send(to, content)
        }
    },
) : CoroutineWorker(appContext, params) {

    private val repo = MessageRepository(AppDatabase.get(appContext).messageDao())
    private val settings = SettingsStore.create(appContext)

    override suspend fun doWork(): Result {
        if (!settings.isConfigured()) return Result.success()
        val recipient = settings.recipient
        val sender = senderFactory(applicationContext)
        var anyFailed = false
        for (message in repo.pending()) {
            try {
                val content = EmailBuilder.build(message.sender, message.body, message.timestamp)
                sender.send(recipient, content)
                repo.markSent(message.id)
            } catch (e: Exception) {
                repo.markFailed(message.id, e.message ?: e.javaClass.simpleName)
                anyFailed = true
            }
        }
        return if (anyFailed) Result.retry() else Result.success()
    }
}
