package mihon.data.profile

import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat

/**
 * Stores AniScroll profile identity data separately from the app's general
 * preferences.
 *
 * Values are written to [primary]. On the first read after upgrading, a missing
 * value is copied from [legacy] without removing the legacy copy. If that copy
 * fails, the readable legacy value is still returned for the current run.
 */
class ProfilePreferenceStore(
    private val primary: PreferenceStore,
    private val legacy: PreferenceStore,
) {

    fun readString(key: String): String? {
        val primaryValue = primary.getAll()[key]
        if (primaryValue != null) {
            val value = primaryValue.toString()
            if (value.isNotBlank()) {
                return value
            }
        }

        val legacyValue = legacy.getAll()[key]
        if (legacyValue == null) {
            return primaryValue?.toString()
        }

        val value = legacyValue.toString()
        if (value.isBlank()) {
            return value
        }

        try {
            if (!primary.setStringDurably(key, value)) {
                logcat(LogPriority.WARN) {
                    "Unable to migrate AniScroll profile data to dedicated storage; using legacy value"
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) {
                "Unable to migrate AniScroll profile data to dedicated storage; using legacy value"
            }
        }

        return value
    }

    fun writeStringDurably(key: String, value: String): Boolean {
        return primary.setStringDurably(key, value)
    }
}
