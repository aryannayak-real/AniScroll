package tachiyomi.core.common.preference

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/**
 * Local-copy implementation of PreferenceStore mostly for test and preview purposes
 */
class InMemoryPreferenceStore(
    initialPreferences: Sequence<InMemoryPreference<*>> = sequenceOf(),
) : PreferenceStore {

    private val preferences: MutableMap<String, Any?> = initialPreferences
        .filter { it.isSet() }
        .associate { it.key() to it.get() }
        .toMutableMap()

    override fun getString(key: String, defaultValue: String): Preference<String> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun getLong(key: String, defaultValue: Long): Preference<Long> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun getInt(key: String, defaultValue: Int): Preference<Int> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun getFloat(key: String, defaultValue: Float): Preference<Float> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> {
        TODO("Not yet implemented")
    }

    override fun <T> getObjectFromString(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T,
    ): Preference<T> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun <T> getObjectFromInt(
        key: String,
        defaultValue: T,
        serializer: (T) -> Int,
        deserializer: (Int) -> T,
    ): Preference<T> {
        return InMemoryPreference(key, null, defaultValue, preferences)
    }

    override fun getAll(): Map<String, *> {
        return preferences
    }

    override fun setStringDurably(key: String, value: String): Boolean {
        preferences[key] = value
        return true
    }

    class InMemoryPreference<T>(
        private val key: String,
        private var data: T?,
        private val defaultValue: T,
        private val preferences: MutableMap<String, Any?>? = null,
    ) : Preference<T> {
        override fun key(): String = key

        @Suppress("UNCHECKED_CAST")
        override fun get(): T = preferences?.get(key) as? T ?: data ?: defaultValue()

        override fun isSet(): Boolean = preferences?.containsKey(key) ?: (data != null)

        override fun delete() {
            data = null
            preferences?.remove(key)
        }

        override fun defaultValue(): T = defaultValue

        override fun changes(): Flow<T> = flow { emit(get()) }

        override fun stateIn(scope: CoroutineScope): StateFlow<T> {
            return changes().stateIn(scope, SharingStarted.Eagerly, get())
        }

        override fun set(value: T) {
            data = value
            preferences?.set(key, value)
        }
    }
}
