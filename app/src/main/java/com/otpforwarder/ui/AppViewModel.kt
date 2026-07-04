package com.otpforwarder.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.Message
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.mail.EmailBuilder
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.mail.SmtpSender
import com.otpforwarder.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = SettingsStore.create(app)
    private val repo = MessageRepository(AppDatabase.get(app).messageDao())

    val history: Flow<List<Message>> = repo.observeAll()

    fun currentSmtp(): SmtpConfig? = settings.loadSmtp()
    fun currentRecipient(): String = settings.recipient
    fun currentKeywords(): List<String> = settings.keywords

    fun saveSmtp(config: SmtpConfig, recipient: String) {
        settings.saveSmtp(config)
        settings.recipient = recipient
    }

    fun saveKeywords(keywords: List<String>) { settings.keywords = keywords }

    fun sendTestEmail(onResult: (Boolean, String?) -> Unit) {
        val config = settings.loadSmtp()
        val recipient = settings.recipient
        if (config == null || recipient.isBlank()) {
            onResult(false, "SMTP not configured"); return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    SmtpSender(config).send(
                        recipient,
                        EmailBuilder.build("OTP Forwarder", "Test email — configuration works.", System.currentTimeMillis()),
                    )
                }
            }
            onResult(result.isSuccess, result.exceptionOrNull()?.message)
        }
    }
}
