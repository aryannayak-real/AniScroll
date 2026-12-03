package mihon.data.profile

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Runtime Supabase configuration.
 *
 * Only the project URL and publishable key belong here. A service-role or
 * secret key must never be shipped in the Android app.
 */
data class SupabaseConfig(
    val url: String,
    val publishableKey: String,
) {
    private val parsedUrl = url.trim().toHttpUrlOrNull()
    private val normalizedUrl: String = parsedUrl
        ?.takeIf { it.query == null && it.fragment == null }
        ?.toString()
        ?.trimEnd('/')
        .orEmpty()

    val isConfigured: Boolean
        get() = normalizedUrl.isNotEmpty() && publishableKey.isNotBlank()

    /**
     * No configuration was provided at all, which is an intentional local-only build.
     */
    val isUnconfigured: Boolean
        get() = url.isBlank() && publishableKey.isBlank()

    fun authUrl(path: String): String = "$normalizedUrl/auth/v1$path"

    fun restUrl(path: String): String = "$normalizedUrl/rest/v1$path"
}
