package eu.kanade.tachiyomi.ui.profile

import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import eu.kanade.domain.profile.VisibleUserIdRepository
import eu.kanade.domain.profile.VisibleUserIdState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tachiyomi.core.common.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Loads the existing AniScroll identity for the Profile screen.
 *
 * The shared repository returns a stored ID unchanged and only creates a value
 * when no usable ID exists, matching the existing More-screen behavior.
 */
class ProfileScreenModel(
    private val visibleUserIdRepository: VisibleUserIdRepository = Injekt.get(),
) : ScreenModel {

    private val _visibleUserId = MutableStateFlow<VisibleUserIdState>(VisibleUserIdState.Loading)
    val visibleUserId: StateFlow<VisibleUserIdState> = _visibleUserId.asStateFlow()

    init {
        screenModelScope.launchIO {
            _visibleUserId.value = visibleUserIdRepository.getOrCreate()
        }
    }
}
