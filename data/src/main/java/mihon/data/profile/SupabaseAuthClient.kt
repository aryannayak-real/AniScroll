package mihon.data.profile

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import mihon.domain.profile.ProfileSyncFailure
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

sealed interface AuthResult {
    data class Success(val session: SupabaseSession) : AuthResult

    /** The refresh token is expired, revoked, or otherwise unusable. */
    data object InvalidSession : AuthResult

    data class Failure(val reason: ProfileSyncFailure) : AuthResult
}

/**
 * Minimal Supabase Auth client for anonymous users.
 *
 * This client intentionally does not use NetworkHelper: that client has
 * request/header logging and a cookie jar, both of which are unsuitable for
 * bearer and refresh tokens.
 */
class SupabaseAuthClient(
    private val config: SupabaseConfig,
    private val client: OkHttpClient,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        exceptionsWithDebugInfo = false
    },
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    suspend fun signUpAnonymously(): AuthResult = withContext(Dispatchers.IO) {
        execute(invalidSessionStatuses = emptySet()) {
            Request.Builder()
                .url(config.authUrl("/signup"))
                .header("apikey", config.publishableKey)
                .header("Content-Type", JSON_MEDIA_TYPE.toString())
                .post("{}".toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }
    }

    suspend fun refresh(refreshToken: String): AuthResult = withContext(Dispatchers.IO) {
        execute(invalidSessionStatuses = setOf(400, 401, 403)) {
            val payload = json.encodeToString(RefreshRequest(refreshToken))
            Request.Builder()
                .url(config.authUrl("/token?grant_type=refresh_token"))
                .header("apikey", config.publishableKey)
                .header("Content-Type", JSON_MEDIA_TYPE.toString())
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }
    }

    private fun execute(
        invalidSessionStatuses: Set<Int>,
        requestFactory: () -> Request,
    ): AuthResult {
        if (!config.isConfigured) {
            return AuthResult.Failure(ProfileSyncFailure.Configuration)
        }

        return try {
            val request = requestFactory()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return AuthResult.httpFailure(response.code, invalidSessionStatuses)
                }

                val body = response.body.string()
                val auth = json.decodeFromString<AuthResponse>(body)
                val expiresAt = auth.expiresAt
                    ?: nowEpochSeconds() + (auth.expiresIn ?: DEFAULT_EXPIRES_IN_SECONDS)

                if (
                    auth.accessToken.isBlank() ||
                    auth.refreshToken.isBlank() ||
                    auth.user.id.isBlank()
                ) {
                    return AuthResult.Failure(ProfileSyncFailure.Server)
                }

                AuthResult.Success(
                    SupabaseSession(
                        accessToken = auth.accessToken,
                        refreshToken = auth.refreshToken,
                        expiresAtEpochSeconds = expiresAt,
                        userId = auth.user.id,
                        isAnonymous = auth.user.isAnonymous,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            AuthResult.Failure(ProfileSyncFailure.Offline)
        } catch (_: SerializationException) {
            AuthResult.Failure(ProfileSyncFailure.Server)
        } catch (_: IllegalArgumentException) {
            AuthResult.Failure(ProfileSyncFailure.Configuration)
        } catch (_: Throwable) {
            AuthResult.Failure(ProfileSyncFailure.Unexpected)
        }
    }

    private fun httpFailure(code: Int, invalidSessionStatuses: Set<Int>): AuthResult {
        return when {
            code in invalidSessionStatuses -> AuthResult.InvalidSession
            code == 429 || code >= 500 -> AuthResult.Failure(ProfileSyncFailure.Server)
            code in 400..499 -> AuthResult.Failure(ProfileSyncFailure.Auth)
            else -> AuthResult.Failure(ProfileSyncFailure.Server)
        }
    }

    @Serializable
    private data class RefreshRequest(
        @SerialName("refresh_token")
        val refreshToken: String,
    )

    @Serializable
    private data class AuthResponse(
        @SerialName("access_token")
        val accessToken: String,
        @SerialName("refresh_token")
        val refreshToken: String,
        @SerialName("expires_in")
        val expiresIn: Long? = null,
        @SerialName("expires_at")
        val expiresAt: Long? = null,
        val user: AuthUser,
    )

    @Serializable
    private data class AuthUser(
        val id: String,
        @SerialName("is_anonymous")
        val isAnonymous: Boolean = false,
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val DEFAULT_EXPIRES_IN_SECONDS = 3600L
    }
}
