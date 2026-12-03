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

sealed interface ProfileLookupResult {
    data class Found(val userId: String, val visibleId: String) : ProfileLookupResult

    data object Missing : ProfileLookupResult

    data object Unauthorized : ProfileLookupResult

    data class Failure(val reason: ProfileSyncFailure) : ProfileLookupResult
}

sealed interface ProfileInsertResult {
    data class Created(val userId: String, val visibleId: String) : ProfileInsertResult

    /** The visible ID is already linked to another account. */
    data object Conflict : ProfileInsertResult

    data object Unauthorized : ProfileInsertResult

    data class Failure(val reason: ProfileSyncFailure) : ProfileInsertResult
}

/**
 * PostgREST profile access for the current Supabase user.
 *
 * `user_id` is deliberately never sent by the client. The database assigns it
 * from `auth.uid()` and RLS enforces ownership.
 */
class SupabaseProfileService(
    private val config: SupabaseConfig,
    private val client: OkHttpClient,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        exceptionsWithDebugInfo = false
    },
) {
    suspend fun getOwnProfile(accessToken: String): ProfileLookupResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext ProfileLookupResult.Failure(ProfileSyncFailure.Configuration)
        }

        try {
            val request = Request.Builder()
                .url(config.restUrl("/profiles?select=user_id,visible_id&limit=1"))
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val rows = json.decodeFromString<List<ProfileRow>>(response.body.string())
                        val row = rows.firstOrNull()
                            ?: return@withContext ProfileLookupResult.Missing
                        ProfileLookupResult.Found(
                            userId = row.userId,
                            visibleId = row.visibleId,
                        )
                    }
                    response.code == 401 || response.code == 403 -> ProfileLookupResult.Unauthorized
                    response.code == 404 -> ProfileLookupResult.Failure(ProfileSyncFailure.Migration)
                    response.code == 429 || response.code >= 500 -> {
                        ProfileLookupResult.Failure(ProfileSyncFailure.Server)
                    }
                    else -> ProfileLookupResult.Failure(ProfileSyncFailure.Server)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ProfileLookupResult.Failure(ProfileSyncFailure.Offline)
        } catch (_: SerializationException) {
            ProfileLookupResult.Failure(ProfileSyncFailure.Server)
        } catch (_: IllegalArgumentException) {
            ProfileLookupResult.Failure(ProfileSyncFailure.Configuration)
        } catch (_: Throwable) {
            ProfileLookupResult.Failure(ProfileSyncFailure.Unexpected)
        }
    }

    suspend fun insertVisibleId(
        accessToken: String,
        visibleId: String,
    ): ProfileInsertResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext ProfileInsertResult.Failure(ProfileSyncFailure.Configuration)
        }

        try {
            val payload = json.encodeToString(InsertProfileRequest(visibleId))
            val request = Request.Builder()
                .url(config.restUrl("/profiles?select=user_id,visible_id"))
                .header("apikey", config.publishableKey)
                .header("Authorization", "Bearer $accessToken")
                .header("Content-Type", JSON_MEDIA_TYPE.toString())
                .header("Prefer", "return=representation")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> {
                        val rows = json.decodeFromString<List<ProfileRow>>(response.body.string())
                        val row = rows.firstOrNull()
                            ?: return@withContext ProfileInsertResult.Failure(ProfileSyncFailure.Server)
                        if (row.visibleId != visibleId) {
                            ProfileInsertResult.Conflict
                        } else {
                            ProfileInsertResult.Created(
                                userId = row.userId,
                                visibleId = row.visibleId,
                            )
                        }
                    }
                    response.code == 409 -> ProfileInsertResult.Conflict
                    response.code == 401 || response.code == 403 -> ProfileInsertResult.Unauthorized
                    response.code == 404 -> ProfileInsertResult.Failure(ProfileSyncFailure.Migration)
                    response.code == 429 || response.code >= 500 -> {
                        ProfileInsertResult.Failure(ProfileSyncFailure.Server)
                    }
                    else -> ProfileInsertResult.Failure(ProfileSyncFailure.Server)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ProfileInsertResult.Failure(ProfileSyncFailure.Offline)
        } catch (_: SerializationException) {
            ProfileInsertResult.Failure(ProfileSyncFailure.Server)
        } catch (_: IllegalArgumentException) {
            ProfileInsertResult.Failure(ProfileSyncFailure.Configuration)
        } catch (_: Throwable) {
            ProfileInsertResult.Failure(ProfileSyncFailure.Unexpected)
        }
    }

    @Serializable
    private data class InsertProfileRequest(
        @SerialName("visible_id")
        val visibleId: String,
    )

    @Serializable
    private data class ProfileRow(
        @SerialName("user_id")
        val userId: String,
        @SerialName("visible_id")
        val visibleId: String,
    )

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
