package ani.dantotsu.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.ProfileCache
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.snackString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the profile header shows once the user is loaded. */
data class ProfileState(
    val user: Query.UserProfile? = null,
    val followerCount: Int = 0,
    val followingCount: Int = 0,
    @StringRes val followLabel: Int = R.string.follow,
)

/** Loads a profile by id or username and handles the follow / unfollow / cancel-request actions. */
class UserProfileViewModel : ViewModel() {
    private var started = false
    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    /**
     * Loads the profile once; [onMissing] runs when no such user exists. The signed-in user's own
     * profile shows its saved copy at once, as the home page does, until the fresh fetch replaces it.
     */
    fun load(userId: Int, username: String, onMissing: () -> Unit) {
        if (started) return
        started = true
        val ownId = ownProfileId(userId, username)
        ProfileCache.load(ownId)?.let { snap ->
            snap.user?.let { _state.value = ProfileState(it, snap.followers, snap.following, followLabelFor(it)) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val respond = try {
                fetch(userId, username)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ani.dantotsu.util.Logger.log(e)
                null
            }
            val loaded = respond?.data?.user
            if (loaded == null) {
                // offline or rate-limited: keep the saved copy rather than closing the profile
                if (_state.value.user == null) withContext(Dispatchers.Main) { onMissing() }
                return@launch
            }
            val followers = respond.data.followerPage?.pageInfo?.total ?: 0
            val following = respond.data.followingPage?.pageInfo?.total ?: 0
            ProfileCache.update(loaded.id) { it.copy(user = loaded, followers = followers, following = following) }
            _state.value = ProfileState(loaded, followers, following, followLabelFor(loaded))
        }
    }

    private suspend fun fetch(userId: Int, username: String): Query.UserProfileResponse? = when {
        userId > 0 -> Anilist.query.getUserProfile(userId)
            ?: username.takeIf { it.isNotBlank() }?.let { Anilist.query.getUserProfile(it) }
        username.isNotBlank() -> Anilist.query.getUserProfile(username)
        else -> null
    }

    /** The signed-in user's id when this is their own profile, else -1. */
    private fun ownProfileId(userId: Int, username: String): Int {
        val own = Anilist.userid ?: return -1
        return when {
            userId > 0 -> if (userId == own) own else -1
            username.isNotBlank() && username.trim().removePrefix("@").equals(Anilist.username, ignoreCase = true) -> own
            else -> -1
        }
    }

    fun requiresFollowRequestNote(user: Query.UserProfile): Boolean =
        !user.isFollowing && !user.isFollowRequested &&
            (user.privacy == "FOLLOWER_REQUESTS" || user.isLocked)

    fun onFollowClick(user: Query.UserProfile, note: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            if (user.isFollowRequested) {
                val cancelled = Anilist.mutation.cancelFollowRequest(user.id) ?: return@launch
                user.isFollowing = cancelled.isFollowing
                user.isFollowRequested = cancelled.isFollowRequested
            } else {
                val res = Anilist.mutation.toggleFollow(user.id, note)?.data?.toggleFollow ?: return@launch
                user.isFollowing = res.isFollowing
                user.isFollowRequested = res.isFollowRequested
            }
            withContext(Dispatchers.Main) { snackString(R.string.success) }
            _state.value = _state.value.copy(followLabel = followLabelFor(user))
        }
    }

    @StringRes
    private fun followLabelFor(user: Query.UserProfile): Int = when {
        user.isFollowing && user.isFollower -> R.string.mutual
        user.isFollowing -> R.string.unfollow
        user.isFollowRequested -> R.string.requested_follow
        user.isFollower -> R.string.follows_you
        user.privacy == "FOLLOWER_REQUESTS" || user.isLocked -> R.string.request_to_follow
        else -> R.string.follow
    }
}
