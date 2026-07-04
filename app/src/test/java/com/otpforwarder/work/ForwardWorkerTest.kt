package com.otpforwarder.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.otpforwarder.data.AppDatabase
import com.otpforwarder.data.Message
import com.otpforwarder.data.MessageRepository
import com.otpforwarder.data.MessageStatus
import com.otpforwarder.mail.EmailContent
import com.otpforwarder.mail.SmtpConfig
import com.otpforwarder.settings.SecurePrefs
import com.otpforwarder.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForwardWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var repo: MessageRepository

    @Before fun setUp() {
        SecurePrefs.factory = { it.getSharedPreferences("test-settings", Context.MODE_PRIVATE) }
        // Production DB disallows main-thread queries; clear off the main thread.
        runBlocking(Dispatchers.IO) { AppDatabase.get(context).clearAllTables() }
        repo = MessageRepository(AppDatabase.get(context).messageDao())
        SettingsStore.create(context).apply {
            saveSmtp(SmtpConfig("h", 587, "u", "p", "u@x.com", true, false))
            recipient = "me@example.com"
        }
    }

    @After fun tearDown() {
        SecurePrefs.reset()
    }

    @Test fun default_workerfactory_can_instantiate_worker() {
        // Reproduces production: WorkManager creates workers with its DEFAULT factory,
        // which reflects the (Context, WorkerParameters) constructor. Without that 2-arg
        // constructor the worker can't be instantiated and jobs never run (rows stuck
        // PENDING). build() here uses the default factory — no custom factory injected.
        val worker = TestListenableWorkerBuilder<ForwardWorker>(context).build()
        assertNotNull(worker)
    }

    private fun worker(sendResult: () -> Unit): ForwardWorker =
        TestListenableWorkerBuilder<ForwardWorker>(context)
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(
                    appContext: android.content.Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters,
                ): ListenableWorker = ForwardWorker(
                    appContext, workerParameters,
                    senderFactory = { _ ->
                        object : MailSender {
                            override fun send(to: String, content: EmailContent) = sendResult()
                        }
                    },
                )
            })
            .build()

    @Test fun sends_pending_and_marks_sent() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        val result = worker { /* success */ }.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(MessageStatus.SENT, repo.observeAllOnce().first { it.id == id }.status)
    }

    @Test fun retries_when_send_fails() = runTest {
        val id = repo.recordIfNew("HDFC", "OTP 4821", 1000L, MessageStatus.PENDING)
        val result = worker { throw RuntimeException("smtp down") }.doWork()
        assertEquals(ListenableWorker.Result.retry(), result)
        val row = repo.observeAllOnce().first { it.id == id }
        assertEquals(MessageStatus.FAILED, row.status)
        assertEquals(1, row.attemptCount)
    }
}

suspend fun MessageRepository.observeAllOnce(): List<Message> =
    observeAll().first()
