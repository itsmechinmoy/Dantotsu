package ani.dantotsu.extensions.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.fragment.app.FragmentActivity
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.dantotsu.R
import ani.dantotsu.connections.extensions.ExtensionLibraryStore
import ani.dantotsu.connections.extensions.LibraryCategory
import ani.dantotsu.connections.extensions.LibraryDisplayMode
import ani.dantotsu.connections.extensions.LibraryEntry
import ani.dantotsu.connections.extensions.LibrarySortMode
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.settings.ServiceSwitcherDialog
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.EmptyStateIcon
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Serializable
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun openExtensionMediaDetails(context: Context, entry: LibraryEntry, deeplinkChapterUrl: String? = null) {
    val media = ExtensionLibraryStore.toMedia(entry)
    val intent = Intent(context, MediaDetailsActivity::class.java).apply {
        putExtra("media", media as Serializable)
        if (!deeplinkChapterUrl.isNullOrBlank()) {
            putExtra("deeplinkChapterUrl", deeplinkChapterUrl)
        }
    }
    context.startActivity(intent)
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@Composable
fun MihonHeaderBar(
    title: String,
    countBadge: Int? = null,
    searchVisible: Boolean = false,
    searchQuery: String = "",
    onSearchQueryChange: ((String) -> Unit)? = null,
    onSearchSubmit: ((String) -> Unit)? = null,
    onToggleSearch: (() -> Unit)? = null,
    showAccountButton: Boolean = true,
    actions: @Composable () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (countBadge != null && countBadge > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = countBadge.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (onToggleSearch != null) {
                IconButton(onClick = onToggleSearch) {
                    Icon(
                        painterResource(if (searchVisible) R.drawable.ic_round_close_24 else R.drawable.ic_round_search_24),
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                actions()
            }
            if (showAccountButton) HeaderAccountAction()
        }
        AnimatedVisibility(visible = searchVisible && onSearchQueryChange != null) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { onSearchQueryChange?.invoke(it) },
                placeholder = { Text(stringResource(R.string.search), fontFamily = PoppinsFamily) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit?.invoke(searchQuery) }),
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange?.invoke("") }) {
                            Icon(painterResource(R.drawable.ic_round_close_24), contentDescription = null)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HeaderAccountAction() {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .padding(start = 6.dp)
            .size(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            .combinedClickable(
                onClick = {
                    val act = context.findFragmentActivity() ?: return@combinedClickable
                    SettingsDialogFragment.newInstance(SettingsDialogFragment.Companion.PageType.HOME)
                        .show(act.supportFragmentManager, "dialog")
                },
                onLongClick = {
                    val act = context.findFragmentActivity() ?: return@combinedClickable
                    ServiceSwitcherDialog.show(act)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_extension),
            contentDescription = stringResource(R.string.switch_service),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
fun MihonLibraryItemCard(
    entry: LibraryEntry,
    displayMode: LibraryDisplayMode,
    selected: Boolean,
    showBadgeUnread: Boolean = true,
    downloadCount: Int = 0,
    showBadgeDownloaded: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (displayMode == LibraryDisplayMode.List) {
        MihonLibraryListRow(entry, selected, showBadgeUnread, downloadCount, showBadgeDownloaded, onClick, onLongClick)
    } else {
        MihonLibraryGridCard(entry, displayMode, selected, showBadgeUnread, downloadCount, showBadgeDownloaded, onClick, onLongClick)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MihonLibraryListRow(
    entry: LibraryEntry,
    selected: Boolean,
    showBadgeUnread: Boolean,
    downloadCount: Int,
    showBadgeDownloaded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val sourceIcon = rememberExtensionIcon(entry.sourceId, entry.isAnime)
    val borderMod = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(borderMod)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            NetworkImage(
                url = entry.coverUrl,
                modifier = Modifier.size(width = 48.dp, height = 68.dp).clip(RoundedCornerShape(8.dp)),
            )
            ExtensionOngoingDot(
                status = entry.status,
                modifier = Modifier.align(Alignment.BottomStart).padding(3.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = listOfNotNull(
                    entry.sourceName,
                    stringResource(if (entry.isAnime) R.string.anime else R.string.manga),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = PoppinsFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            ExtensionScoreBadge(entry.ratingScore)
            if (sourceIcon != null) ExtensionSourceIconBadge(sourceIcon)
            if (showBadgeDownloaded && downloadCount > 0) DownloadedBadge(downloadCount)
            if (showBadgeUnread && entry.unreadCount > 0) UnreadBadge(entry.unreadCount)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MihonLibraryGridCard(
    entry: LibraryEntry,
    displayMode: LibraryDisplayMode,
    selected: Boolean,
    showBadgeUnread: Boolean,
    downloadCount: Int,
    showBadgeDownloaded: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val sourceIcon = rememberExtensionIcon(entry.sourceId, entry.isAnime)
    ExtensionCoverCard(
        title = entry.title,
        coverUrl = entry.coverUrl,
        status = entry.status,
        ratingScore = entry.ratingScore,
        comfortable = displayMode == LibraryDisplayMode.ComfortableGrid,
        showTitle = displayMode != LibraryDisplayMode.CoverOnlyGrid,
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        topStartBadges = {
            if (sourceIcon != null) ExtensionSourceIconBadge(sourceIcon)
            if (showBadgeDownloaded && downloadCount > 0) DownloadedBadge(downloadCount)
            if (showBadgeUnread && entry.unreadCount > 0) UnreadBadge(entry.unreadCount)
        },
        topEndTag = if (entry.isAnime) stringResource(R.string.anime) else null,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ExtensionCoverCard(
    title: String,
    coverUrl: String,
    status: Int,
    ratingScore: Int? = null,
    comfortable: Boolean = false,
    showTitle: Boolean = true,
    selected: Boolean = false,
    topStartTag: String? = null,
    topEndTag: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onAddClick: (() -> Unit)? = null,
    topStartBadges: @Composable () -> Unit = {},
) {
    val borderMod = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier
    val clickMod = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(borderMod)
            .then(clickMod)
            .padding(if (comfortable) 2.dp else 0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            NetworkImage(url = coverUrl, modifier = Modifier.fillMaxSize())
            if (showTitle && !comfortable) {
                LibraryCardTitleScrim(
                    title = title,
                    startPadding = if (status == SManga.ONGOING) 22.dp else 8.dp,
                    endPadding = coverScrimEndPadding(onAddClick != null, ratingScore),
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            ExtensionCoverTopBadges(
                ratingScore = if (onAddClick != null) ratingScore else null,
                topStartTag = topStartTag,
                topEndTag = topEndTag,
                topStartBadges = topStartBadges,
                modifier = Modifier.matchParentSize(),
            )
            ExtensionCoverBottomOverlays(
                status = status,
                ratingScore = ratingScore,
                inLibrary = topStartTag != null,
                selected = selected,
                onAddClick = onAddClick,
                modifier = Modifier.matchParentSize(),
            )
        }
        if (showTitle && comfortable) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp, bottom = 4.dp),
            )
        }
    }
}

private fun coverScrimEndPadding(hasAddButton: Boolean, ratingScore: Int?): Dp = when {
    hasAddButton -> 42.dp
    ratingScore != null && ratingScore > 0 -> 54.dp
    else -> 8.dp
}

@Composable
private fun ExtensionCoverBottomOverlays(
    status: Int,
    ratingScore: Int?,
    inLibrary: Boolean,
    selected: Boolean,
    onAddClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        ExtensionOngoingDot(
            status = status,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
        )
        if (onAddClick != null) {
            ExtensionCoverAddButton(
                inLibrary = inLibrary,
                onClick = onAddClick,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        } else {
            ExtensionScoreBadge(
                score = ratingScore,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
        if (selected) ExtensionCoverSelectionOverlay()
    }
}

@Composable
private fun ExtensionCoverTopBadges(
    ratingScore: Int?,
    topStartTag: String?,
    topEndTag: String?,
    topStartBadges: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Row(
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (topStartTag != null) ExtensionBadgePill(topStartTag)
            topStartBadges()
        }
        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (topEndTag != null) {
                ExtensionBadgePill(
                    text = topEndTag,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            ExtensionScoreBadge(ratingScore)
        }
    }
}

@Composable
private fun ExtensionCoverAddButton(
    inLibrary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier = modifier
            .padding(6.dp)
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(if (inLibrary) R.drawable.ic_check else R.drawable.ic_add),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ExtensionCoverSelectionOverlay() {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
    }
}

@Composable
fun ExtensionBadgePill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun LibraryCardTitleScrim(
    title: String,
    startPadding: Dp = 8.dp,
    endPadding: Dp = 8.dp,
    modifier: Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().height(72.dp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = startPadding, top = 8.dp, end = endPadding, bottom = 8.dp),
        )
    }
}

@Composable
fun UnreadBadge(count: Int) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.primary,
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun rememberExtensionIcon(sourceId: Long, isAnime: Boolean): Drawable? {
    if (isAnime) {
        val animeExts by Injekt.get<AnimeExtensionManager>().installedExtensionsFlow.collectAsState()
        return remember(animeExts, sourceId) {
            animeExts.firstOrNull { ext -> ext.sources.any { it.id == sourceId } }?.icon
        }
    }
    val mangaExts by Injekt.get<MangaExtensionManager>().installedExtensionsFlow.collectAsState()
    return remember(mangaExts, sourceId) {
        mangaExts.firstOrNull { ext -> ext.sources.any { it.id == sourceId } }?.icon
    }
}

@Composable
fun ExtensionSourceIconBadge(icon: Drawable, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = modifier
            .size(22.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
            },
            update = { iv -> iv.setImageDrawable(icon) },
            modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
    }
}

@Composable
fun ExtensionOngoingDot(status: Int, modifier: Modifier = Modifier) {
    if (status == SManga.ONGOING) ani.dantotsu.media.OngoingDot(modifier)
}

@Composable
fun ExtensionScoreBadge(score: Int?, modifier: Modifier = Modifier) {
    if (score == null || score <= 0) return
    val formatted = remember(score) {
        val normalized = if (score > 10) score / 10.0 else score.toDouble()
        String.format(Locale.US, "%.1f", normalized)
    }
    ani.dantotsu.media.ScoreBadge(scoreText = formatted, modifier = modifier)
}

@Composable
fun DownloadedBadge(count: Int) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondary,
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSecondary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun EmptyStateMessage(iconRes: Int, message: String, ctaLabel: String? = null, onCta: (() -> Unit)? = null) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmptyStateIcon(
            icon = iconRes,
            tint = MaterialTheme.colorScheme.primary,
            size = 48.dp,
            alpha = 0.75f,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = PoppinsFamily),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (ctaLabel != null && onCta != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onCta) {
                Text(ctaLabel, fontFamily = PoppinsFamily)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionSheetDialog(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = null,
        containerColor = Color.Transparent,
    ) {
        SheetSurface {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun ManageCategoriesDialog(
    categories: List<LibraryCategory>,
    onAdd: (String) -> Unit,
    onRename: (Int, String) -> Unit,
    onDelete: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<LibraryCategory?>(null) }
    var editName by remember { mutableStateOf("") }

    ExtensionSheetDialog(onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.ext_categories),
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                placeholder = { Text(stringResource(R.string.ext_category_name), fontFamily = PoppinsFamily) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                enabled = newName.isNotBlank(),
                onClick = {
                    onAdd(newName)
                    newName = ""
                },
            ) { Text(stringResource(R.string.add), fontFamily = PoppinsFamily) }
        }
        HorizontalDivider()
        categories.forEach { cat ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = cat.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = PoppinsFamily),
                    modifier = Modifier.weight(1f),
                )
                if (cat.id != 0) {
                    IconButton(onClick = { editing = cat; editName = cat.name }) {
                        Icon(painterResource(R.drawable.ic_round_edit_note_24), contentDescription = null)
                    }
                    IconButton(onClick = { onDelete(cat.id) }) {
                        Icon(painterResource(R.drawable.ic_round_delete_24), contentDescription = null)
                    }
                }
            }
        }
        if (editing != null) {
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editName,
                    onValueChange = { editName = it },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    editing?.let { onRename(it.id, editName) }
                    editing = null
                }) { Text(stringResource(R.string.save), fontFamily = PoppinsFamily) }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), fontFamily = PoppinsFamily) }
        }
    }
}

/**
 * Shared category assignment dialog built on [customAlertDialog] (`multiChoiceItems`) so both
 * `ExtensionLibraryFragment` and `MediaDetailsActivity` share one consistent dialog flow.
 */
fun showAssignCategoriesDialog(
    context: Context,
    scope: CoroutineScope,
    categories: List<LibraryCategory>,
    entryIds: Set<String>,
    initialSelected: List<Int>,
    onApplied: () -> Unit = {},
) {
    val editable = categories.filter { it.id != 0 }
    if (editable.isEmpty()) {
        promptCreateCategory(context, scope, entryIds, initialSelected, onApplied)
        return
    }
    val labels = editable.map { it.name }.toTypedArray()
    val checked = editable.map { it.id in initialSelected }.toBooleanArray()
    context.customAlertDialog().apply {
        setTitle(R.string.ext_set_categories)
        multiChoiceItems(labels, checked) { }
        setNeutralButton(R.string.add) {
            val selectedSoFar = editable.filterIndexed { i, _ -> checked[i] }.map { it.id }
            promptCreateCategory(context, scope, entryIds, selectedSoFar, onApplied)
        }
        setPosButton(R.string.save) {
            val chosenIds = editable.filterIndexed { i, _ -> checked[i] }.map { it.id }
            scope.launch {
                ExtensionLibraryStore.setEntryCategories(entryIds, chosenIds)
                snackString(context.getString(R.string.success))
                onApplied()
            }
        }
        setNegButton(R.string.cancel)
        show()
    }
}

private fun promptCreateCategory(
    context: Context,
    scope: CoroutineScope,
    entryIds: Set<String>,
    initialSelected: List<Int>,
    onApplied: () -> Unit,
) {
    val input = android.widget.EditText(context).apply {
        hint = context.getString(R.string.ext_category_name)
    }
    context.customAlertDialog().apply {
        setTitle(R.string.ext_categories)
        setCustomView(input)
        setPosButton(R.string.add) {
            val clean = input.text?.toString()?.trim().orEmpty()
            if (clean.isNotEmpty()) {
                scope.launch {
                    val created = ExtensionLibraryStore.addCategory(clean)
                    val updatedCats = ExtensionLibraryStore.state.value.categories
                    val nextSelected = if (created != null) (initialSelected + created.id).distinct() else initialSelected
                    showAssignCategoriesDialog(context, scope, updatedCats, entryIds, nextSelected, onApplied)
                }
            }
        }
        setNegButton(R.string.cancel)
        show()
    }
}

fun formatRelativeDateHeader(context: Context, timestampMs: Long): String {
    val calNow = Calendar.getInstance()
    val calThen = Calendar.getInstance().apply { timeInMillis = timestampMs }
    val diffDays = ((calNow.timeInMillis / 86_400_000L) - (calThen.timeInMillis / 86_400_000L)).toInt()
    return when (diffDays) {
        0 -> context.getString(R.string.today)
        1 -> context.getString(R.string.yesterday)
        in 2..6 -> "$diffDays ${context.getString(R.string.days_ago)}"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(timestampMs))
    }
}
