package com.otpforwarder.otp

class OtpClassifier(private val keywords: List<String>) {

    // Standalone run of 4-8 digits not adjacent to other digits.
    private val codeRegex = Regex("""(?<!\d)\d{4,8}(?!\d)""")

    fun isOtp(body: String): Boolean {
        val lower = body.lowercase()
        if (keywords.any { lower.contains(it.lowercase()) }) return true
        return codeRegex.containsMatchIn(body)
    }

    companion object {
        val DEFAULT_KEYWORDS: List<String> = listOf(
            "otp", "one-time password", "one time password", "verification code",
            "verify", "passcode", "security code", "code", "pin", "2fa",
            "authentication code",
        )
    }
}
