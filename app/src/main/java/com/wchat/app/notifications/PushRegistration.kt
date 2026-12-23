package com.wchat.app.notifications

import android.content.Context
import android.util.Log
import com.wchat.app.BuildConfig
import com.wchat.app.data.messaging.ChatRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.tasks.await

object PushTokenStore {
    private const val PREFS = "wchat_push"
    private const val TOKEN_KEY = "fcm_token"

    fun save(context: Context, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(TOKEN_KEY, token).apply()
    }

    fun get(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TOKEN_KEY, null)

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(TOKEN_KEY).apply()
    }
}

object PushRegistration {
    private const val TAG = "WChatPush"

    suspend fun sync(context: Context, supabase: SupabaseClient) {
        if (!BuildConfig.FIREBASE_CONFIGURED || FirebaseApp.getApps(context).isEmpty()) return
        try {
            val token = FirebaseMessaging.getInstance().token.await()
            if (token.isBlank()) return
            PushTokenStore.save(context, token)
            ChatRepository(supabase).registerPushToken(token)
        } catch (exception: Exception) {
            Log.w(TAG, "Unable to register this device for push notifications.", exception)
        }
    }

    suspend fun unregister(context: Context, supabase: SupabaseClient) {
        val token = PushTokenStore.get(context) ?: return
        try {
            ChatRepository(supabase).unregisterPushToken(token)
            PushTokenStore.clear(context)
        } catch (exception: Exception) {
            Log.w(TAG, "Unable to unregister this device token before sign-out.", exception)
        }
    }
}
