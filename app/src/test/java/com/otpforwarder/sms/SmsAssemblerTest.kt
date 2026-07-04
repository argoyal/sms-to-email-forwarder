package com.otpforwarder.sms

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsAssemblerTest {
    @Test fun joins_multipart_bodies_in_order() {
        assertEquals(
            "Your one-time password is 483920 please do not share it",
            SmsAssembler.assemble(
                listOf("Your one-time password is 483920 ", "please do not share it"),
            ),
        )
    }

    @Test fun single_part_returned_unchanged() {
        assertEquals("Code 1234", SmsAssembler.assemble(listOf("Code 1234")))
    }

    @Test fun empty_list_yields_empty_string() {
        assertEquals("", SmsAssembler.assemble(emptyList()))
    }
}
