package eu.kanade.tachiyomi.data.chat

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ChatRoom(
    val id: String,
    val name: String,
    val description: String = "",
    val position: Int = 0,
)

@Serializable
data class ChatProfile(
    val id: String,
    @SerialName("visible_user_id") val visibleUserId: String,
    @SerialName("display_name") val displayName: String,
)

@Serializable
data class ChatSender(
    val id: String,
    val visibleUserId: String,
    val displayName: String,
)

@Serializable
data class ChatMessage(
    val id: String,
    @SerialName("room_id") val roomId: String,
    @SerialName("sender_id") val senderId: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    val sender: ChatSender? = null,
)

@Serializable
internal data class NewChatMessage(
    @SerialName("room_id") val roomId: String,
    @SerialName("sender_id") val senderId: String,
    val body: String,
)

@Serializable
internal data class SubmitReportParams(
    @SerialName("target_message_id") val messageId: String,
    @SerialName("target_reason") val reason: String,
    @SerialName("target_details") val details: String? = null,
)

enum class ChatConnectionState {
    Connecting,
    Online,
    Offline,
}

sealed interface ChatEvent {
    data class Inserted(val message: ChatMessage) : ChatEvent
    data class Deleted(val messageId: String) : ChatEvent
    data class ConnectionChanged(val state: ChatConnectionState) : ChatEvent
}

class ChatException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

fun ChatProfile.toSender(): ChatSender = ChatSender(
    id = id,
    visibleUserId = visibleUserId,
    displayName = displayName,
)
