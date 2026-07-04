package com.otpforwarder.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForwarderNotificationTest {
    @Test fun status_text_running_no_pending() {
        assertEquals(
            "Running — all OTPs forwarded",
            ForwarderNotification.statusText(pending = 0, batteryExempt = true),
        )
    }

    @Test fun status_text_shows_pending_count() {
        assertEquals(
            "Running — 3 pending",
            ForwarderNotification.statusText(pending = 3, batteryExempt = true),
        )
    }

    @Test fun status_text_warns_when_not_battery_exempt() {
        assertTrue(
            ForwarderNotification.statusText(pending = 0, batteryExempt = false)
                .contains("battery optimization"),
        )
    }
}
