package ani.dantotsu.home.status

import android.content.Context
import android.content.Intent
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily

class AnilistLinkPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var media by mutableStateOf<Media?>(null)

    init {
        addView(ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent { DantotsuTheme { media?.let { Preview(it) } } }
        })
    }

    fun setMediaData(media: Media) {
        this.media = media
    }

    @androidx.compose.runtime.Composable
    private fun Preview(media: Media) {
        val statusValue = media.status?.replace("_", " ")?.lowercase()?.replaceFirstChar { it.uppercase() } ?: ""
        val format = media.format?.replace("_", " ") ?: ""
        val formatStatus = if (format.isNotEmpty() && statusValue.isNotEmpty()) "$format · $statusValue" else format.ifEmpty { statusValue }
        val seasonYear = buildSeasonYearString(media)
        val score = media.meanScore?.let { "${it}%" } ?: ""
        val seasonScore = if (seasonYear.isNotEmpty() && score.isNotEmpty()) "$seasonYear · $score" else seasonYear.ifEmpty { score }
        val episodes = when {
            media.anime?.totalEpisodes != null -> media.anime.totalEpisodes.takeIf { it != 0 }?.let { "$it Episodes" }
            media.manga?.totalChapters != null -> media.manga.totalChapters.takeIf { it != 0 }?.let { "$it Chapters" }
            else -> null
        }
        Card(
            shape = RoundedCornerShape(Dp(16f)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth().padding(Dp(4f)).clickable {
                context.startActivity(Intent(context, MediaDetailsActivity::class.java).apply {
                    putExtra("mediaId", media.id)
                    if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            },
        ) {
            Row(Modifier.padding(Dp(8f))) {
                NetworkImage(media.cover, Modifier.size(width = Dp(70f), height = Dp(100f)).clip(RoundedCornerShape(Dp(10f))))
                Column(Modifier.weight(1f).padding(start = Dp(12f))) {
                    Text(
                        media.userPreferredName, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                    )
                    for (line in listOf(formatStatus, seasonScore, episodes ?: "")) {
                        if (line.isNotEmpty()) {
                            Text(line, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, modifier = Modifier.alpha(0.7f))
                        }
                    }
                }
            }
        }
    }

    private fun buildSeasonYearString(media: Media): String {
        val season = media.anime?.season?.lowercase()?.replaceFirstChar { it.uppercase() }
        val year = media.anime?.seasonYear ?: media.startDate?.year
        return listOfNotNull(season, year).joinToString(" ")
    }
}
