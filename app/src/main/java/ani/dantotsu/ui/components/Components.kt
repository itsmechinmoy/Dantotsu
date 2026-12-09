package ani.dantotsu.ui.components

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.loadImage
import ani.dantotsu.ui.theme.DantotsuTheme

/** A bottom sheet fragment whose content is Compose. Subclasses only write [Content]. */
abstract class ComposeBottomSheetFragment : BottomSheetDialogFragment() {

    @Composable
    abstract fun Content()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { DantotsuTheme { Content() } }
        }
}

/** The sheet surface (rounded top, theme surface) with the accent drag handle on top. */
@Composable
fun SheetSurface(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(MaterialTheme.colorScheme.surface),
    ) {
        Box(
            Modifier
                .padding(top = 14.dp)
                .align(Alignment.CenterHorizontally)
                .size(width = 32.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        content()
    }
}

/** A remote or local image loaded with the app's Glide setup (headers, proxy URL, caching). */
@Composable
fun NetworkImage(url: String?, modifier: Modifier = Modifier, scaleType: ImageView.ScaleType = ImageView.ScaleType.CENTER_CROP) {
    AndroidView(
        factory = { ctx -> ImageView(ctx).apply { this.scaleType = scaleType } },
        update = { it.loadImage(url) },
        modifier = modifier,
    )
}
