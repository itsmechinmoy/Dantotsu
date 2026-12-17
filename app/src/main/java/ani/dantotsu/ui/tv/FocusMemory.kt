package ani.dantotsu.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Remembers which item had remote focus, so Back from the page it opened puts focus on that item
 * again instead of wherever a reload left it (an idea from Saikou Neo's FocusMemory).
 */
class FocusMemory {
    private val requesters = mutableMapOf<Any, FocusRequester>()
    private var last: Any? = null

    internal fun register(key: Any, requester: FocusRequester) {
        requesters[key] = requester
    }

    internal fun unregister(key: Any, requester: FocusRequester) {
        if (requesters[key] === requester) requesters.remove(key)
    }

    internal fun focused(key: Any) {
        last = key
    }

    internal fun restore() {
        val key = last ?: return
        requesters[key]?.let { runCatching { it.requestFocus() } }
    }
}

val LocalFocusMemory = compositionLocalOf<FocusMemory?> { null }

/** A [FocusMemory] that puts focus back each time the screen resumes. */
@Composable
fun rememberFocusMemory(): FocusMemory {
    val memory = remember { FocusMemory() }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) memory.restore() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return memory
}

/** Lets the screen's [FocusMemory] bring focus back to this item by [key]. */
@Composable
fun Modifier.rememberedFocus(key: Any): Modifier {
    val memory = LocalFocusMemory.current ?: return this
    val requester = remember(key) { FocusRequester() }
    DisposableEffect(memory, key) {
        memory.register(key, requester)
        onDispose { memory.unregister(key, requester) }
    }
    return focusRequester(requester).onFocusChanged { if (it.isFocused) memory.focused(key) }
}
