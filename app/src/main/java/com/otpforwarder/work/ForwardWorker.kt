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
    private val senderFactory: (Context) -> MailSender,
) : CoroutineWorker(appContext, params) {

    // WorkManager's default WorkerFactory instantiates workers by reflection using
    // the (Context, WorkerParameters) constructor. A Kotlin default argument does NOT
    // expose that 2-arg constructor, so in production WorkManager could not create the
    // worker and jobs never ran (messages stuck at PENDING). This secondary constructor
    // provides the signature WorkManager needs; tests use the 3-arg form to inject a fake.
    constructor(appContext: Context, params: WorkerParameters) :
        this(appContext, params, DEFAULT_SENDER_FACTORY)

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

    companion object {
        private val DEFAULT_SENDER_FACTORY: (Context) -> MailSender = { ctx ->
            val config = SettingsStore.create(ctx).loadSmtp()!!
            val real = SmtpSender(config)
            object : MailSender {
                override fun send(to: String, content: EmailContent) = real.send(to, content)
            }
        }
    }
}
