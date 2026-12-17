package ani.dantotsu.settings

import ani.dantotsu.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

/** The extension browser body: an optional "failed extensions" banner above a RecyclerView. */
class ExtensionListView(context: Context) {
    val recycler = RecyclerView(context)
    private var bannerText by mutableStateOf<String?>(null)
    private var bannerClick: (() -> Unit)? = null

    private var updateAll by mutableStateOf<(() -> Unit)?>(null)

    /** Offers "Update all" when any of the listed extensions has an update. */
    fun setUpdateAll(pending: Int, onClick: () -> Unit) {
        updateAll = onClick.takeIf { pending > 0 }
    }

    fun setBanner(text: String?, onClick: (() -> Unit)?) {
        bannerClick = onClick
        bannerText = text
    }

    val root = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            DantotsuTheme {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    bannerText?.let { text ->
                        Text(
                            text, color = Color(0xFFCF6679),
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 13.sp),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)
                                .background(Color(0x33B00020), RoundedCornerShape(16.dp))
                                .clickable { bannerClick?.invoke() }
                                .padding(12.dp),
                        )
                    }
                    updateAll?.let { onClick ->
                        OutlinedButton(
                            onClick = onClick,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primaryContainer),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.align(Alignment.End).padding(top = 6.dp, bottom = 2.dp),
                        ) {
                            Text(stringResource(R.string.update_all), fontFamily = PoppinsFamily, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        }
                    }
                    // Interop views are not clipped by their parent, so scrolled rows would draw over the button above.
                    AndroidView({ recycler }, Modifier.weight(1f).fillMaxWidth().clipToBounds())
                }
            }
        }
    }
}
