package eu.kanade.presentation.more

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.kanade.domain.profile.VisibleUserIdState
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.domain.profile.ProfileSyncFailure
import mihon.domain.profile.ProfileSyncState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun MoreHeader(
    visibleUserId: VisibleUserIdState,
    profileSyncState: ProfileSyncState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 32.dp, bottom = 16.dp)
                .size(112.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.aniscroll_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(96.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            VisibleUserIdCard(
                visibleUserId = visibleUserId,
                profileSyncState = profileSyncState,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth(),
            )
        }

        HorizontalDivider(modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
private fun VisibleUserIdCard(
    visibleUserId: VisibleUserIdState,
    profileSyncState: ProfileSyncState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val copyLabel = stringResource(MR.strings.aniscroll_user_id_label)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        colors.surfaceContainerHigh,
                        colors.primaryContainer.copy(alpha = 0.42f),
                        colors.surfaceContainer,
                    ),
                ),
            )
            .drawBehind {
                val glowCenter = Offset(size.width * 0.88f, size.height * 0.05f)
                val glowRadius = maxOf(size.width, size.height) * 0.75f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.primary.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        center = glowCenter,
                        radius = glowRadius,
                    ),
                    center = glowCenter,
                    radius = glowRadius,
                )
            }
            .border(
                width = 1.dp,
                color = colors.primary.copy(alpha = 0.3f),
                shape = shape,
            )
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text(
                text = stringResource(MR.strings.aniscroll_player),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.SemiBold,
            )

            Spacer(Modifier.height(8.dp))

            when (visibleUserId) {
                VisibleUserIdState.Loading -> {
                    Text(
                        text = stringResource(MR.strings.aniscroll_user_id_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }

                VisibleUserIdState.Unavailable -> {
                    Text(
                        text = stringResource(MR.strings.aniscroll_user_id_unavailable),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(MR.strings.aniscroll_user_id_unavailable_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }

                is VisibleUserIdState.Available -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = visibleUserId.id,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp,
                            ),
                            color = colors.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = { context.copyToClipboard(copyLabel, visibleUserId.id) },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(MR.strings.action_copy_to_clipboard),
                                tint = colors.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ProfileSyncStatus(
                        state = profileSyncState,
                        syncedColor = colors.primary,
                        localColor = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileSyncStatus(
    state: ProfileSyncState,
    syncedColor: Color,
    localColor: Color,
) {
    val synced = state == ProfileSyncState.Synced
    val syncing = state == ProfileSyncState.Syncing
    val label = when {
        synced -> stringResource(MR.strings.aniscroll_user_id_synced)
        syncing -> stringResource(MR.strings.aniscroll_user_id_syncing)
        else -> stringResource(MR.strings.aniscroll_user_id_local_only)
    }
    val reason = when (state) {
        ProfileSyncState.Disabled -> stringResource(MR.strings.aniscroll_user_id_sync_disabled)
        ProfileSyncState.LocalOnly,
        ProfileSyncState.Syncing,
        ProfileSyncState.Synced -> null
        is ProfileSyncState.Failed -> when (state.reason) {
            ProfileSyncFailure.Offline -> stringResource(MR.strings.aniscroll_user_id_sync_offline)
            ProfileSyncFailure.Server -> stringResource(MR.strings.aniscroll_user_id_sync_server)
            ProfileSyncFailure.Configuration -> stringResource(MR.strings.aniscroll_user_id_sync_configuration)
            ProfileSyncFailure.Migration -> stringResource(MR.strings.aniscroll_user_id_sync_migration)
            ProfileSyncFailure.Auth -> stringResource(MR.strings.aniscroll_user_id_sync_auth)
            ProfileSyncFailure.Conflict -> stringResource(MR.strings.aniscroll_user_id_sync_conflict)
            ProfileSyncFailure.SessionExpired -> stringResource(MR.strings.aniscroll_user_id_sync_session_expired)
            ProfileSyncFailure.InvalidVisibleId -> stringResource(MR.strings.aniscroll_user_id_sync_invalid)
            ProfileSyncFailure.Storage -> stringResource(MR.strings.aniscroll_user_id_sync_storage)
            ProfileSyncFailure.Unexpected -> stringResource(MR.strings.aniscroll_user_id_sync_unexpected)
        }
    }

    if (syncing) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = localColor,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = localColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
    } else {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (synced) syncedColor else localColor,
            fontWeight = FontWeight.SemiBold,
        )
    }
    reason?.let {
        Spacer(Modifier.height(2.dp))
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = localColor,
        )
    }
}
