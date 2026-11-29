package mihon.domain.profile

import io.kotest.matchers.shouldBe
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import org.junit.jupiter.api.Test
import java.security.SecureRandom

class VisibleUserIdTest {

    @Test
    fun `generated ids use the canonical format`() {
        repeat(100) {
            val id = VisibleUserId.generate()
            VisibleUserId.isCanonical(id).shouldBeTrue()
            id.length shouldBe 22
        }
    }

    @Test
    fun `generated ids are distinct`() {
        val ids = buildSet {
            repeat(100) {
                add(VisibleUserId.generate())
            }
        }

        ids.size shouldBe 100
    }

    @Test
    fun `fixed random bytes produce the expected id`() {
        VisibleUserId.generate(
            random = object : SecureRandom() {
                override fun nextBytes(bytes: ByteArray) {
                    bytes.fill(0)
                }
            },
        ) shouldBe "AS-0000-0000-0000-0000"
    }

    @Test
    fun `canonical validation rejects malformed values`() {
        VisibleUserId.isCanonical("AS-0000-0000-0000-0000").shouldBeTrue()
        VisibleUserId.isCanonical("not-a-valid-id").shouldBeFalse()
        VisibleUserId.isCanonical("AS-0000-0000-0000").shouldBeFalse()
        VisibleUserId.isCanonical("AS-0000-0000-0000-000O").shouldBeFalse()
    }
}
