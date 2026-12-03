package mihon.data.profile

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat

sealed interface SessionLoadResult {
    data object Missing : SessionLoadResult

    /** A nonblank session exists but cannot be read safely. */
    data object Invalid : SessionLoadResult

    data class Found(val session: SupabaseSession) : SessionLoadResult
}

/**
 * Stores the anonymous Supabase session in app-private preferences.
 *
 * The key uses the app-state prefix, so backup creation excludes it along with
 * the local visible ID.
 */
class SupabaseSessionStore(
    private val preferenceStore: PreferenceStore,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        // Decoding errors must never include the encoded session, which contains tokens.
        exceptionsWithDebugInfo = false
    }

    fun load(): SessionLoadResult {
        val stored = try {
            preferenceStore.getAll()[preferenceKey]
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            logcat(LogPriority.ERROR) { "Unable to read the AniScroll sync session" }
            return SessionLoadResult.Invalid
        } ?: return SessionLoadResult.Missing

        val raw = stored as? String ?: return SessionLoadResult.Invalid
        // A present but blank value is corrupt, not the same as never having a
        // session. Treating it as missing would silently create a new user.
        if (raw.isBlank()) return SessionLoadResult.Invalid

        return try {
            SessionLoadResult.Found(json.decodeFromString<SupabaseSession>(raw))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Do not log the throwable: serialization exceptions can contain the input JSON.
            logcat(LogPriority.ERROR) { "Unable to parse the AniScroll sync session" }
            SessionLoadResult.Invalid
        }
    }

    fun save(session: SupabaseSession): Boolean {
        val encoded = try {
            json.encodeToString(session)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            logcat(LogPriority.ERROR) { "Unable to encode the AniScroll sync session" }
            return false
        }

        return try {
            preferenceStore.setStringDurably(preferenceKey, encoded)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            logcat(LogPriority.ERROR) { "Unable to save the AniScroll sync session" }
            false
        }
    }

    companion object {
        internal val preferenceKey: String = Preference.appStateKey("aniscroll_supabase_session_v1")
    }
}
