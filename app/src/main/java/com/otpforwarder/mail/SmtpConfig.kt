package com.otpforwarder.mail

data class SmtpConfig(
    val host: String,
    val port: Int,
    val username: String,
    val password: String,
    val fromAddress: String,
    val useStartTls: Boolean,
    val useSsl: Boolean,
)
