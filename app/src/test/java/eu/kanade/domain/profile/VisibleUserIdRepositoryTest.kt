package eu.kanade.domain.profile

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import mihon.data.profile.ProfilePreferenceStore
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class VisibleUserIdRepositoryTest {

    private val key = VisibleUserIdRepository.preferenceKey

    @Test
    fun `missing id is generated and persisted once`() = runBlocking {
        val store = FakePreferenceStore()
        var generationCount = 0
        val repository = VisibleUserIdRepository(store.asProfileStore()) {
            generationCount++
            "AS-0000-0000-0000-0001"
        }

        repository.state.value shouldBe VisibleUserIdState.Loading

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("AS-0000-0000-0000-0001")
        repository.state.value shouldBe VisibleUserIdState.Available("AS-0000-0000-0000-0001")

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("AS-0000-0000-0000-0001")

        generationCount shouldBe 1
        store.writeCount shouldBe 1
        store.values[key] shouldBe "AS-0000-0000-0000-0001"
    }

    @Test
    fun `stored noncanonical id is preserved`() = runBlocking {
        val store = FakePreferenceStore(mapOf(key to "legacy-id-123"))
        val repository = VisibleUserIdRepository(store.asProfileStore()) {
            error("A stored id must not be replaced")
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("legacy-id-123")

        store.writeCount shouldBe 0
        store.values[key] shouldBe "legacy-id-123"
    }

    @Test
    fun `stored value with an unexpected type is preserved as text`() = runBlocking {
        val store = FakePreferenceStore(mapOf(key to 12345))
        val repository = VisibleUserIdRepository(store.asProfileStore()) {
            error("A stored id must not be replaced")
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("12345")

        store.writeCount shouldBe 0
        store.values[key] shouldBe 12345
    }

    @Test
    fun `blank stored value is treated as missing`() = runBlocking {
        val store = FakePreferenceStore(mapOf(key to "   "))
        val repository = VisibleUserIdRepository(store.asProfileStore()) {
            "AS-0000-0000-0000-0002"
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("AS-0000-0000-0000-0002")

        store.writeCount shouldBe 1
        store.values[key] shouldBe "AS-0000-0000-0000-0002"
    }

    @Test
    fun `read failure does not generate or overwrite an id`() = runBlocking {
        val store = FakePreferenceStore(readFailure = IllegalStateException("unreadable"))
        var generationCount = 0
        val repository = VisibleUserIdRepository(store.asProfileStore()) {
            generationCount++
            "AS-0000-0000-0000-0003"
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Unavailable
        repository.state.value shouldBe VisibleUserIdState.Unavailable

        generationCount shouldBe 0
        store.writeCount shouldBe 0
    }

    @Test
    fun `failed write keeps the same id and retries persistence`() = runBlocking {
        val store = FakePreferenceStore(writeFailure = IllegalStateException("disk full"))
        var generationCount = 0
        val repository = VisibleUserIdRepository(store.asProfileStore()) {
            generationCount++
            "AS-0000-0000-0000-0004"
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Available(
            "AS-0000-0000-0000-0004",
            isPersisted = false,
        )
        repository.getOrCreate() shouldBe VisibleUserIdState.Available(
            "AS-0000-0000-0000-0004",
            isPersisted = false,
        )

        generationCount shouldBe 1
        store.writeCount shouldBe 2
    }

    @Test
    fun `legacy id is migrated and reused`() = runBlocking {
        val primary = FakePreferenceStore()
        val legacy = FakePreferenceStore(mapOf(key to "legacy-id-123"))
        var generationCount = 0
        val repository = VisibleUserIdRepository(
            ProfilePreferenceStore(primary, legacy),
        ) {
            generationCount++
            "AS-0000-0000-0000-0005"
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("legacy-id-123")

        generationCount shouldBe 0
        primary.values[key] shouldBe "legacy-id-123"
        legacy.values[key] shouldBe "legacy-id-123"
    }

    @Test
    fun `legacy id is used when migration write fails`() = runBlocking {
        val primary = FakePreferenceStore(writeFailure = IllegalStateException("disk full"))
        val legacy = FakePreferenceStore(mapOf(key to "legacy-id-123"))
        var generationCount = 0
        val repository = VisibleUserIdRepository(
            ProfilePreferenceStore(primary, legacy),
        ) {
            generationCount++
            "AS-0000-0000-0000-0006"
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Available("legacy-id-123")

        generationCount shouldBe 0
        primary.values[key] shouldBe null
        legacy.values[key] shouldBe "legacy-id-123"
    }

    @Test
    fun `legacy read failure does not generate or overwrite an id`() = runBlocking {
        val primary = FakePreferenceStore()
        val legacy = FakePreferenceStore(readFailure = IllegalStateException("unreadable"))
        var generationCount = 0
        val repository = VisibleUserIdRepository(
            ProfilePreferenceStore(primary, legacy),
        ) {
            generationCount++
            "AS-0000-0000-0000-0007"
        }

        repository.getOrCreate() shouldBe VisibleUserIdState.Unavailable

        generationCount shouldBe 0
        primary.writeCount shouldBe 0
        legacy.writeCount shouldBe 0
    }
}

private fun FakePreferenceStore.asProfileStore(): ProfilePreferenceStore =
    ProfilePreferenceStore(this, FakePreferenceStore())

private class FakePreferenceStore(
    initialValues: Map<String, Any?> = emptyMap(),
    private val readFailure: Throwable? = null,
    private val writeFailure: Throwable? = null,
) : PreferenceStore {

    val values = initialValues.toMutableMap()
    var writeCount = 0
        private set

    override fun getAll(): Map<String, *> {
        readFailure?.let { throw it }
        return values.toMap()
    }

    override fun setStringDurably(key: String, value: String): Boolean {
        writeCount++
        writeFailure?.let { throw it }
        values[key] = value
        return true
    }

    override fun getString(key: String, defaultValue: String): Preference<String> {
        return object : Preference<String> {
            override fun key(): String = key

            override fun get(): String = values[key] as? String ?: defaultValue

            override fun set(value: String) {
                writeCount++
                writeFailure?.let { throw it }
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
