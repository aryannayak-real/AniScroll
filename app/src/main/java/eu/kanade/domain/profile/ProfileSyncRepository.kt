package eu.kanade.domain.profile

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mihon.data.profile.AuthResult
import mihon.data.profile.ProfileInsertResult
import mihon.data.profile.ProfileLookupResult
import mihon.data.profile.SessionLoadResult
import mihon.data.profile.SupabaseAuthClient
import mihon.data.profile.SupabaseConfig
import mihon.data.profile.SupabaseProfileService
import mihon.data.profile.SupabaseSession
import mihon.data.profile.SupabaseSessionStore
import mihon.domain.profile.ProfileSyncFailure
import mihon.domain.profile.ProfileSyncState

/**
 * Links the single local visible ID to the current Supabase anonymous user.
 *
 * The Supabase user ID is the backend identity. The visible ID remains a public
 * handle and is never used as an authentication secret.
 */
class ProfileSyncRepository(
    private val config: SupabaseConfig,
    private val visibleUserIdRepository: VisibleUserIdRepository,
    private val sessionStore: SupabaseSessionStore,
    private val authClient: SupabaseAuthClient,
    private val profileService: SupabaseProfileService,
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
    private val syncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val mutex = Mutex()
    private val syncJobLock = Any()
    private var syncJob: Job? = null
    private val _state = MutableStateFlow(configurationState())
    val state: StateFlow<ProfileSyncState> = _state.asStateFlow()

    /**
     * Starts sync on an application-lifetime scope.
     *
     * Identity work must not be tied to a screen that can be dismissed while a
     * new anonymous user or refreshed token is being persisted.
     */
    fun requestSync(): Job? = synchronized(syncJobLock) {
        val activeJob = syncJob?.takeIf { it.isActive }
        if (_state.value == ProfileSyncState.Synced) {
            null
        } else if (activeJob != null) {
            activeJob
        } else {
            syncScope.launch {
                try {
                    ensureLinked()
                } catch (e: CancellationException) {
                    failIfSyncing()
                    throw e
                } catch (_: Throwable) {
                    fail(ProfileSyncFailure.Unexpected)
                }
            }.also { syncJob = it }
        }
    }

    suspend fun ensureLinked(): ProfileSyncState = mutex.withLock {
        withContext(NonCancellable) {
            try {
                ensureLinkedLocked()
            } catch (e: CancellationException) {
                failIfSyncing()
                throw e
            } catch (_: Throwable) {
                fail(ProfileSyncFailure.Unexpected)
            }
        }
    }

    private suspend fun ensureLinkedLocked(): ProfileSyncState {
        if (!config.isConfigured) {
            return setState(configurationState())
        }
        if (_state.value == ProfileSyncState.Synced) {
            return _state.value
        }

        val visibleId = when (val idState = visibleUserIdRepository.getOrCreate()) {
            is VisibleUserIdState.Available -> {
                if (!idState.isPersisted) {
                    return fail(ProfileSyncFailure.Storage)
                }
                idState.id.trim()
            }
            VisibleUserIdState.Loading,
            VisibleUserIdState.Unavailable -> return fail(ProfileSyncFailure.Storage)
        }

        if (visibleId.isEmpty() || visibleId.length > MAX_VISIBLE_ID_LENGTH) {
            return fail(ProfileSyncFailure.InvalidVisibleId)
        }

        _state.value = ProfileSyncState.Syncing

        val session = when (val stored = sessionStore.load()) {
            SessionLoadResult.Missing -> {
                when (val result = authClient.signUpAnonymously()) {
                    is AuthResult.Success -> {
                        if (!sessionStore.save(result.session)) {
                            return fail(ProfileSyncFailure.Storage)
                        }
                        result.session
                    }
                    AuthResult.InvalidSession -> return fail(ProfileSyncFailure.SessionExpired)
                    is AuthResult.Failure -> return fail(result.reason)
                }
            }

            SessionLoadResult.Invalid -> return fail(ProfileSyncFailure.Storage)

            is SessionLoadResult.Found -> {
                if (!stored.session.needsRefresh(nowEpochSeconds())) {
                    stored.session
                } else {
                    when (val refreshed = refreshSession(stored.session)) {
                        is SessionOutcome.Ready -> refreshed.session
                        is SessionOutcome.Failed -> return fail(refreshed.reason)
                    }
                }
            }
        }

        return syncProfile(session, visibleId)
    }

    private suspend fun syncProfile(
        initialSession: SupabaseSession,
        visibleId: String,
    ): ProfileSyncState {
        var session = initialSession
        var lookup = profileService.getOwnProfile(session.accessToken)

        if (lookup == ProfileLookupResult.Unauthorized) {
            when (val refreshed = refreshSession(session)) {
                is SessionOutcome.Ready -> {
                    session = refreshed.session
                    lookup = profileService.getOwnProfile(session.accessToken)
                }
                is SessionOutcome.Failed -> return fail(refreshed.reason)
            }
        }

        return when (lookup) {
            is ProfileLookupResult.Found -> stateForLookup(lookup, session, visibleId)

            ProfileLookupResult.Missing -> {
                var insert = profileService.insertVisibleId(session.accessToken, visibleId)
                if (insert == ProfileInsertResult.Unauthorized) {
                    when (val refreshed = refreshSession(session)) {
                        is SessionOutcome.Ready -> {
                            session = refreshed.session
                            insert = profileService.insertVisibleId(session.accessToken, visibleId)
                        }
                        is SessionOutcome.Failed -> return fail(refreshed.reason)
                    }
                }

                when (insert) {
                    is ProfileInsertResult.Created -> stateForInsert(insert, session, visibleId)
                    ProfileInsertResult.Conflict -> resolveConflict(session, visibleId)
                    ProfileInsertResult.Unauthorized -> fail(ProfileSyncFailure.SessionExpired)
                    is ProfileInsertResult.Failure -> fail(insert.reason)
                }
            }

            ProfileLookupResult.Unauthorized -> fail(ProfileSyncFailure.SessionExpired)
            is ProfileLookupResult.Failure -> fail(lookup.reason)
        }
    }

    private suspend fun resolveConflict(
        session: SupabaseSession,
        visibleId: String,
    ): ProfileSyncState {
        return when (val lookup = profileService.getOwnProfile(session.accessToken)) {
            is ProfileLookupResult.Found -> stateForLookup(lookup, session, visibleId)
            ProfileLookupResult.Missing -> fail(ProfileSyncFailure.Conflict)
            ProfileLookupResult.Unauthorized -> fail(ProfileSyncFailure.SessionExpired)
            is ProfileLookupResult.Failure -> fail(lookup.reason)
        }
    }

    private fun stateForLookup(
        lookup: ProfileLookupResult.Found,
        session: SupabaseSession,
        visibleId: String,
    ): ProfileSyncState {
        return if (lookup.userId != session.userId) {
            fail(ProfileSyncFailure.Server)
        } else if (lookup.visibleId == visibleId) {
            setState(ProfileSyncState.Synced)
        } else {
            fail(ProfileSyncFailure.Conflict)
        }
    }

    private fun stateForInsert(
        insert: ProfileInsertResult.Created,
        session: SupabaseSession,
        visibleId: String,
    ): ProfileSyncState {
        return if (insert.userId != session.userId) {
            fail(ProfileSyncFailure.Server)
        } else if (insert.visibleId != visibleId) {
            fail(ProfileSyncFailure.Conflict)
        } else {
            setState(ProfileSyncState.Synced)
        }
    }

    private suspend fun refreshSession(session: SupabaseSession): SessionOutcome {
        return when (val refreshed = authClient.refresh(session.refreshToken)) {
            is AuthResult.Success -> {
                if (refreshed.session.userId != session.userId) {
                    SessionOutcome.Failed(ProfileSyncFailure.Server)
                } else if (sessionStore.save(refreshed.session)) {
                    SessionOutcome.Ready(refreshed.session)
                } else {
                    SessionOutcome.Failed(ProfileSyncFailure.Storage)
                }
            }
            AuthResult.InvalidSession -> SessionOutcome.Failed(ProfileSyncFailure.SessionExpired)
            is AuthResult.Failure -> SessionOutcome.Failed(refreshed.reason)
        }
    }

    private fun configurationState(): ProfileSyncState {
        return when {
            config.isConfigured -> ProfileSyncState.LocalOnly
            config.isUnconfigured -> ProfileSyncState.Disabled
            else -> ProfileSyncState.Failed(ProfileSyncFailure.Configuration)
        }
    }

    private fun fail(reason: ProfileSyncFailure): ProfileSyncState =
        setState(ProfileSyncState.Failed(reason))

    /**
     * A cancellation can happen after [ProfileSyncState.Syncing] is published.
     * The exception is still propagated, but the visible state must not remain
     * stuck on "Syncing" for the life of the application.
     */
    private fun failIfSyncing() {
        if (_state.value == ProfileSyncState.Syncing) {
            fail(ProfileSyncFailure.Unexpected)
        }
    }

    private fun setState(state: ProfileSyncState): ProfileSyncState {
        _state.value = state
        return state
    }

    private sealed interface SessionOutcome {
        data class Ready(val session: SupabaseSession) : SessionOutcome

        data class Failed(val reason: ProfileSyncFailure) : SessionOutcome
    }

    private companion object {
        const val MAX_VISIBLE_ID_LENGTH = 64
    }
}
