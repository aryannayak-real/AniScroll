package mihon.data.profile

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SupabaseSession(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("refresh_token")
    val refreshToken: String,
    @SerialName("expires_at")
    val expiresAtEpochSeconds: Long,
    @SerialName("user_id")
    val userId: String,
    @SerialName("is_anonymous")
    val isAnonymous: Boolean,
) {
    fun needsRefresh(nowEpochSeconds: Long): Boolean =
        expiresAtEpochSeconds <= nowEpochSeconds + REFRESH_SKEW_SECONDS

    private companion object {
        const val REFRESH_SKEW_SECONDS = 60L
    }
}
