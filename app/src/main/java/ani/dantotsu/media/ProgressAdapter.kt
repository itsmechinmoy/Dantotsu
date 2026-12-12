package ani.dantotsu.media

import android.view.ViewGroup
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.ComposeItemHolder
import kotlinx.coroutines.launch

/** The paging spinner at the end of a list; flip [loading] to show or hide it. */
class ProgressAdapter(private val horizontal: Boolean = true, searched: Boolean) :
    RecyclerView.Adapter<ComposeItemHolder>() {
    val ready = MutableLiveData(searched)
    var loading by mutableStateOf(false)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
        ComposeItemHolder.create(parent, matchWidth = horizontal)

    override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
        holder.show {
            val scope = rememberCoroutineScope()
            val shift = remember { Animatable(0f) }
            if (loading) {
                Box(
                    Modifier.fillMaxWidth().padding(8.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                snackString(currContext()?.getString(R.string.cant_wait))
                                scope.launch { shift.animateTo(shift.value + 100f, androidx.compose.animation.core.tween(300)) }
                            })
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(48.dp).offset { IntOffset(shift.value.toInt(), 0) })
                }
            }
        }
        if (ready.value == false) {
            ready.postValue(true)
        }
    }

    override fun getItemCount(): Int = 1
}
