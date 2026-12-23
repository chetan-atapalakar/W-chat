package com.wchat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import com.wchat.app.core.config.SupabaseClientProvider
import com.wchat.app.data.auth.AuthRepository
import com.wchat.app.presentation.auth.AuthScreen
import com.wchat.app.presentation.home.HomeScreen
import com.wchat.app.presentation.setup.SetupRequiredScreen
import com.wchat.app.ui.theme.WChatTheme
import io.github.jan.supabase.auth.auth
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
    val repository = remember(supabase) { AuthRepository(supabase) }
    val scope = rememberCoroutineScope()
    var authenticated by remember {
        mutableStateOf(supabase.auth.currentSessionOrNull() != null)
    }
    if (authenticated) {
        HomeScreen(onSignOut = {
            scope.launch {
                runCatching { repository.signOut() }
                authenticated = false
            }
        })
    } else {
        AuthScreen(repository = repository, onAuthenticated = { authenticated = true })
    }
}
