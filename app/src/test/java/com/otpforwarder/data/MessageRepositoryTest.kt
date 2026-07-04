package com.otpforwarder.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MessageRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: MessageRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        repo = MessageRepository(db.messageDao())
    }

    @After fun tearDown() = db.close()

    @Test fun records_new_message_as_pending() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        assertTrue(id > 0)
        val pending = repo.pending()
        assertEquals(1, pending.size)
        assertEquals("OTP 4821", pending.first().body)
    }

    @Test fun duplicate_same_sender_body_timestamp_is_rejected() = runTest {
        repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        val dupId = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        assertEquals(-1L, dupId)
        assertEquals(1, repo.pending().size)
    }

    @Test fun mark_sent_removes_from_pending() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        repo.markSent(id)
        assertTrue(repo.pending().isEmpty())
    }

    @Test fun mark_failed_keeps_pending_and_records_error() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        repo.markFailed(id, "auth failed")
        val pending = repo.pending()
        assertEquals(1, pending.size)
        assertEquals("auth failed", pending.first().lastError)
        assertEquals(1, pending.first().attemptCount)
    }
}
