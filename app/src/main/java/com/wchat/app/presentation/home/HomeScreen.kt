package com.wchat.app.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import android.content.Context
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wchat.app.data.messaging.ChatRepository
import com.wchat.app.data.messaging.ConversationSummary
import com.wchat.app.data.messaging.MessageRecord
import com.wchat.app.data.messaging.MessageReceiptRecord
import com.wchat.app.data.messaging.MediaAttachmentPreview
import com.wchat.app.data.messaging.ProfileResult
import com.wchat.app.presentation.profile.ProfileScreen
import io.github.jan.supabase.SupabaseClient
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first

@Composable
fun HomeScreen(
    supabase: SupabaseClient,
    currentUserId: String,
    notificationConversationId: String?,
    onNotificationConversationOpened: () -> Unit,
    onSignOut: () -> Unit
) {
    val repository = remember(supabase) { ChatRepository(supabase) }
    val scope = rememberCoroutineScope()
    var conversations by remember { mutableStateOf<List<ConversationSummary>>(emptyList()) }
    var selectedConversation by remember { mutableStateOf<ConversationSummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showUserSearch by remember { mutableStateOf(false) }
    var showGroupCreation by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }

    suspend fun refreshInbox(): List<ConversationSummary> {
        refreshing = true
        error = null
        var loadedConversations: List<ConversationSummary> = emptyList()
        try {
            loadedConversations = repository.loadInbox()
            conversations = loadedConversations
        } catch (exception: Exception) {
            error = exception.message ?: "Unable to load conversations."
        } finally {
            loading = false
            refreshing = false
        }
        return loadedConversations
    }

    LaunchedEffect(repository, notificationConversationId) {
        val refreshedConversations = refreshInbox()
        val requestedConversationId = notificationConversationId
        if (requestedConversationId != null) {
            val target = refreshedConversations.firstOrNull {
                it.conversationId == requestedConversationId
            }
            if (target != null) {
                selectedConversation = target
            } else {
                error = "This notification's conversation is no longer available."
            }
            onNotificationConversationOpened()
        }
    }

    if (showProfile) {
        ProfileScreen(
            repository = repository,
            currentUserId = currentUserId,
            onBack = { showProfile = false }
        )
        return
    }

    if (selectedConversation != null) {
        ChatConversationScreen(
            repository = repository,
            conversation = selectedConversation!!,
            currentUserId = currentUserId,
            onBack = {
                selectedConversation = null
                scope.launch { refreshInbox() }
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "W Chat",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Your conversations",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { showProfile = true }) { Text("Profile") }
                TextButton(onClick = onSignOut) { Text("Sign out") }
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { showUserSearch = true },
                modifier = Modifier.weight(1f)
            ) {
                Text("New chat")
            }
            OutlinedButton(
                onClick = { showGroupCreation = true },
                modifier = Modifier.weight(1f)
            ) {
                Text("New group")
            }
        }
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton(
                onClick = { scope.launch { refreshInbox() } },
                enabled = !refreshing
            ) {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Refresh inbox")
                }
            }
        }

        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(14.dp))

        when {
            loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }

            conversations.isEmpty() -> EmptyConversationsState(
                onFindPeople = { showUserSearch = true }
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(conversations, key = { it.conversationId }) { conversation ->
                    ConversationRow(
                        conversation = conversation,
                        currentUserId = currentUserId,
                        onClick = { selectedConversation = conversation }
                    )
                }
            }
        }
    }

    if (showUserSearch) {
        UserSearchDialog(
            repository = repository,
            onDismiss = { showUserSearch = false },
            onSelectUser = { profile ->
                scope.launch {
                    error = null
                    try {
                        val conversationId = repository.createDirectConversation(profile.id)
                        conversations = repository.loadInbox()
                        selectedConversation = conversations.firstOrNull {
                            it.conversationId == conversationId
                        }
                        if (selectedConversation == null) {
                            error = "The conversation was created, but could not be loaded. Refresh and try again."
                        }
                        showUserSearch = false
                    } catch (exception: Exception) {
                        error = exception.message ?: "Unable to start this conversation."
                    }
                }
            }
        )
    }

    if (showGroupCreation) {
        GroupCreationDialog(
            repository = repository,
            onDismiss = { showGroupCreation = false },
            onCreateGroup = { title, memberIds ->
                val conversationId = repository.createGroup(title, memberIds)
                val updatedInbox = repository.loadInbox()
                conversations = updatedInbox
                val createdGroup = updatedInbox.firstOrNull {
                    it.conversationId == conversationId
                }
                if (createdGroup == null) {
                    throw IllegalStateException(
                        "The group was created, but could not be loaded. Refresh the inbox."
                    )
                }
                selectedConversation = createdGroup
                showGroupCreation = false
            }
        )
    }

}

@Composable
private fun EmptyConversationsState(onFindPeople: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "No conversations yet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Search for someone by username to start a real conversation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onFindPeople) { Text("Find people") }
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: ConversationSummary,
    currentUserId: String,
    onClick: () -> Unit
) {
    val isGroup = conversation.conversationType == "group"
    val title = if (isGroup) {
        conversation.title ?: "Group"
    } else {
        conversation.otherDisplayName ?: conversation.otherUsername ?: "Conversation"
    }
    val preview = when (conversation.lastMessageType) {
        "image" -> "Image"
        "video" -> "Video"
        else -> conversation.lastMessageBody ?: "No messages yet"
    }
    val shownPreview = if (
        conversation.lastMessageSenderId == currentUserId && conversation.lastMessageBody != null
    ) "You: $preview" else preview

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.size(50.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    title.take(1).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    conversation.lastMessageCreatedAt?.substringAfter("T")?.take(5).orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                shownPreview,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!isGroup && conversation.otherUsername != null) {
                Text(
                    "@${conversation.otherUsername}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
}

@Composable
private fun UserSearchDialog(
    repository: ChatRepository,
    onDismiss: () -> Unit,
    onSelectUser: (ProfileResult) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<ProfileResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find people") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; error = null },
                        modifier = Modifier.weight(1f),
                        label = { Text("Username") },
                        singleLine = true
                    )
                    Button(
                        enabled = !searching && query.trim().length >= 2,
                        onClick = {
                            scope.launch {
                                searching = true
                                error = null
                                searched = true
                                try {
                                    users = repository.searchUsers(query)
                                } catch (exception: Exception) {
                                    error = exception.message ?: "Search failed."
                                    users = emptyList()
                                } finally {
                                    searching = false
                                }
                            }
                        }
                    ) {
                        Text("Search")
                    }
                }
                if (searching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (searched && !searching && users.isEmpty() && error == null) {
                    Text(
                        "No matching users found.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(users, key = { it.id }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectUser(user) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(38.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(user.displayName.take(1).uppercase())
                                }
                            }
                            Column {
                                Text(user.displayName, fontWeight = FontWeight.Medium)
                                Text(
                                    "@${user.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun GroupCreationDialog(
    repository: ChatRepository,
    onDismiss: () -> Unit,
    onCreateGroup: suspend (String, List<String>) -> Unit
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<ProfileResult>>(emptyList()) }
    var knownUsers by remember { mutableStateOf<Map<String, ProfileResult>>(emptyMap()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searching by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!creating) onDismiss() },
        title = { Text("Create a group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it.take(80)
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group name") },
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it; error = null },
                        modifier = Modifier.weight(1f),
                        label = { Text("Find members") },
                        singleLine = true
                    )
                    Button(
                        enabled = !searching && query.trim().length >= 2,
                        onClick = {
                            scope.launch {
                                searching = true
                                error = null
                                searched = true
                                try {
                                    val results = repository.searchUsers(query)
                                    users = results
                                    knownUsers = knownUsers + results.associateBy { it.id }
                                } catch (exception: Exception) {
                                    error = exception.message ?: "Member search failed."
                                    users = emptyList()
                                } finally {
                                    searching = false
                                }
                            }
                        }
                    ) {
                        Text("Search")
                    }
                }
                if (selectedIds.isNotEmpty()) {
                    Text(
                        "${selectedIds.size} member(s) selected",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (searching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (searched && !searching && users.isEmpty() && error == null) {
                    Text(
                        "No matching users found.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 250.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(users, key = { it.id }) { user ->
                        val checked = user.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIds = if (checked) {
                                        selectedIds - user.id
                                    } else {
                                        selectedIds + user.id
                                    }
                                }
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selected ->
                                    selectedIds = if (selected) {
                                        selectedIds + user.id
                                    } else {
                                        selectedIds - user.id
                                    }
                                }
                            )
                            Surface(
                                modifier = Modifier.size(38.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(user.displayName.take(1).uppercase())
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.displayName, fontWeight = FontWeight.Medium)
                                Text(
                                    "@${user.username}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (knownUsers.isNotEmpty() && selectedIds.isNotEmpty()) {
                    Text(
                        "Members can be selected from more than one search.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = title.trim().isNotEmpty() &&
                    title.trim().length <= 80 &&
                    selectedIds.isNotEmpty() &&
                    !creating,
                onClick = {
                    scope.launch {
                        creating = true
                        error = null
                        try {
                            onCreateGroup(title.trim(), selectedIds.toList())
                        } catch (exception: Exception) {
                            error = exception.message ?: "Unable to create this group."
                        } finally {
                            creating = false
                        }
                    }
                }
            ) {
                if (creating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("Create group")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !creating) {
                Text("Cancel")
            }
        }
    )
}

private const val MAX_CHAT_MEDIA_BYTES = 50 * 1024 * 1024

private suspend fun readSelectedMedia(
    context: Context,
    uri: Uri,
    expectedType: String
): Pair<ByteArray, String> {
    val mimeType = context.contentResolver.getType(uri)
        ?.substringBefore(";")
        ?.lowercase()
        ?: throw IllegalArgumentException("The selected file type could not be identified.")

    val supported = if (expectedType == "image") {
        setOf("image/jpeg", "image/png", "image/webp", "image/gif")
    } else {
        setOf("video/mp4", "video/webm")
    }
    require(mimeType in supported) {
        if (expectedType == "image") "Choose a JPG, PNG, WebP or GIF image."
        else "Choose an MP4 or WebM video."
    }

    val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open the selected media.")
        input.use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_CHAT_MEDIA_BYTES) {
                    "Choose media smaller than 50 MB."
                }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }
    require(bytes.isNotEmpty()) { "The selected file is empty." }
    return bytes to mimeType
}

@Composable
private fun ChatConversationScreen(
    repository: ChatRepository,
    conversation: ConversationSummary,
    currentUserId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var messages by remember(conversation.conversationId) {
        mutableStateOf<List<MessageRecord>>(emptyList())
    }
    var receipts by remember(conversation.conversationId) {
        mutableStateOf<List<MessageReceiptRecord>>(emptyList())
    }
    var mediaByMessage by remember(conversation.conversationId) {
        mutableStateOf<Map<String, MediaAttachmentPreview>>(emptyMap())
    }
    var draft by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val title = if (conversation.conversationType == "group") {
        conversation.title ?: "Group"
    } else {
        conversation.otherDisplayName ?: conversation.otherUsername ?: "Conversation"
    }

    suspend fun refreshMediaPreviews() {
        val records = repository.loadConversationAttachments(conversation.conversationId)
        val previews = linkedMapOf<String, MediaAttachmentPreview>()
        records.forEach { attachment ->
            val url = repository.createMediaSignedUrl(attachment.storagePath)
            previews[attachment.messageId] = MediaAttachmentPreview(
                storagePath = attachment.storagePath,
                mimeType = attachment.mimeType,
                sizeBytes = attachment.sizeBytes,
                signedUrl = url
            )
        }
        mediaByMessage = previews
    }

    suspend fun sendPickedMedia(uri: Uri, expectedType: String) {
        uploading = true
        error = null
        try {
            val (bytes, mimeType) = readSelectedMedia(context, uri, expectedType)
            repository.sendMediaMessage(
                conversationId = conversation.conversationId,
                messageType = expectedType,
                bytes = bytes,
                mimeType = mimeType,
                caption = draft
            )
            draft = ""
        } catch (exception: Exception) {
            error = exception.message ?: "Media could not be sent."
        } finally {
            uploading = false
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) scope.launch { sendPickedMedia(uri, "image") }
    }
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) scope.launch { sendPickedMedia(uri, "video") }
    }

    LaunchedEffect(conversation.conversationId) {
        // Load durable history first so the chat never depends on a Realtime
        // subscription emitting its initial snapshot before leaving the spinner.
        try {
            messages = repository.loadMessages(conversation.conversationId)
                .filter { it.deletedAt == null }
                .sortedWith(compareBy<MessageRecord> { it.createdAt }.thenBy { it.id })
            loading = false
            runCatching { refreshMediaPreviews() }.onFailure {
                error = it.message ?: "Unable to load media previews."
            }
        } catch (exception: Exception) {
            loading = false
            error = exception.message ?: "Unable to load message history."
        }

        try {
            repository.observeMessages(conversation.conversationId).collect { rows ->
                val activeRows = rows
                    .filter { it.deletedAt == null }
                    .sortedWith(compareBy<MessageRecord> { it.createdAt }.thenBy { it.id })
                messages = activeRows
                loading = false

                if (activeRows.any { it.senderId != currentUserId }) {
                    runCatching {
                        repository.markConversationDelivered(conversation.conversationId)
                    }.onFailure {
                        error = it.message ?: "Unable to update delivery status."
                    }
                }
                runCatching { refreshMediaPreviews() }.onFailure {
                    error = it.message ?: "Unable to load media previews."
                }
            }
        } catch (exception: Exception) {
            loading = false
            error = exception.message ?: "Live updates disconnected. You can still view loaded messages."
        }
    }

    LaunchedEffect(conversation.conversationId) {
        try {
            repository.observeMessageReceipts(conversation.conversationId).collect { rows ->
                receipts = rows
            }
        } catch (exception: Exception) {
            error = exception.message ?: "Unable to receive message receipt updates."
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(messages.lastOrNull()?.id) {
        val latestMessageId = messages.lastOrNull()?.id ?: return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.any { it.key == latestMessageId }
        }.first { isVisible -> isVisible }
        runCatching {
            repository.markConversationRead(conversation.conversationId)
        }.onFailure {
            error = it.message ?: "Unable to update read status."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                if (conversation.conversationType == "direct" && conversation.otherUsername != null) {
                    Text(
                        "@${conversation.otherUsername}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        error?.let {
            Text(
                it,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                color = MaterialTheme.colorScheme.error
            )
        }

        if (loading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (messages.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No messages yet. Say hello.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageBubble(
                        message = message,
                        media = mediaByMessage[message.id],
                        isMine = message.senderId == currentUserId,
                        receiptStatus = if (message.senderId == currentUserId) {
                            receiptStatusLabel(
                                messageId = message.id,
                                receipts = receipts,
                                isGroup = conversation.conversationType == "group"
                            )
                        } else {
                            null
                        }
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                enabled = !sending && !uploading,
                onClick = { imagePicker.launch("image/*") }
            ) { Text("Photo") }
            OutlinedButton(
                enabled = !sending && !uploading,
                onClick = { videoPicker.launch("video/*") }
            ) { Text("Video") }
            if (uploading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp).align(Alignment.CenterVertically),
                    strokeWidth = 2.dp
                )
                Text(
                    "Uploading…",
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it; error = null },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message or media caption") },
                maxLines = 4,
                enabled = !sending && !uploading
            )
            Button(
                enabled = draft.isNotBlank() && !sending && !uploading,
                onClick = {
                    val textToSend = draft.trim()
                    if (textToSend.isNotEmpty()) {
                        scope.launch {
                            sending = true
                            error = null
                            try {
                                repository.sendTextMessage(conversation.conversationId, textToSend)
                                draft = ""
                            } catch (exception: Exception) {
                                error = exception.message ?: "Message could not be sent."
                            } finally {
                                sending = false
                            }
                        }
                    }
                },
                modifier = Modifier.height(56.dp)
            ) {
                if (sending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("Send")
                }
            }
        }
    }
}


private fun receiptStatusLabel(
    messageId: String,
    receipts: List<MessageReceiptRecord>,
    isGroup: Boolean
): String {
    val recipients = receipts.filter { it.messageId == messageId }
    if (recipients.isEmpty()) return "Sent"

    val total = recipients.size
    val readCount = recipients.count { it.readAt != null }
    val deliveredCount = recipients.count { it.deliveredAt != null }

    return when {
        readCount == total && total > 0 ->
            if (isGroup) "Read $readCount/$total" else "Read"
        deliveredCount == total && total > 0 ->
            if (isGroup) "Delivered $deliveredCount/$total" else "Delivered"
        deliveredCount > 0 ->
            if (isGroup) "Delivered $deliveredCount/$total" else "Delivered"
        else -> "Sent"
    }
}

@Composable
private fun MessageBubble(
    message: MessageRecord,
    media: MediaAttachmentPreview?,
    isMine: Boolean,
    receiptStatus: String?
) {
    val label = when (message.messageType) {
        "image" -> "Image"
        "video" -> "Video"
        else -> message.body.orEmpty()
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 320.dp),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isMine) 18.dp else 5.dp,
                bottomEnd = if (isMine) 5.dp else 18.dp
            ),
            color = if (isMine) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (message.messageType) {
                    "image" -> {
                        if (media != null) {
                            AsyncImage(
                                model = media.signedUrl,
                                contentDescription = "Shared image",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 260.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Text("Image is loading…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    "video" -> {
                        if (media != null) {
                            AndroidView(
                                factory = { context ->
                                    VideoView(context).apply {
                                        val controller = MediaController(context)
                                        controller.setAnchorView(this)
                                        setMediaController(controller)
                                        setVideoURI(Uri.parse(media.signedUrl))
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp),
                                update = { view ->
                                    if (view.tag != media.signedUrl) {
                                        view.tag = media.signedUrl
                                        view.setVideoURI(Uri.parse(media.signedUrl))
                                    }
                                }
                            )
                        } else {
                            Text("Video is loading…", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (message.body?.isNotBlank() == true) {
                    Text(message.body, style = MaterialTheme.typography.bodyLarge)
                } else if (message.messageType == "text") {
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
                Row(
                    modifier = Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        message.createdAt.substringAfter("T").take(5),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    receiptStatus?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (it.startsWith("Read")) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
