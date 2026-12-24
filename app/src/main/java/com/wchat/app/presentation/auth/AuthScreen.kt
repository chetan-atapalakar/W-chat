package com.wchat.app.presentation.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wchat.app.core.validation.AuthInputValidator
import com.wchat.app.data.auth.AuthRepository
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
    repository: AuthRepository,
    initialNotice: String? = null
) {
    var signUpMode by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember(initialNotice) { mutableStateOf(initialNotice) }
    val scope = rememberCoroutineScope()

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 36.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Text("W", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(8.dp))
            Text("W Chat", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (signUpMode) "Create your account." else "Your conversations start here.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            OutlinedButton(
                modifier = Modifier.fillMaxWidth().height(54.dp),
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        notice = null
                        try {
                            repository.signInWithGoogle()
                        } catch (exception: Exception) {
                            error = exception.message
                                ?.takeIf { it.isNotBlank() }
                                ?: "Google sign-in could not be started. Check that Google is enabled in Supabase."
                        } finally {
                            busy = false
                        }
                    }
                }
            ) {
                Text("G", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Text("Continue with Google", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "OR CONTINUE WITH EMAIL",
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            OutlinedTextField(
                value = email,
                onValueChange = { email = it; error = null; notice = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Email") },
                singleLine = true,
                enabled = !busy
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; error = null; notice = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                enabled = !busy
            )
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            notice?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(22.dp))
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = {
                    val validation = AuthInputValidator.emailError(email)
                        ?: AuthInputValidator.passwordError(password)
                    if (validation != null) {
                        error = validation
                    } else {
                        scope.launch {
                            busy = true
                            error = null
                            notice = null
                            try {
                                if (signUpMode) {
                                    repository.signUp(email.trim(), password)
                                    notice = "Account created. Check your email if confirmation is enabled."
                                    signUpMode = false
                                } else {
                                    repository.signIn(email.trim(), password)
                                    // Navigation is driven by Supabase sessionStatus in MainActivity.
                                }
                            } catch (exception: Exception) {
                                val details = exception.message.orEmpty()
                                val normalized = details.lowercase()
                                error = when {
                                    "over_email_send_rate_limit" in normalized ||
                                        "email rate limit exceeded" in normalized ->
                                        "Supabase has reached its built-in email limit (2 emails per hour for the whole project). Please wait for the limit to reset before trying again. For regular sign-ups, configure custom SMTP in Supabase."
                                    "email_address_not_authorized" in normalized ->
                                        "Supabase's built-in email service only sends to project team members. Configure custom SMTP to send confirmation emails to other addresses."
                                    else -> details.takeIf { it.isNotBlank() }
                                        ?: "Unable to complete the request. Please try again."
                                }
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (signUpMode) "Create account" else "Sign in")
            }
            TextButton(
                enabled = !busy,
                onClick = {
                    signUpMode = !signUpMode
                    error = null
                    notice = null
                }
            ) {
                Text(if (signUpMode) "Already registered? Sign in" else "New to W Chat? Create an account")
            }
        }
    }
}
