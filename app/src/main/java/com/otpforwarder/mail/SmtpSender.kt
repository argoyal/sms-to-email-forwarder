package com.otpforwarder.mail

import java.util.Properties
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

class SmtpSender(private val config: SmtpConfig) {

    fun send(to: String, content: EmailContent) {
        val props = Properties().apply {
            put("mail.smtp.host", config.host)
            put("mail.smtp.port", config.port.toString())
            put("mail.smtp.auth", "true")
            if (config.useStartTls) put("mail.smtp.starttls.enable", "true")
            if (config.useSsl) put("mail.smtp.ssl.enable", "true")
        }
        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication() =
                PasswordAuthentication(config.username, config.password)
        })
        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(config.fromAddress))
            addRecipient(Message.RecipientType.TO, InternetAddress(to))
            subject = content.subject
            setText(content.body)
        }
        Transport.send(message)
    }
}
