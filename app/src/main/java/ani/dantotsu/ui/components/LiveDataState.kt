package ani.dantotsu.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer

/** Observes a [LiveData] for the lifetime of the composition (the project has no livedata-compose). */
@Composable
fun <T> LiveData<T>.observeAsState(): State<T?> {
    val owner = LocalLifecycleOwner.current
    val state = remember(this) { mutableStateOf(value) }
    DisposableEffect(this, owner) {
        val observer = Observer<T> { state.value = it }
        observe(owner, observer)
        onDispose { removeObserver(observer) }
    }
    return state
}
