package tachiyomi.core.common.preference

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class InMemoryPreferenceStoreTest {

    @Test
    fun `durable write is visible through the backing store`() {
        val store = InMemoryPreferenceStore()

        store.setStringDurably("session", "value") shouldBe true

        store.getAll()["session"] shouldBe "value"
        store.getString("session").get() shouldBe "value"
    }

    @Test
    fun `preference writes and deletes update the backing store`() {
        val store = InMemoryPreferenceStore()
        val preference = store.getString("session")

        preference.set("value")
        preference.isSet() shouldBe true
        store.getAll()["session"] shouldBe "value"

        preference.delete()
        preference.isSet() shouldBe false
        store.getAll().containsKey("session") shouldBe false
    }
}
