package com.wchat.app.data.messaging

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseExperimental
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.selectAsFlow
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.hours

@Serializable
data class ConversationSummary(
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("conversation_type") val conversationType: String,
    val title: String? = null,
    @SerialName("avatar_path") val avatarPath: String? = null,
    @SerialName("other_user_id") val otherUserId: String? = null,
    @SerialName("other_username") val otherUsername: String? = null,
    @SerialName("other_display_name") val otherDisplayName: String? = null,
    @SerialName("other_avatar_path") val otherAvatarPath: String? = null,
    @SerialName("last_message_body") val lastMessageBody: String? = null,
    @SerialName("last_message_type") val lastMessageType: String? = null,
    @SerialName("last_message_created_at") val lastMessageCreatedAt: String? = null,
    @SerialName("last_message_sender_id") val lastMessageSenderId: String? = null
)

@Serializable
data class ProfileResult(
    val id: String,
    val username: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_path") val avatarPath: String? = null,
    val about: String = ""
)

@Serializable
data class MessageRecord(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("message_type") val messageType: String,
    val body: String? = null,
    @SerialName("created_at") val createdAt: String,
    @SerialName("edited_at") val editedAt: String? = null,
    @SerialName("deleted_at") val deletedAt: String? = null
)

@Serializable
data class MessageReceiptRecord(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("message_id") val messageId: String,
    @SerialName("user_id") val userId: String,
    @SerialName("delivered_at") val deliveredAt: String? = null,
    @SerialName("read_at") val readAt: String? = null
)

@Serializable
data class MediaAttachmentRecord(
    @SerialName("message_id") val messageId: String,
    @SerialName("storage_path") val storagePath: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("size_bytes") val sizeBytes: Long
)

data class MediaAttachmentPreview(
    val storagePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val signedUrl: String
)


@Serializable
private data class ProfileUpdate(
    @SerialName("display_name") val displayName: String,
    val username: String,
    val about: String
)

@Serializable
private data class ProfileAvatarUpdate(
    @SerialName("avatar_path") val avatarPath: String
)

@Serializable
private data class NewMessage(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_id") val senderId: String,
    @SerialName("message_type") val messageType: String,
    val body: String
)

@Serializable
private data class DirectConversationParams(
    @SerialName("p_other_user_id") val otherUserId: String
)

@Serializable
private data class CreateGroupParams(
    @SerialName("p_title") val title: String,
    @SerialName("p_member_ids") val memberIds: List<String>
)

@Serializable
private data class CreateMediaMessageParams(
    @SerialName("p_message_id") val messageId: String,
    @SerialName("p_conversation_id") val conversationId: String,
    @SerialName("p_message_type") val messageType: String,
    @SerialName("p_body") val body: String,
    @SerialName("p_storage_path") val storagePath: String,
    @SerialName("p_mime_type") val mimeType: String,
    @SerialName("p_size_bytes") val sizeBytes: Long
)

@Serializable
private data class ConversationAttachmentsParams(
    @SerialName("p_conversation_id") val conversationId: String
)

@Serializable
private data class ConversationReceiptParams(
    @SerialName("p_conversation_id") val conversationId: String
)

@Serializable
private data class DevicePushTokenParams(
    @SerialName("p_token") val token: String
)

class ChatRepository(private val client: SupabaseClient) {

    fun currentUserId(): String? =
        client.auth.currentSessionOrNull()?.user?.id

    suspend fun loadInbox(): List<ConversationSummary> =
        client.postgrest.rpc("list_my_conversations").decodeList<ConversationSummary>()

    suspend fun loadMyProfile(): ProfileResult {
        val userId = currentUserId() ?: error("Your session has expired. Sign in again.")
        return client.from("profiles").select(
            columns = Columns.list("id", "username", "display_name", "avatar_path", "about")
        ) {
            filter { eq("id", userId) }
        }.decodeList<ProfileResult>().firstOrNull()
            ?: error("Your profile could not be found.")
    }

    suspend fun updateMyProfile(displayName: String, username: String, about: String) {
        val userId = currentUserId() ?: error("Your session has expired. Sign in again.")
        val cleanName = displayName.trim()
        val cleanUsername = username.trim().removePrefix("@").lowercase()
        val cleanAbout = about.trim()
        require(cleanName.length in 1..40) { "Display name must be 1–40 characters." }
        require(Regex("^[a-z0-9_]{3,32}$").matches(cleanUsername)) {
            "Username must be 3–32 characters using a–z, 0–9 or underscore."
        }
        require(cleanAbout.length <= 160) { "About must be 160 characters or fewer." }

        client.from("profiles").update(
            ProfileUpdate(cleanName, cleanUsername, cleanAbout)
        ) {
            filter { eq("id", userId) }
        }
    }

    suspend fun uploadProfileAvatar(bytes: ByteArray, mimeType: String): String {
        val userId = currentUserId() ?: error("Your session has expired. Sign in again.")
        require(bytes.isNotEmpty() && bytes.size <= 5 * 1024 * 1024) {
            "Choose an image up to 5 MB."
        }
        val normalizedMimeType = when (mimeType.lowercase()) {
            "image/jpeg", "image/jpg" -> "image/jpeg"
            "image/png" -> "image/png"
            "image/webp" -> "image/webp"
            else -> error("Choose a JPG, PNG or WebP image.")
        }
        val extension = when (normalizedMimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            else -> "webp"
        }
        val path = "$userId/${java.util.UUID.randomUUID()}.$extension"
        val bucket = client.storage.from("profile-avatars")
        bucket.upload(path, bytes) {
            upsert = false
            contentType = ContentType.parse(normalizedMimeType)
        }
        client.from("profiles").update(ProfileAvatarUpdate(path)) {
            filter { eq("id", userId) }
        }
        return bucket.publicUrl(path)
    }

    fun publicAvatarUrl(path: String?): String? =
        path?.takeIf { it.isNotBlank() }?.let {
            client.storage.from("profile-avatars").publicUrl(it)
        }

    suspend fun searchUsers(query: String): List<ProfileResult> {
        val currentId = currentUserId() ?: error("Your session has expired. Sign in again.")
        val cleanQuery = query.trim().removePrefix("@")
        require(cleanQuery.length >= 2) { "Enter at least 2 characters to search." }

        return client.from("profiles").select(
            columns = Columns.list("id", "username", "display_name", "avatar_path")
        ) {
            filter {
                ilike("username", "%$cleanQuery%")
                neq("id", currentId)
            }
            limit(20L)
        }.decodeList<ProfileResult>()
    }

    suspend fun createDirectConversation(otherUserId: String): String =
        client.postgrest.rpc(
            "create_direct_conversation",
            DirectConversationParams(otherUserId)
        ).decodeAs<String>()

    suspend fun createGroup(title: String, memberIds: List<String>): String {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty() && cleanTitle.length <= 80) {
            "Group name must be between 1 and 80 characters."
        }
        require(memberIds.isNotEmpty()) { "Choose at least one member." }
        return client.postgrest.rpc(
            "create_group",
            CreateGroupParams(cleanTitle, memberIds.distinct())
        ).decodeAs<String>()
    }

    suspend fun loadMessages(conversationId: String): List<MessageRecord> =
        client.from("messages").select(
            columns = Columns.list(
                "id",
                "conversation_id",
                "sender_id",
                "message_type",
                "body",
                "created_at",
                "edited_at",
                "deleted_at"
            )
        ) {
            filter { eq("conversation_id", conversationId) }
            order("created_at", Order.ASCENDING)
            limit(100L)
        }.decodeList<MessageRecord>()

    @OptIn(SupabaseExperimental::class)
    fun observeMessages(conversationId: String): Flow<List<MessageRecord>> =
        client.from("messages").selectAsFlow(MessageRecord::id) {
            eq("conversation_id", conversationId)
        }


    @OptIn(SupabaseExperimental::class)
    fun observeMessageReceipts(conversationId: String): Flow<List<MessageReceiptRecord>> =
        client.from("message_receipts").selectAsFlow(MessageReceiptRecord::id) {
            eq("conversation_id", conversationId)
        }

    suspend fun markConversationDelivered(conversationId: String) {
        client.postgrest.rpc(
            "mark_conversation_delivered",
            ConversationReceiptParams(conversationId)
        )
    }

    suspend fun markConversationRead(conversationId: String) {
        client.postgrest.rpc(
            "mark_conversation_read",
            ConversationReceiptParams(conversationId)
        )
    }

    suspend fun registerPushToken(token: String) {
        require(token.length in 20..4096) { "Invalid push token." }
        client.postgrest.rpc(
            "register_device_push_token",
            DevicePushTokenParams(token)
        )
    }

    suspend fun unregisterPushToken(token: String) {
        if (token.isBlank()) return
        client.postgrest.rpc(
            "unregister_device_push_token",
            DevicePushTokenParams(token)
        )
    }

    suspend fun sendTextMessage(conversationId: String, body: String) {
        val senderId = currentUserId() ?: error("Your session has expired. Sign in again.")
        val cleanBody = body.trim()
        require(cleanBody.isNotEmpty()) { "Message cannot be empty." }
        val message = NewMessage(
            id = java.util.UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = senderId,
            messageType = "text",
            body = cleanBody
        )
        client.from("messages").insert(message)
    }

    suspend fun sendMediaMessage(
        conversationId: String,
        messageType: String,
        bytes: ByteArray,
        mimeType: String,
        caption: String = ""
    ) {
        val senderId = currentUserId() ?: error("Your session has expired. Sign in again.")
        require(messageType == "image" || messageType == "video") {
            "Only image and video messages are supported."
        }
        require(bytes.isNotEmpty() && bytes.size <= 50 * 1024 * 1024) {
            "Media must be between 1 byte and 50 MB."
        }
        val allowedMimeTypes = if (messageType == "image") {
            setOf("image/jpeg", "image/png", "image/webp", "image/gif")
        } else {
            setOf("video/mp4", "video/webm")
        }
        val normalizedMimeType = mimeType.lowercase().substringBefore(";").trim()
        require(normalizedMimeType in allowedMimeTypes) {
            if (messageType == "image") "Choose a JPG, PNG, WebP or GIF image."
            else "Choose an MP4 or WebM video."
        }

        val extension = when (normalizedMimeType) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "video/mp4" -> "mp4"
            else -> "webm"
        }
        val messageId = java.util.UUID.randomUUID().toString()
        val storagePath = "$conversationId/$senderId/$messageId.$extension"
        val bucket = client.storage.from("chat-media")

        bucket.upload(storagePath, bytes) {
            upsert = false
            contentType = ContentType.parse(normalizedMimeType)
        }

        try {
            client.postgrest.rpc(
                "create_media_message",
                CreateMediaMessageParams(
                    messageId = messageId,
                    conversationId = conversationId,
                    messageType = messageType,
                    body = caption.trim(),
                    storagePath = storagePath,
                    mimeType = normalizedMimeType,
                    sizeBytes = bytes.size.toLong()
                )
            ).decodeAs<String>()
        } catch (exception: Exception) {
            runCatching { bucket.delete(storagePath) }
            throw exception
        }
    }

    suspend fun loadConversationAttachments(conversationId: String): List<MediaAttachmentRecord> =
        client.postgrest.rpc(
            "list_conversation_attachments",
            ConversationAttachmentsParams(conversationId)
        ).decodeList<MediaAttachmentRecord>()

    suspend fun createMediaSignedUrl(storagePath: String): String =
        client.storage.from("chat-media").createSignedUrl(
            path = storagePath,
            expiresIn = 1.hours
        )
}
