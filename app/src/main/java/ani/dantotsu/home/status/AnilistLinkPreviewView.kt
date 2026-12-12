package ani.dantotsu.home.status

import ani.dantotsu.R
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.Alignment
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
        val white = colorResource(R.color.bg_white)
        Card(
            shape = RoundedCornerShape(Dp(10f)),
            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color(0xB3000000)),
            elevation = CardDefaults.cardElevation(defaultElevation = Dp(4f)),
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dp(16f), vertical = Dp(4f)).clickable {
                context.startActivity(Intent(context, MediaDetailsActivity::class.java).apply {
                    putExtra("mediaId", media.id)
                    if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            },
        ) {
            Row(Modifier.padding(Dp(8f)), verticalAlignment = Alignment.CenterVertically) {
                NetworkImage(media.cover, Modifier.size(width = Dp(60f), height = Dp(90f)).clip(RoundedCornerShape(Dp(10f))))
                Column(Modifier.weight(1f).padding(start = Dp(12f))) {
                    Text(
                        media.userPreferredName, color = white, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
                    )
                    listOf(formatStatus to 0.8f, seasonScore to 0.7f, (episodes ?: "") to 0.7f).forEachIndexed { index, (line, dim) ->
                        if (line.isNotEmpty()) {
                            Text(
                                line, color = white,
                                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                                modifier = Modifier.padding(top = Dp(if (index == 0) 2f else 1f)).alpha(dim),
                            )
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
