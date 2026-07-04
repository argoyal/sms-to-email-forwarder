package com.otpforwarder.sms

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.data.MessageStatus
import com.otpforwarder.settings.SecurePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SmsReceiverTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val repo = MessageRepository(AppDatabase.get(context).messageDao())

    @Before fun setUp() {
        SecurePrefs.factory = { it.getSharedPreferences("test-settings", Context.MODE_PRIVATE) }
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        // Production DB disallows main-thread queries; clear off the main thread.
        runBlocking(Dispatchers.IO) { AppDatabase.get(context).clearAllTables() }
    }

    @After fun tearDown() {
        SecurePrefs.reset()
    }

    @Test fun otp_message_recorded_as_pending() = runBlocking {
        SmsReceiver.handle(context, "HDFC", listOf("Your OTP is ", "4821"), 1000L)
        val all = repo.pending()
        assertEquals(1, all.size)
        assertEquals("Your OTP is 4821", all.first().body)
        assertEquals(MessageStatus.PENDING, all.first().status)
    }

    @Test fun non_otp_message_recorded_as_ignored_not_pending() = runBlocking {
        SmsReceiver.handle(context, "Friend", listOf("lunch at noon?"), 2000L)
        assertEquals(0, repo.pending().size)
    }
}
