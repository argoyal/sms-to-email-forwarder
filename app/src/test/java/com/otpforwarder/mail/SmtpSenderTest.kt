package com.otpforwarder.mail

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmtpSenderTest {
    private lateinit var greenMail: GreenMail

    @Before fun setUp() {
        greenMail = GreenMail(ServerSetup(3025, "127.0.0.1", ServerSetup.PROTOCOL_SMTP))
        greenMail.start()
        greenMail.setUser("user@example.com", "user@example.com", "s3cret")
    }

    @After fun tearDown() = greenMail.stop()

    private fun config(pass: String) = SmtpConfig(
        host = "127.0.0.1", port = 3025,
        username = "user@example.com", password = pass,
        fromAddress = "user@example.com",
        useStartTls = false, useSsl = false,
    )

    @Test fun sends_email_received_by_server() {
        SmtpSender(config("s3cret")).send(
            to = "me@example.com",
            content = EmailContent("OTP from HDFC", "Your OTP is 4821"),
        )
        val received = greenMail.receivedMessages
        assertEquals(1, received.size)
        assertEquals("OTP from HDFC", received[0].subject)
        assertTrue(received[0].content.toString().contains("Your OTP is 4821"))
    }

    @Test fun throws_on_bad_credentials() {
        assertThrows(Exception::class.java) {
            SmtpSender(config("wrong")).send(
                to = "me@example.com",
                content = EmailContent("OTP from HDFC", "Your OTP is 4821"),
            )
        }
    }
}
