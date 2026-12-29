package ani.dantotsu.media.manga

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.components.sheetScroller
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.ui.theme.padding
import eu.kanade.tachiyomi.source.model.SManga

/**
 * Bottom sheet showing tachiyomix 1.7 [SManga] source metadata: banner, alternate titles,
 * rating score/votes, stats (views/likes/followers), content rating, original language,
 * reading mode, extra info pairs, external links, and related titles.
 */
class SMangaAboutSheet : ComposeBottomSheetFragment() {

    var snapshot: MangaMetaSnapshot? = null
    var onRelatedClick: ((SManga) -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = requireContext().sheetScroller { Content() }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    override fun Content() {
        val data = snapshot ?: run { dismissAllowingStateLoss(); return }
        val sManga = data.sManga
        val context = LocalContext.current

        SheetSurface {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                sManga.banner?.takeIf { it.isNotBlank() }?.let { bannerUrl ->
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium)) {
                        NetworkImage(
                            url = bannerUrl,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = sManga.title.ifBlank { data.sourceName },
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    val metaSub = listOfNotNull(
                        data.sourceName.takeIf { it.isNotBlank() },
                        formatMangaStatus(context, sManga.status),
                        formatContentRating(context, sManga.contentRating),
                        sManga.originalLanguage?.takeIf { it.isNotBlank() }?.let(::languageDisplayName),
                        sManga.readingMode?.name,
                    ).joinToString(" · ")
                    if (metaSub.isNotBlank()) {
                        Text(
                            text = metaSub,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    val hasMetrics = sManga.rating != null || sManga.score != null ||
                        sManga.stats.views != null || sManga.stats.likes != null || sManga.stats.followers != null
                    if (hasMetrics) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val rating = sManga.rating
                            if (rating != null) {
                                val votesStr = rating.votes?.let { " (${formatCompactCount(it.toLong())})" }.orEmpty()
                                MetricPill(R.drawable.ic_round_star_24, "${rating.score / 10.0}$votesStr")
                            } else if (sManga.score != null) {
                                MetricPill(R.drawable.ic_round_star_24, "${sManga.score!! / 10.0}")
                            }
                            sManga.stats.views?.let {
                                MetricPill(R.drawable.ic_round_remove_red_eye_24, "${formatCompactCount(it)} ${stringResource(R.string.meta_views)}")
                            }
                            sManga.stats.likes?.let {
                                MetricPill(R.drawable.ic_round_star_24, "${formatCompactCount(it)} ${stringResource(R.string.meta_likes)}")
                            }
                            sManga.stats.followers?.let {
                                MetricPill(R.drawable.ic_round_person_24, "${formatCompactCount(it)} ${stringResource(R.string.meta_followers)}")
                            }
                        }
                    }

                    if (sManga.altTitles.isNotEmpty()) {
                        SectionTitle(stringResource(R.string.alt_titles))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            sManga.altTitles.forEach { alt ->
                                AssistChip(onClick = {}, label = { Text(alt, fontFamily = PoppinsFamily) })
                            }
                        }
                    }

                    if (sManga.extraInfo.isNotEmpty()) {
                        HorizontalDivider()
                        SectionTitle(stringResource(R.string.extra_info))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                sManga.extraInfo.forEach { info ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            text = info.label,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = info.value,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (sManga.externalLinks.isNotEmpty()) {
                        HorizontalDivider()
                        SectionTitle(stringResource(R.string.external_links))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            sManga.externalLinks.forEach { link ->
                                val label = if (!link.language.isNullOrBlank()) "${link.label} (${link.language})" else link.label
                                AssistChip(
                                    onClick = { openLinkInBrowser(link.url) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_open_24), null, Modifier.size(16.dp)) },
                                    label = { Text(label, fontFamily = PoppinsFamily) },
                                )
                            }
                        }
                    }

                    if (data.related.isNotEmpty()) {
                        HorizontalDivider()
                        SectionTitle(stringResource(R.string.related_titles))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            data.related.forEach { rel ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = onRelatedClick != null) {
                                            dismiss()
                                            onRelatedClick?.invoke(rel)
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        rel.thumbnail_url?.takeIf { it.isNotBlank() }?.let { cover ->
                                            NetworkImage(
                                                url = cover,
                                                modifier = Modifier.size(width = 44.dp, height = 62.dp).clip(RoundedCornerShape(8.dp)),
                                            )
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = rel.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            rel.author?.takeIf { it.isNotBlank() }?.let { authorLabel ->
                                                Text(
                                                    text = authorLabel,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.alpha(0.85f),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SectionTitle(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
        )
    }

    @Composable
    private fun MetricPill(iconRes: Int, label: String) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(painterResource(iconRes), null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(label, style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily), color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }

    companion object {
        fun show(
            fragmentManager: androidx.fragment.app.FragmentManager,
            snapshot: MangaMetaSnapshot,
            onRelatedClick: ((SManga) -> Unit)? = null,
        ) {
            SMangaAboutSheet().apply {
                this.snapshot = snapshot
                this.onRelatedClick = onRelatedClick
            }.show(fragmentManager, "smanga_about")
        }
    }
}
