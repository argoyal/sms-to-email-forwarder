package com.otpforwarder

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun toolchain_runs_jvm_tests() {
        assertEquals(4, 2 + 2)
    }
}
