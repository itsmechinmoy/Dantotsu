package ani.dantotsu.connections.anilist

import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import java.io.Serializable
import java.time.LocalDate

/**
 * The signed-in user's own AniList profile, kept the way the home page is: the saved copy shows
 * at once and the fresh fetch replaces it (and the saved copy) when it arrives. Other people's
 * profiles are not saved. Cleared with the other AniList caches on logout or account change.
 */
object ProfileCache {
    private const val KEY = "anilist_profile_cache"

    data class Snapshot(
        val userId: Int,
        val user: Query.UserProfile? = null,
        val followers: Int = 0,
        val following: Int = 0,
        val favAnime: ArrayList<Media>? = null,
        val favManga: ArrayList<Media>? = null,
        val activity: HashMap<LocalDate, Int>? = null,
    ) : Serializable

    private fun isOwn(userId: Int) = userId > 0 && userId == Anilist.userid

    fun load(userId: Int): Snapshot? {
        if (!isOwn(userId)) return null
        return try {
            PrefManager.getNullableCustomVal(KEY, null, Snapshot::class.java)?.takeIf { it.userId == userId }
        } catch (e: Exception) {
            null
        }
    }

    /** Saves [change] applied to the stored copy; does nothing for another user's profile. */
    fun update(userId: Int, change: (Snapshot) -> Snapshot) {
        if (!isOwn(userId)) return
        synchronized(this) {
            PrefManager.setCustomVal(KEY, change(load(userId) ?: Snapshot(userId)))
        }
    }

    fun clear() = PrefManager.removeCustomVal(KEY)
}
