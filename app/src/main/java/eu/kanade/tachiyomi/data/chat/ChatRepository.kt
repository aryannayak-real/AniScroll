package eu.kanade.tachiyomi.data.chat

import eu.kanade.domain.profile.VisibleUserIdRepository
import eu.kanade.domain.profile.VisibleUserIdState
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.decodeRecord
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap

/**
 * Android client for the shared AniScroll Chat backend.
 *
 * The backend is the same Supabase project used by the web chat. The existing
 * AS-XXXX-XXXX-XXXX-XXXX handle is claimed as the public profile name, while
 * Supabase anonymous auth supplies the actual authenticated identity.
 */
class ChatRepository(
    private val visibleUserIdRepository: VisibleUserIdRepository,
    supabaseUrl: String,
    supabaseKey: String,
) {

    private val client: SupabaseClient? = if (supabaseUrl.isBlank() || supabaseKey.isBlank()) {
        null
    } else {
        runCatching {
            createSupabaseClient(supabaseUrl, supabaseKey) {
                install(Auth)
                install(Postgrest)
                install(Realtime)
            }
        }.getOrNull()
    }

    private val profileMutex = Mutex()
    private val senderCache = ConcurrentHashMap<String, ChatSender>()

    @Volatile
    private var profile: ChatProfile? = null

    val isConfigured: Boolean
        get() = client != null

    private fun requireClient(): SupabaseClient = client ?: throw ChatException(
        "Chat is not configured in this build.",
    )

    suspend fun ensureProfile(): ChatProfile {
        profile?.let { return it }

        return profileMutex.withLock {
            profile?.let { return@withLock it }

            val supabase = requireClient()
            supabase.auth.awaitInitialization()

            if (supabase.auth.currentSessionOrNull() == null) {
                supabase.auth.signInAnonymously()
            }

            val user = supabase.auth.currentUserOrNull()
                ?: throw ChatException("Could not start a chat session. Please try again.")

            val existing = try {
                supabase.from("profiles").select {
                    filter { eq("id", user.id) }
                }.decodeSingleOrNull<ChatProfile>()
            } catch (e: Throwable) {
                throw e.toFriendlyChatException()
            }

            if (existing != null) {
                profile = existing
                senderCache[existing.id] = existing.toSender()
                return@withLock existing
            }

            val userIdState = withContext(Dispatchers.IO) {
                visibleUserIdRepository.getOrCreate()
            }
            val visibleUserId = when (userIdState) {
                is VisibleUserIdState.Available -> {
                    if (!userIdState.isPersisted) {
                        throw ChatException(
                            "Your AniScroll ID could not be saved, so chat cannot claim it. " +
                                "Nothing was changed; please try again.",
                        )
                    }
                    userIdState.id
                }
                else -> throw ChatException(
                    "Your AniScroll ID is unavailable, so chat cannot start. Nothing was changed.",
                )
            }

            val newProfile = ChatProfile(
                id = user.id,
                visibleUserId = visibleUserId,
                displayName = defaultDisplayName(visibleUserId),
            )

            val created = try {
                supabase.from("profiles")
                    .insert(newProfile) { select() }
                    .decodeSingle<ChatProfile>()
            } catch (e: PostgrestRestException) {
                if (e.code == "23505") {
                    throw ChatException(
                        "This AniScroll ID is already linked to another chat session. " +
                            "Open chat on the device/browser that first used it.",
                        e,
                    )
                }
                throw e.toFriendlyChatException()
            } catch (e: Throwable) {
                throw e.toFriendlyChatException()
            }

            profile = created
            senderCache[created.id] = created.toSender()
            created
        }
    }

    suspend fun rooms(): List<ChatRoom> = try {
        requireClient().from("rooms").select {
            order("position", Order.ASCENDING)
        }.decodeList<ChatRoom>()
    } catch (e: Throwable) {
        throw e.toFriendlyChatException()
    }

    suspend fun messages(roomId: String, limit: Long = 100L): List<ChatMessage> = try {
        val rows = requireClient().from("messages").select {
            filter { eq("room_id", roomId) }
            order("created_at", Order.DESCENDING)
            limit(limit)
        }.decodeList<ChatMessage>()

        rows.map { message ->
            message.copy(sender = hydrateSender(message.senderId))
        }.reversed()
    } catch (e: Throwable) {
        throw e.toFriendlyChatException()
    }

    suspend fun send(roomId: String, body: String): ChatMessage {
        val current = ensureProfile()
        val trimmed = body.trim()
        if (trimmed.isEmpty()) {
            throw ChatException("Write a message before sending.")
        }
        if (trimmed.length > MAX_MESSAGE_LENGTH) {
            throw ChatException("Messages are limited to $MAX_MESSAGE_LENGTH characters.")
        }

        return try {
            requireClient().from("messages")
                .insert(
                    NewChatMessage(
                        roomId = roomId,
                        senderId = current.id,
                        body = trimmed,
                    ),
                ) { select() }
                .decodeSingle<ChatMessage>()
                .copy(sender = current.toSender())
        } catch (e: Throwable) {
            throw e.toFriendlyChatException()
        }
    }

    suspend fun delete(messageId: String) {
        val current = ensureProfile()
        try {
            requireClient().from("messages").delete {
                filter {
                    eq("id", messageId)
                    eq("sender_id", current.id)
                }
            }
        } catch (e: Throwable) {
            throw e.toFriendlyChatException()
        }
    }

    suspend fun report(messageId: String, reason: String, details: String?) {
        ensureProfile()
        val trimmedReason = reason.trim()
        if (trimmedReason.isEmpty()) {
            throw ChatException("Choose a reason for the report.")
        }

        try {
            requireClient().postgrest.rpc(
                function = "submit_report",
                parameters = buildJsonObject {
                    put("target_message_id", messageId)
                    put("target_reason", trimmedReason)
                    details
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.take(MAX_REPORT_DETAILS_LENGTH)
                        ?.let { put("target_details", it) }
                },
            )
        } catch (e: Throwable) {
            throw e.toFriendlyChatException()
        }
    }

    /**
     * Realtime events for one room. Only collect this while the chat screen is
     * visible; cancelling the collector unsubscribes and closes the channel.
     */
    fun events(roomId: String): Flow<ChatEvent> = channelFlow {
        ensureProfile()
        val supabase = requireClient()
        val channel = supabase.channel("aniscroll:room:$roomId")

        val inserts = channel.postgresChangeFlow<PostgresAction.Insert>(schema = "public") {
            table = "messages"
            filter { eq("room_id", roomId) }
        }
        val deletes = channel.postgresChangeFlow<PostgresAction.Delete>(schema = "public") {
            table = "messages"
        }

        launch {
            channel.status.collect { status ->
                send(ChatEvent.ConnectionChanged(status.toConnectionState()))
            }
        }

        launch {
            inserts.collect { action ->
                val message = action.decodeRecord<ChatMessage>()
                send(
                    ChatEvent.Inserted(
                        message.copy(sender = hydrateSender(message.senderId)),
                    ),
                )
            }
        }

        launch {
            deletes.collect { action ->
                val id = action.oldRecord["id"]?.jsonPrimitive?.contentOrNull ?: return@collect
                send(ChatEvent.Deleted(id))
            }
        }

        try {
            channel.subscribe()
            awaitCancellation()
        } finally {
            withContext(NonCancellable) {
                runCatching {
                    // unsubscribe() alone leaves the channel in Realtime.subscriptions,
                    // which keeps the websocket and heartbeat alive after chat closes.
                    supabase.realtime.removeChannel(channel)
                    if (supabase.realtime.subscriptions.isEmpty()) {
                        supabase.realtime.disconnect()
                    }
                }
            }
        }
    }

    private suspend fun hydrateSender(senderId: String): ChatSender? {
        senderCache[senderId]?.let { return it }

        val sender = try {
            requireClient().from("profiles").select {
                filter { eq("id", senderId) }
            }.decodeSingleOrNull<ChatProfile>()?.toSender()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        } ?: return null

        senderCache[senderId] = sender
        return sender
    }

    private fun RealtimeChannel.Status.toConnectionState(): ChatConnectionState = when (this) {
        RealtimeChannel.Status.SUBSCRIBED -> ChatConnectionState.Online
        RealtimeChannel.Status.SUBSCRIBING -> ChatConnectionState.Connecting
        RealtimeChannel.Status.UNSUBSCRIBED,
        RealtimeChannel.Status.UNSUBSCRIBING,
        -> ChatConnectionState.Offline
    }

    private fun Throwable.toFriendlyChatException(): ChatException {
        if (this is CancellationException) throw this
        val message = message.orEmpty()
        return when {
            this is ChatException -> this
            message.contains("rate limit", ignoreCase = true) ->
                ChatException("Slow down a little - you are sending messages too quickly.", this)
            message.contains("Anonymous sign-ins are disabled", ignoreCase = true) ||
                message.contains("anonymous", ignoreCase = true) && message.contains("disabled", ignoreCase = true) ->
                ChatException(
                    "Anonymous sign-ins are disabled for this chat project. " +
                        "Enable Authentication -> Providers -> Anonymous.",
                    this,
                )
            message.contains("row-level security", ignoreCase = true) ||
                message.contains("permission denied", ignoreCase = true) ->
                ChatException("The chat server refused that action. Please try again.", this)
            else -> ChatException(message.ifBlank { "Something went wrong with chat." }, this)
        }
    }

    private fun defaultDisplayName(visibleUserId: String): String {
        val compact = visibleUserId.replace("-", "")
        val suffix = compact.takeLast(4).ifBlank { "????" }
        return "Reader $suffix"
    }

    companion object {
        const val MAX_MESSAGE_LENGTH = 2000
        const val MAX_REPORT_DETAILS_LENGTH = 500
    }
}
