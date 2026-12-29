package ani.dantotsu.media.manga

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.sheetScroller
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.theme.padding
import eu.kanade.tachiyomi.source.model.SChapter

/** Bottom sheet displaying tachiyomix 1.7 chapter metadata (lock state, notes, stats, scanlators, volume, language). */
class ChapterInfoSheet : ComposeBottomSheetFragment() {

    var chapter: MangaChapter? = null
    var isDownloaded: Boolean = false
    var onRead: ((MangaChapter) -> Unit)? = null
    var onDownload: ((MangaChapter) -> Unit)? = null
    var onMarkRead: ((MangaChapter) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = requireContext().sheetScroller { Content() }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content() {
        val item = chapter ?: run { dismissAllowingStateLoss(); return }
        val context = LocalContext.current
        val sChapter = item.sChapter
        val badges = sChapter.chapterBadges(context)
        val scanlatorList = item.scanlators.ifEmpty {
            item.scanlator?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() && it != "Unknown" }.orEmpty()
        }

        SheetSurface {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sChapter.thumbnail?.let { thumb ->
                        val ratio = thumb.aspectRatio.toFloat().takeIf { it > 0f } ?: 1f
                        NetworkImage(
                            url = thumb.url,
                            modifier = Modifier
                                .height(84.dp)
                                .aspectRatio(ratio.coerceIn(0.6f, 1.8f))
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = item.title?.takeIf { it.isNotBlank() } ?: item.number,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val subtitle = listOfNotNull(
                            badges.volume,
                            sChapter.number?.let { "Ch. $it" },
                            item.date?.takeIf { it > 0L }?.let(::formatUploadDateTime),
                        ).joinToString(" · ")
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    sChapter.accessSummary(context)?.let { summary ->
                        MetaBadge(
                            iconRes = if (badges.isLocked) R.drawable.ic_round_lock_24 else R.drawable.ic_round_lock_open_24,
                            text = summary,
                            highlight = badges.isLocked,
                        )
                    }
                    if (badges.hasMusic) {
                        MetaBadge(
                            iconRes = R.drawable.ic_round_music_note_24,
                            text = stringResource(R.string.chapter_has_music),
                        )
                    }
                    sChapter.language?.takeIf { it.isNotBlank() }?.let { lang ->
                        MetaBadge(
                            iconRes = R.drawable.ic_round_translate_24,
                            text = languageDisplayName(lang),
                        )
                    }
                    badges.viewsText?.let { views ->
                        MetaBadge(
                            iconRes = R.drawable.ic_round_remove_red_eye_24,
                            text = "$views ${stringResource(R.string.meta_views)}",
                        )
                    }
                    badges.likesText?.let { likes ->
                        MetaBadge(
                            iconRes = R.drawable.ic_round_star_24,
                            text = "$likes ${stringResource(R.string.meta_likes)}",
                        )
                    }
                }

                if (scanlatorList.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.scanlators_label),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        scanlatorList.forEach { group ->
                            AssistChip(
                                onClick = {},
                                label = { Text(group, fontFamily = PoppinsFamily) },
                            )
                        }
                    }
                }

                sChapter.note?.takeIf { it.isNotBlank() }?.let { note ->
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.chapter_info_note),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (onRead != null) {
                        Button(
                            onClick = {
                                dismiss()
                                onRead?.invoke(item)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(
                                    if (badges.isLocked && !isDownloaded) R.string.chapter_read_anyway else R.string.read
                                ),
                                fontFamily = PoppinsFamily,
                            )
                        }
                    }
                    if (!isDownloaded && !badges.isLocked && onDownload != null) {
                        FilledTonalButton(
                            onClick = {
                                dismiss()
                                onDownload?.invoke(item)
                            },
                        ) {
                            Icon(painterResource(R.drawable.ic_download_24), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.download), fontFamily = PoppinsFamily)
                        }
                    }
                    if (onMarkRead != null) {
                        OutlinedButton(
                            onClick = {
                                dismiss()
                                onMarkRead?.invoke(item)
                            },
                        ) {
                            Text(stringResource(R.string.mark_as_read), fontFamily = PoppinsFamily)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MetaBadge(iconRes: Int, text: String, highlight: Boolean = false) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (highlight) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = if (highlight) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily),
                    color = if (highlight) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }

    companion object {
        fun show(
            fragmentManager: androidx.fragment.app.FragmentManager,
            chapter: MangaChapter,
            isDownloaded: Boolean,
            onRead: ((MangaChapter) -> Unit)?,
            onDownload: ((MangaChapter) -> Unit)?,
            onMarkRead: ((MangaChapter) -> Unit)?,
        ) {
            ChapterInfoSheet().apply {
                this.chapter = chapter
                this.isDownloaded = isDownloaded
                this.onRead = onRead
                this.onDownload = onDownload
                this.onMarkRead = onMarkRead
            }.show(fragmentManager, "chapter_info_${chapter.uniqueNumber().hashCode()}")
        }
    }
}
