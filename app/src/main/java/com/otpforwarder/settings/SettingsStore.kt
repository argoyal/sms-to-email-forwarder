package com.otpforwarder.settings

import android.content.Context
import android.content.SharedPreferences
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.otp.OtpClassifier

class SettingsStore(private val prefs: SharedPreferences) {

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

    companion object {
        // NOTE: raw 0x01 (SOH) control character, preserved from the original implementation.
        const val SEP = ""
        private const val KEY_RECIPIENT = "recipient"
        private const val KEY_KEYWORDS = "keywords"
        private const val KEY_HOST = "smtp_host"
        private const val KEY_PORT = "smtp_port"
        private const val KEY_USER = "smtp_user"
        private const val KEY_PASS = "smtp_pass"
        private const val KEY_FROM = "smtp_from"
        private const val KEY_STARTTLS = "smtp_starttls"
        private const val KEY_SSL = "smtp_ssl"

        fun create(context: Context): SettingsStore = SettingsStore(SecurePrefs.of(context))
    }
}
