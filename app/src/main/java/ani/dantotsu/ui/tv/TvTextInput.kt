package ani.dantotsu.ui.tv

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * Holds whether a text field is unlocked for typing. On TV, fields start read-only so moving D-pad
 * focus past them does not pop up the on-screen keyboard until the user clicks or presses OK.
 */
@Stable
class TvEditState(internal val isTv: Boolean) {
    var editing by mutableStateOf(!isTv)
        private set

    val readOnly: Boolean get() = !editing

    fun activate() {
        if (isTv) editing = true
    }

    fun deactivate() {
        if (isTv) editing = false
    }
}

@Composable
fun rememberTvEditState(): TvEditState {
    val isTv = LocalContext.current.isTelevision()
    return remember(isTv) { TvEditState(isTv) }
}

fun Modifier.tvClickToEdit(state: TvEditState): Modifier = composed {
    if (!state.isTv) return@composed this
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.editing) {
        if (state.editing) keyboard?.show()
    }
    this
        .onFocusChanged { if (!it.isFocused) state.deactivate() }
        .onPreviewKeyEvent { event ->
            if (!state.editing && event.nativeKeyEvent.isConfirmKey()) {
                if (event.type == KeyEventType.KeyUp) {
                    state.activate()
                    keyboard?.show()
                }
                true
            } else {
                false
            }
        }
        .pointerInput(state) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                if (up != null && !state.editing) {
                    state.activate()
                    keyboard?.show()
                }
            }
        }
}
