package eu.kanade.domain.profile

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import mihon.data.profile.ProfilePreferenceStore
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class ProfilePreferenceStoreTest {

    private val key = VisibleUserIdRepository.preferenceKey

    @Test
    fun `existing dedicated value is preferred and legacy is untouched`() {
        val primary = ProfileStoreTestFake(mapOf(key to "dedicated-id"))
        val legacy = ProfileStoreTestFake(mapOf(key to "legacy-id"))
        val store = ProfilePreferenceStore(primary, legacy)

        store.readString(key) shouldBe "dedicated-id"

        primary.writeCount shouldBe 0
        primary.values[key] shouldBe "dedicated-id"
        legacy.values[key] shouldBe "legacy-id"
    }

    @Test
    fun `missing dedicated value is copied from legacy without deleting legacy`() {
        val primary = ProfileStoreTestFake()
        val legacy = ProfileStoreTestFake(mapOf(key to "legacy-id"))
        val store = ProfilePreferenceStore(primary, legacy)

        store.readString(key) shouldBe "legacy-id"

        primary.writeCount shouldBe 1
        primary.values[key] shouldBe "legacy-id"
        legacy.values[key] shouldBe "legacy-id"
    }

    @Test
    fun `blank dedicated value falls back to legacy`() {
        val primary = ProfileStoreTestFake(mapOf(key to "   "))
        val legacy = ProfileStoreTestFake(mapOf(key to "legacy-id"))
        val store = ProfilePreferenceStore(primary, legacy)

        store.readString(key) shouldBe "legacy-id"

        primary.values[key] shouldBe "legacy-id"
        legacy.values[key] shouldBe "legacy-id"
    }

    @Test
    fun `legacy value is used when migration commit returns false`() {
        val primary = ProfileStoreTestFake(writeResult = false)
        val legacy = ProfileStoreTestFake(mapOf(key to "legacy-id"))
        val store = ProfilePreferenceStore(primary, legacy)

        store.readString(key) shouldBe "legacy-id"

        primary.values[key] shouldBe null
        legacy.values[key] shouldBe "legacy-id"
    }

    @Test
    fun `legacy value is used when migration write throws`() {
        val primary = ProfileStoreTestFake(writeFailure = IllegalStateException("disk full"))
        val legacy = ProfileStoreTestFake(mapOf(key to "legacy-id"))
        val store = ProfilePreferenceStore(primary, legacy)

        store.readString(key) shouldBe "legacy-id"

        primary.values[key] shouldBe null
        legacy.values[key] shouldBe "legacy-id"
    }

    @Test
    fun `write failure is reported`() {
        val primary = ProfileStoreTestFake(writeResult = false)
        val store = ProfilePreferenceStore(primary, ProfileStoreTestFake())

        store.writeStringDurably(key, "new-id") shouldBe false

        primary.values[key] shouldBe null
    }

    @Test
    fun `write failure exception is propagated`() {
        val failure = IllegalStateException("disk full")
        val primary = ProfileStoreTestFake(writeFailure = failure)
        val store = ProfilePreferenceStore(primary, ProfileStoreTestFake())

        runCatching { store.writeStringDurably(key, "new-id") }.exceptionOrNull() shouldBe failure
    }

    @Test
    fun `dedicated read failure is propagated`() {
        val failure = IllegalStateException("unreadable")
        val primary = ProfileStoreTestFake(readFailure = failure)
        val legacy = ProfileStoreTestFake(mapOf(key to "legacy-id"))
        val store = ProfilePreferenceStore(primary, legacy)

        runCatching { store.readString(key) }.exceptionOrNull() shouldBe failure
    }

    @Test
    fun `legacy read failure is propagated when dedicated value is missing`() {
        val failure = IllegalStateException("unreadable")
        val primary = ProfileStoreTestFake()
        val legacy = ProfileStoreTestFake(readFailure = failure)
        val store = ProfilePreferenceStore(primary, legacy)

        runCatching { store.readString(key) }.exceptionOrNull() shouldBe failure
    }
}

private class ProfileStoreTestFake(
    initialValues: Map<String, Any?> = emptyMap(),
    private val readFailure: Throwable? = null,
    private val writeFailure: Throwable? = null,
    private val writeResult: Boolean = true,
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
        if (!writeResult) return false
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
