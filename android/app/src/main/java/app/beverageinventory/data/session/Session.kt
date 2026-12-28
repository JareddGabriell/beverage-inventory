package app.beverageinventory.data.session

import java.util.UUID
import kotlinx.serialization.Serializable

/**
 * The signed-in session kept on the device: the tokens, when the refresh
 * token expires, and the user they belong to. It is stored encrypted
 * (SessionSerializer), so the app opens offline after the first login.
 *
 * LANDMINE: a field added here needs a default value. A stored session
 * without it would fail to decode, read as no session, and sign out every
 * user with the update, offline devices included.
 */
@Serializable
data class Session(
    val accessToken: String,
    val refreshToken: String,
    /** When the refresh token expires, in epoch seconds. After that the app asks for a new login. */
    val refreshExpiresAtEpochSecond: Long,
    val userId: String,
    val name: String,
    val role: String,
) {
    /** The manager edits the catalog; staff only counts. */
    val isManager: Boolean get() = role == "manager"

    /** The signed-in user's own name when [id] is theirs: the user directory of this phone may not have them yet. */
    fun nameOf(id: UUID): String? = name.takeIf { userId == id.toString() }

    /** Leaves the tokens and the name out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "Session(userId=$userId, role=$role)"
}
