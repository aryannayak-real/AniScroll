package eu.kanade.tachiyomi.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.chat.ChatConnectionState
import eu.kanade.tachiyomi.data.chat.ChatMessage
import eu.kanade.tachiyomi.data.chat.ChatRepository
import eu.kanade.tachiyomi.data.chat.ChatRoom
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ChatScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val screenModel = rememberScreenModel { ChatScreenModel() }
        val state by screenModel.state.collectAsState()

        ChatScreenContent(
            state = state,
            onBack = navigator::pop,
            onContinue = screenModel::continueToChat,
            onSelectRoom = screenModel::selectRoom,
            onSend = screenModel::send,
            onDelete = screenModel::delete,
            onReport = screenModel::report,
            onRetry = screenModel::retry,
            onDismissError = screenModel::dismissError,
            onDismissNotice = screenModel::dismissNotice,
        )
    }
}

@Composable
private fun ChatScreenContent(
    state: ChatUiState,
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onSelectRoom: (String) -> Unit,
    onSend: (String) -> Unit,
    onDelete: (String) -> Unit,
    onReport: (String, String, String?) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = state.currentRoom?.name ?: stringResource(MR.strings.chat),
                navigateUp = onBack,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .consumeWindowInsets(contentPadding)
                .imePadding(),
        ) {
            when {
                state.showWelcome -> ChatWelcome(onContinue = onContinue)
                state.bootstrapping -> LoadingScreen()
                !state.configured || state.roomId == null -> ChatUnavailable(
                    message = state.error ?: stringResource(MR.strings.chat_no_rooms),
                    onRetry = onRetry,
                    onDismiss = if (state.error != null) onDismissError else null,
                )
                else -> ChatBody(
                    state = state,
                    onSelectRoom = onSelectRoom,
                    onSend = onSend,
                    onDelete = onDelete,
                    onReport = onReport,
                    onRetry = onRetry,
                    onDismissError = onDismissError,
                    onDismissNotice = onDismissNotice,
                )
            }
        }
    }
}

@Composable
private fun ChatWelcome(onContinue: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Box(
                modifier = Modifier.size(64.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "AS",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(MR.strings.chat_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(MR.strings.chat_welcome_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(20.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_respect))
                ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_spam))
                ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_spoilers))
                ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_report))
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(stringResource(MR.strings.chat_welcome_continue))
        }
    }
}

@Composable
private fun ChatWelcomeRule(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Text(
            text = "•",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ChatBody(
    state: ChatUiState,
    onSelectRoom: (String) -> Unit,
    onSend: (String) -> Unit,
    onDelete: (String) -> Unit,
    onReport: (String, String, String?) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    var reportTarget by remember { mutableStateOf<ChatMessage?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        ConnectionRow(state)
        if (state.rooms.size > 1) {
            RoomSelector(
                rooms = state.rooms,
                selectedRoomId = state.roomId,
                enabled = !state.loadingMessages,
                onSelectRoom = onSelectRoom,
            )
        }
        HorizontalDivider()

        val listState = rememberLazyListState()
        val imeVisible = WindowInsets.isImeVisible
        LaunchedEffect(state.messages.size, imeVisible) {
            if (state.messages.isNotEmpty()) {
                listState.scrollToItem(state.messages.lastIndex)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.loadingMessages -> LoadingScreen()
                state.messages.isEmpty() -> Text(
                    text = stringResource(MR.strings.chat_empty),
                    modifier = Modifier.align(Alignment.Center),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(state.messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            own = message.senderId == state.profile?.id,
                            reported = message.id in state.reportedMessageIds,
                            onDelete = { onDelete(message.id) },
                            onReport = { reportTarget = message },
                        )
                    }
                }
            }
        }

        state.error?.let { message ->
            ErrorBanner(
                message = message,
                onRetry = onRetry,
                onDismiss = onDismissError,
            )
        }

        state.notice?.let { message ->
            NoticeBanner(
                message = message,
                onDismiss = onDismissNotice,
            )
        }

        ChatComposer(
            sending = state.sending,
            enabled = !state.loadingMessages,
            onSend = onSend,
        )
    }

    reportTarget?.let { message ->
        ReportMessageDialog(
            message = message,
            reporting = state.reporting,
            onDismiss = { if (!state.reporting) reportTarget = null },
            onSubmit = { reason, details ->
                onReport(message.id, reason, details)
                reportTarget = null
            },
        )
    }
}

@Composable
private fun ConnectionRow(state: ChatUiState) {
    val statusText = when (state.connection) {
        ChatConnectionState.Online -> stringResource(MR.strings.chat_connected)
        ChatConnectionState.Connecting -> stringResource(MR.strings.chat_connecting)
        ChatConnectionState.Offline -> stringResource(MR.strings.chat_offline)
    }
    val statusColor = when (state.connection) {
        ChatConnectionState.Online -> MaterialTheme.colorScheme.primary
        ChatConnectionState.Connecting -> MaterialTheme.colorScheme.tertiary
        ChatConnectionState.Offline -> MaterialTheme.colorScheme.error
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(statusColor),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = statusText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        state.profile?.let { profile ->
            Text(
                text = profile.visibleUserId,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RoomSelector(
    rooms: List<ChatRoom>,
    selectedRoomId: String?,
    enabled: Boolean,
    onSelectRoom: (String) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rooms, key = { it.id }) { room ->
            FilterChip(
                selected = room.id == selectedRoomId,
                onClick = { onSelectRoom(room.id) },
                enabled = enabled,
                label = { Text(room.name) },
            )
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    own: Boolean,
    reported: Boolean,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    val senderName = if (own) {
        stringResource(MR.strings.chat_you)
    } else {
        message.sender?.displayName ?: "Reader"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (own) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(0.9f),
            horizontalAlignment = if (own) Alignment.End else Alignment.Start,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = senderName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val senderHandle = message.sender?.visibleUserId
                if (!own && senderHandle != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = senderHandle,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                Text(
                    text = formatMessageTime(message.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(
                    topStart = 12.dp,
                    topEnd = 12.dp,
                    bottomStart = if (own) 12.dp else 2.dp,
                    bottomEnd = if (own) 2.dp else 12.dp,
                ),
                color = if (own) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 12.dp,
                        top = 8.dp,
                        end = 4.dp,
                        bottom = 8.dp,
                    ),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = message.body,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (own) {
                        IconButton(
                            onClick = onDelete,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(MR.strings.chat_delete),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onReport,
                            enabled = !reported,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Flag,
                                contentDescription = stringResource(
                                    if (reported) MR.strings.chat_reported else MR.strings.chat_report,
                                ),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatComposer(
    sending: Boolean,
    enabled: Boolean,
    onSend: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }

    fun submit() {
        val message = text.trim()
        if (message.isEmpty() || sending || !enabled) return
        onSend(message)
        text = ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                if (it.length <= ChatRepository.MAX_MESSAGE_LENGTH) {
                    text = it
                }
            },
            modifier = Modifier.weight(1f),
            placeholder = { Text(stringResource(MR.strings.chat_message_hint)) },
            maxLines = 5,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = { submit() },
            enabled = enabled && !sending && text.isNotBlank(),
            modifier = Modifier.size(48.dp),
        ) {
            if (sending) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(MR.strings.chat_send),
                )
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onRetry,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(stringResource(MR.strings.chat_retry))
                }
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) {
                    Text(stringResource(MR.strings.chat_dismiss))
                }
            }
        }
    }
}

@Composable
private fun NoticeBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Text(stringResource(MR.strings.chat_dismiss))
            }
        }
    }
}

@Composable
private fun ReportMessageDialog(
    message: ChatMessage,
    reporting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String?) -> Unit,
) {
    val reasons = listOf(
        stringResource(MR.strings.chat_report_spam),
        stringResource(MR.strings.chat_report_harassment),
        stringResource(MR.strings.chat_report_hate),
        stringResource(MR.strings.chat_report_sexual),
        stringResource(MR.strings.chat_report_other),
    )
    var reason by remember(message.id) { mutableStateOf(reasons.first()) }
    var details by remember(message.id) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MR.strings.chat_report)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = stringResource(MR.strings.chat_report_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                reasons.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !reporting) { reason = option }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = reason == option,
                            onClick = { reason = option },
                            enabled = !reporting,
                        )
                        Text(
                            text = option,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = details,
                    onValueChange = {
                        if (it.length <= ChatRepository.MAX_REPORT_DETAILS_LENGTH) {
                            details = it
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(MR.strings.chat_report_details_hint)) },
                    maxLines = 3,
                    enabled = !reporting,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(reason, details.ifBlank { null }) },
                enabled = !reporting,
            ) {
                Text(stringResource(MR.strings.chat_report_send))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !reporting,
            ) {
                Text(stringResource(MR.strings.chat_report_cancel))
            }
        },
    )
}

@Composable
private fun ChatUnavailable(
    message: String,
    onRetry: () -> Unit,
    onDismiss: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRetry) {
                Text(stringResource(MR.strings.chat_retry))
            }
            onDismiss?.let {
                TextButton(onClick = it) {
                    Text(stringResource(MR.strings.chat_dismiss))
                }
            }
        }
    }
}

private val messageTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun formatMessageTime(timestamp: String): String = runCatching {
    Instant.parse(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(messageTimeFormatter)
}.getOrDefault("")
