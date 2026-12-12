package ani.dantotsu.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loads a user's followers or following once and keeps the list and layout choice across rotation. */
class FollowViewModel : ViewModel() {
    private var started = false

    private val _users = MutableStateFlow<List<User>?>(null)
    val users: StateFlow<List<User>?> = _users.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _layout = MutableStateFlow(PrefManager.getVal<Int>(PrefName.FollowerLayout))
    val layout: StateFlow<Int> = _layout.asStateFlow()

    fun setLayout(value: Int) {
        _layout.value = value
        PrefManager.setVal(PrefName.FollowerLayout, value)
    }

    fun load(title: String?, userId: Int) {
        if (started) return
        started = true
        viewModelScope.launch {
            _users.value = withContext(Dispatchers.IO) {
                when (title) {
                    "Following" -> Anilist.query.userFollowing(userId)
                    "Followers" -> Anilist.query.userFollowers(userId)
                    else -> null
                }
            }
            _loading.value = false
        }
    }
}
