package ani.dantotsu.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.snackString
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

    /** Loads the profile once; [onMissing] runs when no such user exists. */
    fun load(userId: Int, username: String, onMissing: () -> Unit) {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            val respond = when {
                userId > 0 -> Anilist.query.getUserProfile(userId)
                    ?: username.takeIf { it.isNotBlank() }?.let { Anilist.query.getUserProfile(it) }
                username.isNotBlank() -> Anilist.query.getUserProfile(username)
                else -> null
            }
            val loaded = respond?.data?.user
            if (loaded == null) {
                withContext(Dispatchers.Main) { onMissing() }
                return@launch
            }
            _state.value = ProfileState(
                user = loaded,
                followerCount = respond.data.followerPage?.pageInfo?.total ?: 0,
                followingCount = respond.data.followingPage?.pageInfo?.total ?: 0,
                followLabel = followLabelFor(loaded),
            )
        }
    }

    fun onFollowClick(user: Query.UserProfile) {
        viewModelScope.launch(Dispatchers.IO) {
            if (user.isFollowRequested) {
                val cancelled = Anilist.mutation.cancelFollowRequest(user.id) ?: return@launch
                user.isFollowing = cancelled.isFollowing
                user.isFollowRequested = cancelled.isFollowRequested
            } else {
                val res = Anilist.mutation.toggleFollow(user.id)?.data?.toggleFollow ?: return@launch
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
