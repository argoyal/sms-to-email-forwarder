package com.otpforwarder.mail

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class EmailContent(val subject: String, val body: String)

object EmailBuilder {
    fun build(sender: String, body: String, timestampMillis: Long): EmailContent {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val received = format.format(Date(timestampMillis))
        val text = buildString {
            appendLine("Sender: $sender")
            appendLine("Received: $received")
            appendLine()
            append(body)
        }
        return EmailContent(subject = "OTP from $sender", body = text)
    }
}
