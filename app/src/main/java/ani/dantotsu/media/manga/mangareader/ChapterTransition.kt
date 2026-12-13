package ani.dantotsu.media.manga.mangareader

import androidx.compose.runtime.Stable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.theme.PoppinsFamily

/** What a chapter-transition page shows; the adapter's view holder fills it in on every bind. */
@Stable
class TransitionUi {
    var finishedHeader by mutableStateOf("")
    var finishedTitle by mutableStateOf("")
    var nextHeader by mutableStateOf("")
    var nextTitle by mutableStateOf("")
    var showNext by mutableStateOf(true)
    var loadingText by mutableStateOf<String?>(null)
    var buttonText by mutableStateOf<String?>(null)
    var buttonIcon by mutableStateOf(0)
    var buttonIconAtEnd by mutableStateOf(true)
    var onButton: () -> Unit = {}
}

private val Dim = Color(0xB3FFFFFF)

@Composable
fun ChapterTransition(ui: TransitionUi) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 380.dp).background(Color.Black)
            .padding(start = 24.dp, top = 48.dp, end = 24.dp, bottom = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(ui.finishedHeader, color = Dim, style = label(14, FontWeight.Bold))
            Text(ui.finishedTitle, color = Color.White, style = label(18, FontWeight.SemiBold), modifier = Modifier.padding(top = 4.dp))
            Box(Modifier.padding(vertical = 24.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.15f)))
            if (ui.showNext) {
                Text(ui.nextHeader, color = Dim, style = label(14, FontWeight.Bold))
                Text(ui.nextTitle, color = Color.White, style = label(18, FontWeight.SemiBold), modifier = Modifier.padding(top = 4.dp))
            }
            ui.loadingText?.let {
                Row(
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Dim, strokeWidth = 2.dp)
                    Text(it, color = Dim, style = label(13, FontWeight.Normal))
                }
            }
            ui.buttonText?.let { text ->
                FilledTonalButton(onClick = ui.onButton, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 32.dp).height(48.dp).padding(vertical = 6.dp)) {
                    if (!ui.buttonIconAtEnd) {
                        Icon(painterResource(ui.buttonIcon), null, Modifier.size(18.dp))
                        Box(Modifier.size(8.dp))
                    }
                    Text(text, style = label(14, FontWeight.Bold))
                    if (ui.buttonIconAtEnd) {
                        Box(Modifier.size(8.dp))
                        Icon(painterResource(ui.buttonIcon), null, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

private fun label(size: Int, weight: FontWeight) = TextStyle(fontFamily = PoppinsFamily, fontWeight = weight, fontSize = size.sp)
