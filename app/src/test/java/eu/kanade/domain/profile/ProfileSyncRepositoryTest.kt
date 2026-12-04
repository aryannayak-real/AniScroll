package eu.kanade.domain.profile

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import mihon.data.profile.ProfilePreferenceStore
import mihon.data.profile.SessionLoadResult
import mihon.data.profile.SupabaseAuthClient
import mihon.data.profile.SupabaseConfig
import mihon.data.profile.SupabaseProfileService
import mihon.data.profile.SupabaseSession
import mihon.data.profile.SupabaseSessionStore
import mihon.domain.profile.ProfileSyncFailure
import mihon.domain.profile.ProfileSyncState
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.io.IOException

class ProfileSyncRepositoryTest {

    private val config = SupabaseConfig(
        url = "https://example.supabase.co",
        publishableKey = "sb_publishable_test",
    )
    private val now = 1_000L

    @Test
    fun `anonymous sign-up links the local id and persists the session`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(200, authBody())
        server.reply(200, "[]")
        server.reply(201, profileBody("legacy-id-123"))

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Synced

        server.requests.map { it.url.encodedPath } shouldBe listOf(
            "/auth/v1/signup",
            "/rest/v1/profiles",
            "/rest/v1/profiles",
        )
        server.requests[0].header("apikey") shouldBe config.publishableKey
        server.requests[1].header("Authorization") shouldBe "Bearer access-token"

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
        sessionStore(store).load().shouldBeInstanceOf<SessionLoadResult.Found>()
    }

    @Test
    fun `request sync runs on the repository scope`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(200, authBody())
        server.reply(200, "[]")
        server.reply(201, profileBody("legacy-id-123"))

        val repository = repository(store, server)
        repository.requestSync()?.join()

        repository.state.value shouldBe ProfileSyncState.Synced
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `stored session is reused without another anonymous sign-up`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val firstServer = FakeSupabaseServer()
        firstServer.reply(200, authBody())
        firstServer.reply(200, "[]")
        firstServer.reply(201, profileBody("legacy-id-123"))
        repository(store, firstServer).ensureLinked() shouldBe ProfileSyncState.Synced

        val secondServer = FakeSupabaseServer()
        secondServer.reply(200, profileBody("legacy-id-123"))
        repository(store, secondServer).ensureLinked() shouldBe ProfileSyncState.Synced

        secondServer.requests.map { it.url.encodedPath } shouldBe listOf("/rest/v1/profiles")
    }

    @Test
    fun `legacy session is migrated and reused`() = runBlocking {
        val primary = ProfileFakePreferenceStore(
            mapOf(VisibleUserIdRepository.preferenceKey to "legacy-id-123"),
        )
        val legacy = ProfileFakePreferenceStore()
        SupabaseSessionStore(legacy.asProfileStore()).save(
            SupabaseSession(
                accessToken = "access-token",
                refreshToken = "refresh-token",
                expiresAtEpochSeconds = 3_000,
                userId = "user-1",
                isAnonymous = true,
            ),
        )
        val server = FakeSupabaseServer()
        server.reply(200, profileBody("legacy-id-123"))

        val repository = repository(ProfilePreferenceStore(primary, legacy), server)
        repository.ensureLinked() shouldBe ProfileSyncState.Synced

        server.requests.map { it.url.encodedPath } shouldBe listOf("/rest/v1/profiles")
        primary.values[SupabaseSessionKey] shouldBe legacy.values[SupabaseSessionKey]
        legacy.values[SupabaseSessionKey] shouldBe primary.values[SupabaseSessionKey]
    }

    @Test
    fun `invalid legacy session is not replaced and does not sign up`() = runBlocking {
        val primary = ProfileFakePreferenceStore(
            mapOf(VisibleUserIdRepository.preferenceKey to "legacy-id-123"),
        )
        val legacy = ProfileFakePreferenceStore(
            mapOf(SupabaseSessionKey to "{not-json"),
        )
        val server = FakeSupabaseServer()

        val repository = repository(ProfilePreferenceStore(primary, legacy), server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Storage)

        server.requests shouldBe emptyList()
        primary.values[SupabaseSessionKey] shouldBe "{not-json"
        legacy.values[SupabaseSessionKey] shouldBe "{not-json"
    }

    @Test
    fun `expired session refreshes and persists rotated tokens`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        sessionStore(store).save(
            SupabaseSession(
                accessToken = "old-access",
                refreshToken = "old-refresh",
                expiresAtEpochSeconds = 0,
                userId = "user-1",
                isAnonymous = true,
            ),
        )
        val server = FakeSupabaseServer()
        server.reply(200, authBody(accessToken = "new-access", refreshToken = "new-refresh", expiresAt = 3_000))
        server.reply(200, profileBody("legacy-id-123"))

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Synced

        val session = (sessionStore(store).load() as SessionLoadResult.Found).session
        session.accessToken shouldBe "new-access"
        session.refreshToken shouldBe "new-refresh"
        server.requests.map { it.url.encodedPath } shouldBe listOf(
            "/auth/v1/token",
            "/rest/v1/profiles",
        )
    }

    @Test
    fun `invalid refresh token does not create a new anonymous user`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        sessionStore(store).save(
            SupabaseSession(
                accessToken = "old-access",
                refreshToken = "revoked-refresh",
                expiresAtEpochSeconds = 0,
                userId = "user-1",
                isAnonymous = true,
            ),
        )
        val server = FakeSupabaseServer()
        server.reply(401, """{"error":"invalid_grant"}""")

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.SessionExpired)

        server.requests.map { it.url.encodedPath } shouldBe listOf("/auth/v1/token")
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `visible id conflict keeps the local id and session`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(200, authBody())
        server.reply(200, "[]")
        server.reply(409, """{"code":"23505"}""")
        server.reply(200, "[]")

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Conflict)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
        sessionStore(store).load().shouldBeInstanceOf<SessionLoadResult.Found>()
    }

    @Test
    fun `existing profile with another visible id is a conflict`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(200, authBody())
        server.reply(200, profileBody("different-id"))

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Conflict)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `offline sign-up leaves the local id unchanged`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.fail(IOException("offline"))

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Offline)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
        sessionStore(store).load() shouldBe SessionLoadResult.Missing
    }

    @Test
    fun `oversized legacy id is never sent`() = runBlocking {
        val store = storeWithId("x".repeat(65))
        val server = FakeSupabaseServer()

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.InvalidVisibleId)

        server.requests shouldBe emptyList()
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "x".repeat(65)
    }

    @Test
    fun `corrupt stored session is not replaced`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        store.values[SupabaseSessionKey] = "{not-json"
        val server = FakeSupabaseServer()

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Storage)

        server.requests shouldBe emptyList()
        store.values[SupabaseSessionKey] shouldBe "{not-json"
    }

    @Test
    fun `blank stored session is corrupt and does not sign up`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        store.values[SupabaseSessionKey] = "   "
        val server = FakeSupabaseServer()

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Storage)

        server.requests shouldBe emptyList()
        store.values[SupabaseSessionKey] shouldBe "   "
    }

    @Test
    fun `cancellation after syncing does not leave the state stuck`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.fail(CancellationException("cancelled"))

        val repository = repository(store, server)
        val result = runCatching { repository.ensureLinked() }

        result.exceptionOrNull().shouldBeInstanceOf<CancellationException>()
        repository.state.value shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Unexpected)
    }

    @Test
    fun `malformed configuration fails safely without a request`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        val repository = repository(
            store = store,
            server = server,
            config = config.copy(url = "not a valid url"),
        )

        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Configuration)

        server.requests shouldBe emptyList()
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `server failure is reported separately from offline`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(503, """{"error":"unavailable"}""")

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Server)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `auth rejection is reported separately from offline`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(400, """{"error":"anonymous sign-ins disabled"}""")

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Auth)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `missing profiles table is reported as a migration failure`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        sessionStore(store).save(
            SupabaseSession(
                accessToken = "access-token",
                refreshToken = "refresh-token",
                expiresAtEpochSeconds = 3_000,
                userId = "user-1",
                isAnonymous = true,
            ),
        )
        val server = FakeSupabaseServer()
        server.reply(404, """{"code":"PGRST205"}""")

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Migration)

        server.requests.map { it.url.encodedPath } shouldBe listOf("/rest/v1/profiles")
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `profile returned for another user id is rejected`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(200, authBody())
        server.reply(200, profileBody("legacy-id-123", userId = "user-2"))

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Server)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `empty insert representation is rejected`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        server.reply(200, authBody())
        server.reply(200, "[]")
        server.reply(201, "[]")

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Server)

        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `insert unauthorized refreshes and retries once`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        sessionStore(store).save(
            SupabaseSession(
                accessToken = "old-access",
                refreshToken = "old-refresh",
                expiresAtEpochSeconds = 3_000,
                userId = "user-1",
                isAnonymous = true,
            ),
        )
        val server = FakeSupabaseServer()
        server.reply(200, "[]")
        server.reply(401, """{"message":"jwt expired"}""")
        server.reply(200, authBody(accessToken = "new-access", refreshToken = "new-refresh", expiresAt = 5_000))
        server.reply(201, profileBody("legacy-id-123"))

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Synced

        val session = (sessionStore(store).load() as SessionLoadResult.Found).session
        session.accessToken shouldBe "new-access"
        session.refreshToken shouldBe "new-refresh"
        server.requests.map { it.url.encodedPath } shouldBe listOf(
            "/rest/v1/profiles",
            "/rest/v1/profiles",
            "/auth/v1/token",
            "/rest/v1/profiles",
        )
    }

    @Test
    fun `new id is not synced when persistence fails`() = runBlocking {
        val store = ProfileFakePreferenceStore().apply {
            durableWriteFailure = IllegalStateException("disk full")
        }
        val server = FakeSupabaseServer()

        val repository = repository(store, server) {
            "AS-0000-0000-0000-0009"
        }
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Storage)

        server.requests shouldBe emptyList()
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe null
    }

    @Test
    fun `session save failure stops sync and keeps the local id`() = runBlocking {
        val store = storeWithId("legacy-id-123").apply {
            durableWriteFailure = IllegalStateException("disk full")
        }
        val server = FakeSupabaseServer()
        server.reply(200, authBody())

        val repository = repository(store, server)
        repository.ensureLinked() shouldBe ProfileSyncState.Failed(ProfileSyncFailure.Storage)

        server.requests.map { it.url.encodedPath } shouldBe listOf("/auth/v1/signup")
        store.values[VisibleUserIdRepository.preferenceKey] shouldBe "legacy-id-123"
    }

    @Test
    fun `missing configuration stays local-only`() = runBlocking {
        val store = storeWithId("legacy-id-123")
        val server = FakeSupabaseServer()
        val repository = repository(
            store = store,
            server = server,
            config = SupabaseConfig(url = "", publishableKey = ""),
        )

        repository.ensureLinked() shouldBe ProfileSyncState.Disabled

        server.requests shouldBe emptyList()
    }

    private fun repository(
        store: ProfileFakePreferenceStore,
        server: FakeSupabaseServer,
        config: SupabaseConfig = this.config,
        idGenerator: () -> String = { error("A stored id must not be replaced") },
    ): ProfileSyncRepository = repository(
        store = store.asProfileStore(),
        server = server,
        config = config,
        idGenerator = idGenerator,
    )

    private fun repository(
        store: ProfilePreferenceStore,
        server: FakeSupabaseServer,
        config: SupabaseConfig = this.config,
        idGenerator: () -> String = { error("A stored id must not be replaced") },
    ): ProfileSyncRepository {
        val client = OkHttpClient.Builder()
            .addInterceptor(server)
            .build()
        return ProfileSyncRepository(
            config = config,
            visibleUserIdRepository = VisibleUserIdRepository(store, idGenerator),
            sessionStore = SupabaseSessionStore(store),
            authClient = SupabaseAuthClient(
                config = config,
                client = client,
                nowEpochSeconds = { now },
            ),
            profileService = SupabaseProfileService(
                config = config,
                client = client,
            ),
            nowEpochSeconds = { now },
        )
    }

    private fun sessionStore(store: ProfileFakePreferenceStore) =
        SupabaseSessionStore(store.asProfileStore())

    private fun ProfileFakePreferenceStore.asProfileStore(): ProfilePreferenceStore =
        ProfilePreferenceStore(this, ProfileFakePreferenceStore())

    private fun storeWithId(id: String) = ProfileFakePreferenceStore(
        mapOf(VisibleUserIdRepository.preferenceKey to id),
    )

    private fun authBody(
        accessToken: String = "access-token",
        refreshToken: String = "refresh-token",
        expiresAt: Long = 2_000L,
        userId: String = "user-1",
    ): String {
        return """
            {
              "access_token": "$accessToken",
              "refresh_token": "$refreshToken",
              "expires_at": $expiresAt,
              "user": {
                "id": "$userId",
                "is_anonymous": true
              }
            }
        """.trimIndent()
    }

    private fun profileBody(visibleId: String, userId: String = "user-1"): String {
        return """[{"user_id":"$userId","visible_id":"$visibleId"}]"""
    }

    private companion object {
        const val SupabaseSessionKey = "__APP_STATE_aniscroll_supabase_session_v1"
    }
}

private class FakeSupabaseServer : Interceptor {
    private val replies = ArrayDeque<Reply>()
    val requests = mutableListOf<Request>()

    fun reply(code: Int, body: String) {
        replies += Reply(code = code, body = body)
    }

    fun fail(throwable: Throwable) {
        replies += Reply(code = 500, body = "", throwable = throwable)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        requests += request
        val reply = replies.removeFirstOrNull()
            ?: error("Unexpected request: ${request.method} ${request.url}")

        reply.throwable?.let { throw it }

        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(reply.code)
            .message("Test response")
            .body(reply.body.toResponseBody(JsonMediaType))
            .build()
    }

    private data class Reply(
        val code: Int,
        val body: String,
        val throwable: Throwable? = null,
    )

    private companion object {
        val JsonMediaType = "application/json".toMediaType()
    }
}

private class ProfileFakePreferenceStore(
    initialValues: Map<String, Any?> = emptyMap(),
) : PreferenceStore {

    val values = initialValues.toMutableMap()
    var durableWriteFailure: Throwable? = null

    override fun getAll(): Map<String, *> = values.toMap()

    override fun setStringDurably(key: String, value: String): Boolean {
        durableWriteFailure?.let { return false }
        values[key] = value
        return true
    }

    override fun getString(key: String, defaultValue: String): Preference<String> {
        return object : Preference<String> {
            override fun key(): String = key

            override fun get(): String = values[key] as? String ?: defaultValue

            override fun set(value: String) {
                values[key] = value
            }

            override fun isSet(): Boolean = values.containsKey(key)

            override fun delete() {
                values.remove(key)
            }

            override fun defaultValue(): String = defaultValue

            override fun changes(): Flow<String> = flowOf(get())

            override fun stateIn(scope: CoroutineScope): StateFlow<String> = MutableStateFlow(get())
        }
    }

    override fun getLong(key: String, defaultValue: Long): Preference<Long> = TODO("Not used")

    override fun getInt(key: String, defaultValue: Int): Preference<Int> = TODO("Not used")

    override fun getFloat(key: String, defaultValue: Float): Preference<Float> = TODO("Not used")

    override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> = TODO("Not used")

    override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> = TODO("Not used")

    override fun <T> getObjectFromString(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T,
    ): Preference<T> = TODO("Not used")

    override fun <T> getObjectFromInt(
        key: String,
        defaultValue: T,
        serializer: (T) -> Int,
        deserializer: (Int) -> T,
    ): Preference<T> = TODO("Not used")
}
