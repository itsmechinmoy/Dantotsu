package ani.dantotsu.settings

import androidx.lifecycle.ViewModel
import ani.dantotsu.connections.github.Contributors
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Fetches the GitHub contributors once and keeps them while the sheet is rotated or reopened. */
class DevelopersViewModel : ViewModel() {
    private val _developers = MutableStateFlow<List<Developer>?>(null)
    val developers: StateFlow<List<Developer>?> = _developers.asStateFlow()

    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                _developers.value = Contributors().getContributors().toList()
            } catch (e: Exception) {
                e.printStackTrace()
                _failed.value = true
            }
        }
    }
}
