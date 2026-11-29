package mihon.domain.profile

import java.security.SecureRandom

private const val RANDOM_BYTE_COUNT = 10
private const val PREFIX = "AS"
private const val GROUP_SIZE = 4
private const val BASE32_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
private val CANONICAL_ID_REGEX = Regex("^AS(?:-[0-9A-HJKMNP-TV-Z]{4}){4}$")

/**
 * Generates the short, human-readable ID shown on the More screen.
 *
 * The ID uses 80 bits of randomness. Local generation cannot guarantee global
 * uniqueness; the future backend must enforce that when the ID is linked to an
 * account.
 */
object VisibleUserId {

    fun generate(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(RANDOM_BYTE_COUNT)
        random.nextBytes(bytes)

        return buildString {
            append(PREFIX)
            encodeBase32(bytes).chunked(GROUP_SIZE).forEach { group ->
                append('-')
                append(group)
            }
        }
    }

    /**
     * Returns whether [value] has the format produced by [generate].
     *
     * Stored values are intentionally not replaced when this returns false, so
     * this is only used for validation and diagnostics.
     */
    fun isCanonical(value: String): Boolean = CANONICAL_ID_REGEX.matches(value)

    private fun encodeBase32(bytes: ByteArray): String {
        val output = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0L
        var bitsInBuffer = 0

        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toLong() and 0xFF)
            bitsInBuffer += 8

            while (bitsInBuffer >= 5) {
                val index = ((buffer shr (bitsInBuffer - 5)) and 0x1F).toInt()
                output.append(BASE32_ALPHABET[index])
                bitsInBuffer -= 5
                buffer = if (bitsInBuffer == 0) 0 else buffer and ((1L shl bitsInBuffer) - 1)
            }
        }

        if (bitsInBuffer > 0) {
            val index = ((buffer shl (5 - bitsInBuffer)) and 0x1F).toInt()
            output.append(BASE32_ALPHABET[index])
        }

        return output.toString()
    }
}
