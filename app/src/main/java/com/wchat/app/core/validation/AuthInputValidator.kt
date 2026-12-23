package com.wchat.app.core.validation

object AuthInputValidator {
    private val emailPattern =
        Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun emailError(email: String): String? =
        if (emailPattern.matches(email.trim())) null else "Enter a valid email address."

    fun passwordError(password: String): String? =
        if (password.length >= 8) null else "Password must contain at least 8 characters."
}
