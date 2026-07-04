package com.otpforwarder.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.otpforwarder.mail.SmtpConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    private lateinit var store: SettingsStore

    @Before fun setUp() {
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("test-settings", Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        store = SettingsStore(prefs)
    }

    @Test fun unconfigured_by_default() {
        assertFalse(store.isConfigured())
        assertNull(store.loadSmtp())
    }

    @Test fun round_trips_smtp_config() {
        val config = SmtpConfig("smtp.example.com", 587, "user@example.com", "s3cret", "user@example.com", useStartTls = true, useSsl = false)
        store.saveSmtp(config)
        store.recipient = "me@example.com"
        assertTrue(store.isConfigured())
        assertEquals(config, store.loadSmtp())
        assertEquals("me@example.com", store.recipient)
    }

    @Test fun keywords_default_then_editable() {
        assertTrue(store.keywords.contains("otp"))
        store.keywords = listOf("otp", "code", "mybank")
        assertEquals(listOf("otp", "code", "mybank"), store.keywords)
    }
}
