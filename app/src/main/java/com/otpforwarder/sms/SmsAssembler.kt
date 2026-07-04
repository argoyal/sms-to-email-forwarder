package com.otpforwarder.sms

object SmsAssembler {
    fun assemble(parts: List<String>): String = parts.joinToString(separator = "")
}
