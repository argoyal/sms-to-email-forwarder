package com.otpforwarder.otp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtpClassifierTest {
    private val classifier = OtpClassifier(OtpClassifier.DEFAULT_KEYWORDS)

    @Test fun matches_on_otp_keyword() {
        assertTrue(classifier.isOtp("Your OTP is 4821"))
    }

    @Test fun matches_on_keyword_case_insensitive() {
        assertTrue(classifier.isOtp("Your one-time password: hello"))
        assertTrue(classifier.isOtp("Please enter your PASSCODE now"))
    }

    @Test fun matches_on_standalone_4_to_8_digit_code() {
        assertTrue(classifier.isOtp("483920 is your login code"))
        assertTrue(classifier.isOtp("Use 1234 now"))
        assertTrue(classifier.isOtp("Code 12345678"))
        assertTrue(classifier.isOtp("Your access token is 739104"))
    }

    @Test fun ignores_plain_text_without_code_or_keyword() {
        assertFalse(classifier.isOtp("Hey, are we still on for lunch?"))
    }

    @Test fun ignores_long_digit_runs_like_phone_numbers() {
        assertFalse(classifier.isOtp("Call me at 9876543210"))
    }

    @Test fun ignores_short_2_or_3_digit_numbers() {
        assertFalse(classifier.isOtp("I have 25 apples and 7 pears"))
    }

    @Test fun keyword_still_matches_even_with_long_number() {
        assertTrue(classifier.isOtp("Your verification code for order 9876543210 follows"))
    }
}
