package com.otpforwarder.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailBuilderTest {
    // 2026-07-04 12:30:00 UTC
    private val ts = 1783168200000L

    @Test fun subject_names_the_sender() {
        val content = EmailBuilder.build("VM-HDFCBK", "OTP 4821", ts)
        assertEquals("OTP from VM-HDFCBK", content.subject)
    }

    @Test fun body_contains_sender_utc_time_and_full_text() {
        val content = EmailBuilder.build("VM-HDFCBK", "Your OTP is 4821", ts)
        assertTrue(content.body.contains("Sender: VM-HDFCBK"))
        assertTrue(content.body.contains("Received: 2026-07-04 12:30:00 UTC"))
        assertTrue(content.body.contains("Your OTP is 4821"))
    }
}
