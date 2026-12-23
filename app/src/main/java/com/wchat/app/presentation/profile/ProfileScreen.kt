package com.wchat.app.presentation.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.wchat.app.data.messaging.ChatRepository
import com.wchat.app.data.messaging.ProfileResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val MAX_AVATAR_BYTES = 5 * 1024 * 1024

@Composable
fun ProfileScreen(
    repository: ChatRepository,
    currentUserId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<ProfileResult?>(null) }
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var about by remember { mutableStateOf("") }
    var avatarUrl by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    fun applyProfile(value: ProfileResult) {
        profile = value
        displayName = value.displayName
        username = value.username
        about = value.about
        avatarUrl = repository.publicAvatarUrl(value.avatarPath)
    }

    LaunchedEffect(repository, currentUserId) {
        loading = true
        try {
            applyProfile(repository.loadMyProfile())
        } catch (exception: Exception) {
            error = exception.message ?: "Unable to load your profile."
        } finally {
            loading = false
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                uploading = true
                error = null
                notice = null
                try {
                    val mimeType = context.contentResolver.getType(uri)
                        ?: throw IllegalStateException("The selected file type could not be identified.")
                    val imageBytes = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Unable to open the selected image.")
                        input.use { stream ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8 * 1024)
                            var total = 0
                            while (true) {
                                val count = stream.read(buffer)
                                if (count < 0) break
                                total += count
                                require(total <= MAX_AVATAR_BYTES) {
                                    "Choose an image up to 5 MB."
                                }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        }
                    }
                    require(
                        mimeType.equals("image/jpeg", true) ||
                            mimeType.equals("image/jpg", true) ||
                            mimeType.equals("image/png", true) ||
                            mimeType.equals("image/webp", true)
                    ) { "Choose a JPG, PNG or WebP image." }
                    avatarUrl = repository.uploadProfileAvatar(imageBytes, mimeType)
                    profile = repository.loadMyProfile()
                    notice = "Profile picture updated."
                } catch (exception: Exception) {
                    error = exception.message ?: "Unable to upload your profile picture."
                } finally {
                    uploading = false
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Spacer(Modifier.width(8.dp))
            Text(
                "Your profile",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        when {
            loading -> Box(
                modifier = Modifier.fillMaxWidth().height(240.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            profile == null -> {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedButton(onClick = {
                    scope.launch {
                        loading = true
                        error = null
                        try {
                            applyProfile(repository.loadMyProfile())
                        } catch (exception: Exception) {
                            error = exception.message ?: "Unable to load your profile."
                        } finally {
                            loading = false
                        }
                    }
                }) { Text("Try again") }
            }
            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(116.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        if (avatarUrl != null) {
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = "Profile picture",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    displayName.take(1).uppercase().ifBlank { "W" },
                                    style = MaterialTheme.typography.headlineLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        enabled = !uploading && !saving,
                        onClick = { imagePicker.launch("image/*") }
                    ) {
                        if (uploading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (uploading) "Uploading…" else "Change profile picture")
                    }
                    Text(
                        "JPG, PNG or WebP · up to 5 MB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it.take(40); notice = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Display name") },
                    singleLine = true,
                    enabled = !saving && !uploading
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.take(24).lowercase(); notice = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Username") },
                    prefix = { Text("@") },
                    supportingText = { Text("3–24 characters: a–z, 0–9 and underscore") },
                    singleLine = true,
                    enabled = !saving && !uploading
                )
                OutlinedTextField(
                    value = about,
                    onValueChange = { about = it.take(160); notice = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("About") },
                    supportingText = { Text("${about.length}/160") },
                    minLines = 3,
                    maxLines = 4,
                    enabled = !saving && !uploading
                )

                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving && !uploading,
                    onClick = {
                        scope.launch {
                            saving = true
                            error = null
                            notice = null
                            try {
                                repository.updateMyProfile(displayName, username, about)
                                applyProfile(repository.loadMyProfile())
                                notice = "Profile saved."
                            } catch (exception: Exception) {
                                error = exception.message ?: "Unable to save your profile."
                            } finally {
                                saving = false
                            }
                        }
                    }
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (saving) "Saving…" else "Save changes")
                }
            }
        }
    }
}
