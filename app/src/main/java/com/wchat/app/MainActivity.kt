package com.wchat.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wchat.app.core.config.SupabaseClientProvider
import com.wchat.app.data.auth.AuthRepository
import com.wchat.app.notifications.PushRegistration
import com.wchat.app.notifications.WChatFirebaseMessagingService
import com.wchat.app.presentation.auth.AuthScreen
import com.wchat.app.presentation.home.HomeScreen
import com.wchat.app.presentation.setup.SetupRequiredScreen
import com.wchat.app.ui.theme.WChatTheme
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val supabase by lazy { SupabaseClientProvider.create() }
    private var pendingNotificationConversationId by mutableStateOf<String?>(null)
    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supabase.handleDeeplinks(intent)
        pendingNotificationConversationId =
            intent?.getStringExtra(WChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)
        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }

        setContent {
            WChatTheme {
                if (BuildConfig.SUPABASE_CONFIGURED) {
                    WChatRoot(
                        supabase = supabase,
                        notificationConversationId = pendingNotificationConversationId,
                        onNotificationConversationOpened = {
                            pendingNotificationConversationId = null
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                } else {
                    SetupRequiredScreen()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        supabase.handleDeeplinks(intent)
        pendingNotificationConversationId =
            intent.getStringExtra(WChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)
    }
}

@Composable
private fun WChatRoot(
    supabase: SupabaseClient,
    notificationConversationId: String?,
    onNotificationConversationOpened: () -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val authRepository = remember(supabase) { AuthRepository(supabase) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var sessionStatus by remember {
        mutableStateOf<SessionStatus>(SessionStatus.Initializing)
    }

    val authenticatedUserId = if (sessionStatus is SessionStatus.Authenticated) {
        supabase.auth.currentSessionOrNull()?.user?.id
    } else {
        null
    }

    LaunchedEffect(supabase) {
        supabase.auth.sessionStatus.collect { status -> sessionStatus = status }
    }

    LaunchedEffect(authenticatedUserId) {
        if (authenticatedUserId != null) {
            PushRegistration.sync(context, supabase)

            if (
                BuildConfig.FIREBASE_CONFIGURED &&
                Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                val preferences = context.getSharedPreferences("wchat_push", Context.MODE_PRIVATE)
                if (!preferences.getBoolean("notification_permission_requested", false)) {
                    preferences.edit().putBoolean("notification_permission_requested", true).apply()
                    onRequestNotificationPermission()
                }
            }
        }
    }

    when (val status = sessionStatus) {
        SessionStatus.Initializing -> SessionLoadingScreen()
        is SessionStatus.Authenticated -> {
            val userId = authenticatedUserId
            if (userId != null) {
                HomeScreen(
                    supabase = supabase,
                    currentUserId = userId,
                    notificationConversationId = notificationConversationId,
                    onNotificationConversationOpened = onNotificationConversationOpened,
                    onSignOut = {
                        scope.launch {
                            PushRegistration.unregister(context, supabase)
                            runCatching { authRepository.signOut() }
                        }
                    }
                )
            } else {
                SessionLoadingScreen()
            }
        }
        is SessionStatus.NotAuthenticated -> AuthScreen(repository = authRepository)
        is SessionStatus.RefreshFailure -> AuthScreen(
            repository = authRepository,
            initialNotice = "Your session could not be refreshed. Please sign in again."
        )
    }
}

@Composable
private fun SessionLoadingScreen() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator()
                Text("Restoring your session…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
