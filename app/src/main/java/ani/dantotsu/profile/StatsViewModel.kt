package ani.dantotsu.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Fetches the statistics of the profile being viewed (and, when comparing, of the signed-in user)
 * once, so the charts can be rebuilt after a rotation without another network round trip.
 */
class StatsViewModel : ViewModel() {
    /** The statistics shown, the viewed user first and the compared user (if any) after. */
    val stats: MutableList<Query.StatisticsUser?> = mutableListOf()

    private var started = false

    private val _version = MutableStateFlow(0)

    /** Bumped whenever [stats] changed; 0 until the first fetch finishes. */
    val version: StateFlow<Int> = _version.asStateFlow()

    private val _comparing = MutableStateFlow(false)
    val comparing: StateFlow<Boolean> = _comparing.asStateFlow()

    val loaded: Boolean get() = started

    fun load(userId: Int) {
        if (started) return
        started = true
        viewModelScope.launch {
            stats.clear()
            stats.add(Anilist.query.getUserStatistics(userId)?.data?.user)
            _version.value++
        }
    }

    fun setCompare(enabled: Boolean) {
        _comparing.value = enabled
        val me = Anilist.userid ?: return
        if (enabled) {
            viewModelScope.launch {
                val mine = Anilist.query.getUserStatistics(me)?.data?.user ?: return@launch
                stats.add(mine)
                _version.value++
            }
        } else {
            stats.removeAll { it?.id == me }
            _version.value++
        }
    }
}
