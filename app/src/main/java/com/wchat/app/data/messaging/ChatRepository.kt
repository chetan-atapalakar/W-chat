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
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    @SerialName("avatar_path") val avatarPath: String? = null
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

class ChatRepository(private val client: SupabaseClient) {

    fun currentUserId(): String? =
        client.auth.currentSessionOrNull()?.user?.id

    suspend fun loadInbox(): List<ConversationSummary> =
        client.postgrest.rpc("list_my_conversations").decodeList<ConversationSummary>()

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
}
