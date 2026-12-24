package com.wchat.app.data.auth

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.Google

class AuthRepository(private val client: SupabaseClient) {
    suspend fun signIn(email: String, password: String) {
        client.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
    }

    suspend fun signInWithGoogle() {
        client.auth.signInWith(Google)
    }

    suspend fun signUp(email: String, password: String) {
        client.auth.signUpWith(Email, redirectUrl = AUTH_REDIRECT_URL) {
            this.email = email
            this.password = password
        }
    }

    companion object {
        const val AUTH_REDIRECT_URL = "wchat://auth-callback"
    }

    suspend fun signOut() {
        client.auth.signOut()
    }
}
