package com.otpforwarder.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.otp.OtpClassifier

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "otp-forwarder-secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    var recipient: String
        get() = prefs.getString(KEY_RECIPIENT, "") ?: ""
        set(value) { prefs.edit().putString(KEY_RECIPIENT, value).apply() }

    var keywords: List<String>
        get() = prefs.getString(KEY_KEYWORDS, null)
            ?.split(SEP)?.filter { it.isNotBlank() }
            ?: OtpClassifier.DEFAULT_KEYWORDS
        set(value) { prefs.edit().putString(KEY_KEYWORDS, value.joinToString(SEP)).apply() }

    fun saveSmtp(config: SmtpConfig) {
        prefs.edit()
            .putString(KEY_HOST, config.host)
            .putInt(KEY_PORT, config.port)
            .putString(KEY_USER, config.username)
            .putString(KEY_PASS, config.password)
            .putString(KEY_FROM, config.fromAddress)
            .putBoolean(KEY_STARTTLS, config.useStartTls)
            .putBoolean(KEY_SSL, config.useSsl)
            .apply()
    }

    fun loadSmtp(): SmtpConfig? {
        val host = prefs.getString(KEY_HOST, null) ?: return null
        return SmtpConfig(
            host = host,
            port = prefs.getInt(KEY_PORT, 587),
            username = prefs.getString(KEY_USER, "") ?: "",
            password = prefs.getString(KEY_PASS, "") ?: "",
            fromAddress = prefs.getString(KEY_FROM, "") ?: "",
            useStartTls = prefs.getBoolean(KEY_STARTTLS, true),
            useSsl = prefs.getBoolean(KEY_SSL, false),
        )
    }

    fun isConfigured(): Boolean = loadSmtp() != null && recipient.isNotBlank()

    private companion object {
        const val SEP = ""
        const val KEY_RECIPIENT = "recipient"
        const val KEY_KEYWORDS = "keywords"
        const val KEY_HOST = "smtp_host"
        const val KEY_PORT = "smtp_port"
        const val KEY_USER = "smtp_user"
        const val KEY_PASS = "smtp_pass"
        const val KEY_FROM = "smtp_from"
        const val KEY_STARTTLS = "smtp_starttls"
        const val KEY_SSL = "smtp_ssl"
    }
}
