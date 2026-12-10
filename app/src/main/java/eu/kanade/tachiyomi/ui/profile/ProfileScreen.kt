package eu.kanade.tachiyomi.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.profile.ProfileScreenContent
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.copyToClipboard
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

class ProfileScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val copyLabel = stringResource(MR.strings.aniscroll_user_id_label)

        val screenModel = rememberScreenModel { ProfileScreenModel() }
        val visibleUserId by screenModel.visibleUserId.collectAsState()

        ProfileScreenContent(
            visibleUserId = visibleUserId,
            onBack = navigator::pop,
            onCopyId = { id -> context.copyToClipboard(copyLabel, id) },
        )
    }
}
