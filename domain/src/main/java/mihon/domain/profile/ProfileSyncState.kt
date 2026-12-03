package mihon.domain.profile

/**
 * Public sync state for the AniScroll identity.
 *
 * A non-synced state never means that the local visible ID was changed. The
 * visible ID is always preserved unless it is missing or blank.
 */
sealed interface ProfileSyncState {
    /** Supabase is not configured in this build. */
    data object Disabled : ProfileSyncState

    /** The local ID is usable, but it has not been linked yet. */
    data object LocalOnly : ProfileSyncState

    data object Syncing : ProfileSyncState

    /** The local ID is linked to the current Supabase anonymous user. */
    data object Synced : ProfileSyncState

    data class Failed(val reason: ProfileSyncFailure) : ProfileSyncState
}

enum class ProfileSyncFailure {
    Offline,
    Server,
    Configuration,
    Migration,
    Auth,
    Conflict,
    SessionExpired,
    InvalidVisibleId,
    Storage,
    Unexpected,
}
