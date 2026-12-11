package eu.kanade.tachiyomi.ui.chat

import android.app.Application
import android.content.Context
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.tachiyomi.data.chat.ChatConnectionState
import eu.kanade.tachiyomi.data.chat.ChatEvent
import eu.kanade.tachiyomi.data.chat.ChatMessage
import eu.kanade.tachiyomi.data.chat.ChatProfile
import eu.kanade.tachiyomi.data.chat.ChatRepository
import eu.kanade.tachiyomi.data.chat.ChatRoom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

data class ChatUiState(
    val configured: Boolean = true,
    val showWelcome: Boolean = true,
    val bootstrapping: Boolean = true,
    val loadingMessages: Boolean = false,
    val sending: Boolean = false,
    val reporting: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val reportedMessageIds: Set<String> = emptySet(),
    val profile: ChatProfile? = null,
    val rooms: List<ChatRoom> = emptyList(),
    val roomId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val connection: ChatConnectionState = ChatConnectionState.Connecting,
    /** Composer text. Owned here so a failed send never discards what the user typed. */
    val draft: String = "",
) {
    val currentRoom: ChatRoom?
        get() = rooms.firstOrNull { it.id == roomId }
}

class ChatScreenModel(
    private val repository: ChatRepository = Injekt.get(),
) : ScreenModel {

    private val preferences = Injekt.get<Application>()
        .getSharedPreferences(CHAT_PREFERENCES, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        ChatUiState(
            configured = repository.isConfigured,
            showWelcome = !preferences.getBoolean(WELCOME_SEEN_KEY, false),
        ),
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var eventJob: Job? = null

    init {
        screenModelScope.launch { bootstrap() }
    }

    fun continueToChat() {
        preferences.edit().putBoolean(WELCOME_SEEN_KEY, true).apply()
        _state.update { it.copy(showWelcome = false) }
    }

    private suspend fun bootstrap() {
        eventJob?.cancelAndJoin()
        eventJob = null

        if (!repository.isConfigured) {
            _state.update {
                it.copy(
                    configured = false,
                    bootstrapping = false,
                    error = "Chat is not configured in this build.",
                )
            }
            return
        }

        try {
            val profile = repository.ensureProfile()
            val rooms = repository.rooms()
            val selectedRoom = rooms.firstOrNull { it.id == "lounge" } ?: rooms.firstOrNull()

            _state.update {
                it.copy(
                    bootstrapping = false,
                    profile = profile,
                    rooms = rooms,
                    roomId = selectedRoom?.id,
                    error = if (rooms.isEmpty()) "No chat rooms are available." else null,
                )
            }

            if (selectedRoom != null) {
                openRoom(selectedRoom.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update {
                it.copy(
                    bootstrapping = false,
                    error = e.message ?: "Could not start chat.",
                )
            }
        }
    }

    private suspend fun openRoom(roomId: String) {
        eventJob?.cancelAndJoin()
        eventJob = null

        _state.update {
            it.copy(
                roomId = roomId,
                messages = emptyList(),
                loadingMessages = true,
                error = null,
                connection = ChatConnectionState.Connecting,
            )
        }

        eventJob = screenModelScope.launch {
            repository.events(roomId)
                .catch { error ->
                    if (error is CancellationException) throw error
                    _state.update {
                        it.copy(
                            connection = ChatConnectionState.Offline,
                            error = error.message ?: "The live chat connection was lost.",
                        )
                    }
                }
                .collect { event ->
                    when (event) {
                        is ChatEvent.Inserted -> {
                            _state.update { state ->
                                if (state.messages.any { it.id == event.message.id }) {
                                    state
                                } else {
                                    state.copy(messages = state.messages + event.message)
                                }
                            }
                        }
                        is ChatEvent.Deleted -> {
                            _state.update { state ->
                                state.copy(
                                    messages = state.messages.filterNot { it.id == event.messageId },
                                )
                            }
                        }
                        is ChatEvent.ConnectionChanged -> {
                            _state.update { state -> state.copy(connection = event.state) }
                        }
                    }
                }
        }

        try {
            val history = repository.messages(roomId)
            _state.update { state ->
                val historyIds = history.mapTo(HashSet()) { it.id }
                val realtimeMessages = state.messages.filterNot { it.id in historyIds }
                state.copy(
                    messages = (history + realtimeMessages).sortedBy { it.createdAt },
                    loadingMessages = false,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _state.update {
                it.copy(
                    loadingMessages = false,
                    connection = ChatConnectionState.Offline,
                    error = e.message ?: "Could not load this room.",
                )
            }
        }
    }

    fun selectRoom(roomId: String) {
        if (roomId == _state.value.roomId || _state.value.loadingMessages) return
        screenModelScope.launch { openRoom(roomId) }
    }

    fun send(body: String) {
        val roomId = _state.value.roomId ?: return
        if (_state.value.sending) return

        screenModelScope.launch {
            _state.update { it.copy(sending = true, error = null) }
            try {
                val message = repository.send(roomId, body)
                _state.update { state ->
                    state.copy(
                        sending = false,
                        // Only clear the composer if it still holds the text that was sent,
                        // so anything typed while the request was in flight is kept.
                        draft = if (state.draft.trim() == body) "" else state.draft,
                        messages = if (state.messages.any { it.id == message.id }) {
                            state.messages
                        } else {
                            state.messages + message
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // The draft is intentionally left untouched: the send failed, so the
                // user's text must stay in the composer for them to retry.
                _state.update {
                    it.copy(
                        sending = false,
                        error = e.message ?: "Could not send the message.",
                    )
                }
            }
        }
    }

    fun updateDraft(text: String) {
        _state.update { it.copy(draft = text) }
    }

    fun delete(messageId: String) {
        screenModelScope.launch {
            try {
                repository.delete(messageId)
                _state.update { state ->
                    state.copy(messages = state.messages.filterNot { it.id == messageId })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(error = e.message ?: "Could not delete the message.")
                }
            }
        }
    }

    fun report(messageId: String, reason: String, details: String?) {
        if (_state.value.reporting || messageId in _state.value.reportedMessageIds) return

        screenModelScope.launch {
            _state.update { it.copy(reporting = true, error = null, notice = null) }
            try {
                repository.report(messageId, reason, details)
                _state.update { state ->
                    state.copy(
                        reporting = false,
                        reportedMessageIds = state.reportedMessageIds + messageId,
                        notice = "Report sent for review. Thank you.",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        reporting = false,
                        error = e.message ?: "Could not send the report.",
                    )
                }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun retry() {
        eventJob?.cancel()
        _state.update { state ->
            ChatUiState(
                configured = repository.isConfigured,
                showWelcome = !preferences.getBoolean(WELCOME_SEEN_KEY, false),
                // Reconnecting must not throw away an unsent message.
                draft = state.draft,
            )
        }
        screenModelScope.launch { bootstrap() }
    }

    override fun onDispose() {
        eventJob?.cancel()
        super.onDispose()
    }

    private companion object {
        const val CHAT_PREFERENCES = "aniscroll_chat"
        const val WELCOME_SEEN_KEY = "welcome_seen"
    }
}
