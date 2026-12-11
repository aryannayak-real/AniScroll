package eu.kanade.tachiyomi.ui.chat

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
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
            onDraftChange = screenModel::updateDraft,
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
    onDraftChange: (String) -> Unit,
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
                subtitle = state.currentRoom?.description?.takeIf { it.isNotBlank() }
                    ?: stringResource(MR.strings.chat_community),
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
                    onDraftChange = onDraftChange,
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
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 480.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Box(
                        modifier = Modifier.size(68.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "AS",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))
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

                Spacer(Modifier.height(24.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_respect))
                        ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_spam))
                        ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_spoilers))
                        ChatWelcomeRule(stringResource(MR.strings.chat_welcome_rule_report))
                    }
                }

                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = onContinue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = stringResource(MR.strings.chat_welcome_continue),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatWelcomeRule(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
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
    onDraftChange: (String) -> Unit,
    onDelete: (String) -> Unit,
    onReport: (String, String, String?) -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    var reportTarget by remember { mutableStateOf<ChatMessage?>(null) }
    val listState = rememberLazyListState()
    val imeVisible = WindowInsets.isImeVisible
    val timeline = remember(state.messages) { buildChatTimeline(state.messages) }

    LaunchedEffect(state.messages.size, imeVisible) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        ChatStatusBar(state)

        if (state.rooms.size > 1) {
            RoomSelector(
                rooms = state.rooms,
                selectedRoomId = state.roomId,
                enabled = !state.loadingMessages,
                onSelectRoom = onSelectRoom,
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.loadingMessages -> LoadingScreen()
                state.messages.isEmpty() -> ChatEmptyState()
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    items(timeline, key = { it.message.id }) { item ->
                        ChatTimelineRow(
                            item = item,
                            own = item.message.senderId == state.profile?.id,
                            reported = item.message.id in state.reportedMessageIds,
                            onDelete = { onDelete(item.message.id) },
                            onReport = { reportTarget = item.message },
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
            draft = state.draft,
            sending = state.sending,
            enabled = !state.loadingMessages,
            onDraftChange = onDraftChange,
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
private fun ChatStatusBar(state: ChatUiState) {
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
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = statusColor.copy(alpha = 0.11f),
            contentColor = statusColor,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor),
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Spacer(Modifier.weight(1f))

        state.profile?.let { profile ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Text(
                    text = profile.visibleUserId,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ChatEmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Box(
                modifier = Modifier.size(62.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "AS",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(MR.strings.chat_empty_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(MR.strings.chat_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ChatTimelineRow(
    item: ChatTimelineItem,
    own: Boolean,
    reported: Boolean,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (item.showHeader) 14.dp else 4.dp),
    ) {
        item.date?.let { date ->
            ChatDateDivider(dateLabel(date))
        }
        MessageBubble(
            message = item.message,
            own = own,
            reported = reported,
            showHeader = item.showHeader,
            onDelete = onDelete,
            onReport = onReport,
        )
    }
}

@Composable
private fun ChatDateDivider(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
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
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rooms, key = { it.id }) { room ->
            val selected = room.id == selectedRoomId
            Surface(
                modifier = Modifier.clickable(enabled = enabled) { onSelectRoom(room.id) },
                shape = RoundedCornerShape(50),
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            ) {
                Text(
                    text = room.name,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    own: Boolean,
    reported: Boolean,
    showHeader: Boolean,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    val senderName = if (own) {
        stringResource(MR.strings.chat_you)
    } else {
        message.sender?.displayName ?: "Reader"
    }
    val avatarColor = senderAvatarColor(message.senderId)
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (own) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!own) {
            if (showHeader) {
                ChatAvatar(
                    name = senderName,
                    color = avatarColor,
                )
            } else {
                Spacer(Modifier.width(36.dp))
            }
            Spacer(Modifier.width(8.dp))
        }

        Column(
            modifier = Modifier.fillMaxWidth(0.86f),
            horizontalAlignment = if (own) Alignment.End else Alignment.Start,
        ) {
            if (showHeader) {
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
                }
                Spacer(Modifier.height(4.dp))
            }

            Surface(
                shape = bubbleShape(own = own, grouped = !showHeader),
                color = if (own) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (own) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = if (own) {
                    null
                } else {
                    BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )
                },
            ) {
                Column(
                    modifier = Modifier.padding(
                        start = 13.dp,
                        top = 9.dp,
                        end = 6.dp,
                        bottom = 5.dp,
                    ),
                ) {
                    Text(
                        text = message.body,
                        modifier = Modifier.padding(end = 7.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text(
                            text = formatMessageTime(message.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (own) {
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.62f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                            },
                        )
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = stringResource(MR.strings.chat_message_options),
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                if (own) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(MR.strings.chat_delete)) },
                                        onClick = {
                                            menuExpanded = false
                                            onDelete()
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Delete,
                                                contentDescription = null,
                                            )
                                        },
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (reported) {
                                                        MR.strings.chat_reported
                                                    } else {
                                                        MR.strings.chat_report
                                                    },
                                                ),
                                            )
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onReport()
                                        },
                                        enabled = !reported,
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Flag,
                                                contentDescription = null,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatAvatar(
    name: String,
    color: Color,
) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.16f),
        contentColor = color,
    ) {
        Box(
            modifier = Modifier.size(36.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private fun bubbleShape(own: Boolean, grouped: Boolean): RoundedCornerShape {
    val large = 18.dp
    val small = 5.dp
    return if (own) {
        RoundedCornerShape(
            topStart = large,
            topEnd = if (grouped) small else large,
            bottomStart = large,
            bottomEnd = small,
        )
    } else {
        RoundedCornerShape(
            topStart = if (grouped) small else large,
            topEnd = large,
            bottomStart = small,
            bottomEnd = large,
        )
    }
}

@Composable
private fun ChatComposer(
    draft: String,
    sending: Boolean,
    enabled: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
) {
    fun submit() {
        val message = draft.trim()
        if (message.isEmpty() || sending || !enabled) return
        // The draft is cleared only once the message is actually stored, so a failed
        // send leaves the text in the composer instead of discarding it.
        onSend(message)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
    ) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    if (it.length <= ChatRepository.MAX_MESSAGE_LENGTH) {
                        onDraftChange(it)
                    }
                },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(MR.strings.chat_message_hint)) },
                shape = RoundedCornerShape(24.dp),
                maxLines = 5,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = { submit() },
                enabled = enabled && !sending && draft.isNotBlank(),
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(16.dp),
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

private data class ChatTimelineItem(
    val message: ChatMessage,
    val showHeader: Boolean,
    val date: LocalDate?,
)

private fun buildChatTimeline(messages: List<ChatMessage>): List<ChatTimelineItem> {
    var previous: ChatMessage? = null
    var previousDate: LocalDate? = null

    return messages.map { message ->
        val previousMessage = previous
        val date = parseInstant(message.createdAt)
            ?.atZone(ZoneId.systemDefault())
            ?.toLocalDate()
        val newDay = date != null && date != previousDate
        val showHeader = previousMessage == null ||
            previousMessage.senderId != message.senderId ||
            newDay ||
            isLongGap(previousMessage, message)

        ChatTimelineItem(
            message = message,
            showHeader = showHeader,
            date = date.takeIf { newDay },
        ).also {
            previous = message
            if (date != null) {
                previousDate = date
            }
        }
    }
}

private fun isLongGap(previous: ChatMessage, current: ChatMessage): Boolean {
    val previousTime = parseInstant(previous.createdAt) ?: return true
    val currentTime = parseInstant(current.createdAt) ?: return true
    return Duration.between(previousTime, currentTime).toMinutes() > 5
}

private fun parseInstant(timestamp: String): Instant? = runCatching {
    Instant.parse(timestamp)
}.getOrNull()

@Composable
private fun dateLabel(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> stringResource(MR.strings.chat_today)
        today.minusDays(1) -> stringResource(MR.strings.chat_yesterday)
        else -> chatDateFormatter.format(date)
    }
}

@Composable
private fun senderAvatarColor(seed: String): Color {
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.error,
    )
    return palette[(seed.hashCode() and Int.MAX_VALUE) % palette.size]
}

private val messageTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val chatDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")

private fun formatMessageTime(timestamp: String): String = runCatching {
    Instant.parse(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(messageTimeFormatter)
}.getOrDefault("")
