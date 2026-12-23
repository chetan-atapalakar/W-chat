package com.wchat.app.core.validation

import org.junit.Assert.assertEquals
import org.junit.Test

class AuthInputValidatorTest {
    @Test
    fun acceptsValidEmail() {
        assertEquals(null, AuthInputValidator.emailError("person@example.com"))
    }

    @Test
    fun rejectsInvalidEmail() {
        assertEquals("Enter a valid email address.", AuthInputValidator.emailError("not-an-email"))
    }

    @Test
    fun enforcesMinimumPasswordLength() {
        assertEquals(null, AuthInputValidator.passwordError("correct-horse"))
        assertEquals(
            "Password must contain at least 8 characters.",
            AuthInputValidator.passwordError("short")
        )
    }
}
