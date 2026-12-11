package eu.kanade.domain.profile

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import mihon.data.profile.ProfilePreferenceStore
import mihon.domain.profile.VisibleUserId
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.util.system.logcat

sealed interface VisibleUserIdState {
    data object Loading : VisibleUserIdState

    data class Available(
        val id: String,
        val isPersisted: Boolean = true,
    ) : VisibleUserIdState

    data object Unavailable : VisibleUserIdState
}

/**
 * Owns the single user-facing AniScroll ID.
 *
 * A stored nonblank value is always preserved, even if it does not match the
 * current generated format. Values are only generated when no usable value is
 * present. Reads are done through [ProfilePreferenceStore] so a wrong-typed
 * legacy value is preserved as text and storage failures never generate a new
 * ID.
 */
class VisibleUserIdRepository(
    private val preferenceStore: ProfilePreferenceStore,
    private val generateId: () -> String = { VisibleUserId.generate() },
) {

    private val mutex = Mutex()
    private var cachedId: String? = null
    private var persisted = false

    private val _state = MutableStateFlow<VisibleUserIdState>(VisibleUserIdState.Loading)
    val state: StateFlow<VisibleUserIdState> = _state.asStateFlow()

    suspend fun getOrCreate(): VisibleUserIdState = mutex.withLock {
        cachedId?.let { id ->
            if (!persisted) {
                persisted = persist(id)
            }
            return@withLock publish(VisibleUserIdState.Available(id, isPersisted = persisted))
        }

        val storedValue = try {
            readStoredValue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Unable to read the AniScroll user ID" }
            return@withLock publish(VisibleUserIdState.Unavailable)
        }

        if (!storedValue.isNullOrBlank()) {
            cachedId = storedValue
            persisted = true
            return@withLock publish(VisibleUserIdState.Available(storedValue))
        }

        val generatedId = generateId()
        cachedId = generatedId
        persisted = persist(generatedId)
        publish(VisibleUserIdState.Available(generatedId, isPersisted = persisted))
    }

    private fun publish(state: VisibleUserIdState): VisibleUserIdState {
        _state.value = state
        return state
    }

    private fun readStoredValue(): String? {
        return preferenceStore.readString(preferenceKey)
    }

    private fun persist(id: String): Boolean {
        return try {
            preferenceStore.writeStringDurably(preferenceKey, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e) { "Unable to save the AniScroll user ID" }
            false
        }
    }

    companion object {
        internal val preferenceKey: String = Preference.appStateKey("aniscroll_visible_user_id")
    }
}
