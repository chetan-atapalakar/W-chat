package com.wchat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.unit.dp
import com.wchat.app.core.config.SupabaseClientProvider
import com.wchat.app.data.auth.AuthRepository
import com.wchat.app.presentation.auth.AuthScreen
import com.wchat.app.presentation.home.HomeScreen
import com.wchat.app.presentation.setup.SetupRequiredScreen
import com.wchat.app.ui.theme.WChatTheme
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WChatTheme {
                if (BuildConfig.SUPABASE_CONFIGURED) WChatRoot() else SetupRequiredScreen()
            }
        }
    }
}

@Composable
private fun WChatRoot() {
    val supabase = remember { SupabaseClientProvider.create() }
    val authRepository = remember(supabase) { AuthRepository(supabase) }
    val scope = rememberCoroutineScope()
    var sessionStatus by remember {
        mutableStateOf<SessionStatus>(SessionStatus.Initializing)
    }

    LaunchedEffect(supabase) {
        supabase.auth.sessionStatus.collect { status -> sessionStatus = status }
    }

    when (val status = sessionStatus) {
        SessionStatus.Initializing -> SessionLoadingScreen()
        is SessionStatus.Authenticated -> {
            val userId = supabase.auth.currentSessionOrNull()?.user?.id
            if (userId != null) {
                HomeScreen(
                    supabase = supabase,
                    currentUserId = userId,
                    onSignOut = {
                        scope.launch { runCatching { authRepository.signOut() } }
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
