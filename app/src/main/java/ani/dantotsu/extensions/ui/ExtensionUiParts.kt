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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.uniqueKeys
import ani.dantotsu.ui.theme.PoppinsFamily
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.source.model.SManga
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
            actions()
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
            .focusable()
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
                modifier = Modifier.align(Alignment.TopEnd).padding(3.dp),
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
    val borderMod = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(borderMod)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .focusable()
            .padding(if (displayMode == LibraryDisplayMode.ComfortableGrid) 2.dp else 0.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            NetworkImage(url = entry.coverUrl, modifier = Modifier.fillMaxSize())
            if (displayMode == LibraryDisplayMode.CompactGrid) {
                LibraryCardTitleScrim(entry.title, Modifier.align(Alignment.BottomCenter))
            }
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (sourceIcon != null) ExtensionSourceIconBadge(sourceIcon)
                if (showBadgeDownloaded && downloadCount > 0) DownloadedBadge(downloadCount)
                if (showBadgeUnread && entry.unreadCount > 0) UnreadBadge(entry.unreadCount)
            }
            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (entry.isAnime) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                        ) {
                            Text(
                                text = stringResource(R.string.anime),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                            )
                        }
                    }
                    ExtensionOngoingDot(entry.status)
                }
                ExtensionScoreBadge(entry.ratingScore)
            }
            if (selected) {
                Box(
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
        }
        if (displayMode == LibraryDisplayMode.ComfortableGrid) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun LibraryCardTitleScrim(title: String, modifier: Modifier) {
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
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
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
    if (status != SManga.ONGOING) return
    Box(
        modifier = modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(Color(0xFF6BF170))
            .border(2.dp, Color(0xFF208358), CircleShape),
    )
}

@Composable
fun ExtensionScoreBadge(score: Int?, modifier: Modifier = Modifier) {
    if (score == null || score <= 0) return
    val formatted = remember(score) {
        val normalized = if (score > 10) score / 10.0 else score.toDouble()
        String.format(Locale.US, "%.1f", normalized)
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color.Black.copy(alpha = 0.72f),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                painterResource(R.drawable.ic_round_star_24),
                contentDescription = null,
                tint = Color(0xFFFFD54F),
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold),
                color = Color.White,
            )
        }
    }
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
        Icon(
            painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp).alpha(0.75f),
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ext_categories), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), fontFamily = PoppinsFamily) }
        },
    )
}

@Composable
fun AssignCategoriesDialog(
    categories: List<LibraryCategory>,
    initialSelected: List<Int>,
    onAddCategory: ((String) -> Unit)? = null,
    onConfirm: (List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    val editable = categories.filter { it.id != 0 }
    var selected by remember(initialSelected) { mutableStateOf(initialSelected.toSet()) }
    var newCategoryName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ext_set_categories), fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (onAddCategory != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = newCategoryName,
                            onValueChange = { newCategoryName = it },
                            placeholder = { Text(stringResource(R.string.ext_category_name), fontFamily = PoppinsFamily) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            enabled = newCategoryName.isNotBlank(),
                            onClick = {
                                onAddCategory(newCategoryName)
                                newCategoryName = ""
                            },
                        ) { Text(stringResource(R.string.add), fontFamily = PoppinsFamily) }
                    }
                    HorizontalDivider()
                }
                if (editable.isEmpty()) {
                    Text(stringResource(R.string.ext_no_custom_categories), fontFamily = PoppinsFamily)
                } else {
                    editable.forEach { cat ->
                        val checked = cat.id in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selected = if (checked) selected - cat.id else selected + cat.id }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text(cat.name, fontFamily = PoppinsFamily)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selected.toList()) }) {
                Text(stringResource(R.string.save), fontFamily = PoppinsFamily)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), fontFamily = PoppinsFamily)
            }
        },
    )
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
