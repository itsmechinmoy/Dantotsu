package ani.dantotsu.settings

import androidx.compose.runtime.saveable.rememberSaveable
import ani.dantotsu.ui.theme.padding
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import ani.dantotsu.R
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.components.SheetSurface
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private typealias Subscription = SubscriptionHelper.Companion.SubscribeMedia

/** The user's subscriptions grouped by source; a source expands to its media and can be cleared. */
class SubscriptionsBottomDialog : ComposeBottomSheetFragment() {
    private var subscriptions: Map<Int, Subscription> = mapOf()
    private val animeExtension: AnimeExtensionManager = Injekt.get()
    private val mangaExtensions: MangaExtensionManager = Injekt.get()
    private val novelExtensions: NovelExtensionManager = Injekt.get()

    @Composable
    override fun Content() {
        val groups: SnapshotStateMap<String, SnapshotStateList<Subscription>> = remember {
            mutableStateMapOf<String, SnapshotStateList<Subscription>>().apply {
                subscriptions.values.groupBy {
                    if (it.isAnime) SubscriptionHelper.getAnimeParser(it.id, it.isAdult).name
                    else SubscriptionHelper.getMangaParser(it.id, it.isAdult).name
                }.forEach { (name, list) -> put(name, mutableStateListOf<Subscription>().apply { addAll(list) }) }
            }
        }
        val expanded = remember { mutableStateMapOf<String, Boolean>() }
        var filter by remember { mutableStateOf<String?>(null) }
        var menuOpen by rememberSaveable { mutableStateOf(false) }
        val context = LocalContext.current
        val allLabel = stringResource(R.string.all)

        SheetSurface {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.subscriptions),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    modifier = Modifier.weight(1f).height(48.dp).wrapContentHeight(Alignment.CenterVertically),
                )
                Box {
                    Icon(
                        painterResource(R.drawable.ic_round_filter_list_24),
                        contentDescription = stringResource(R.string.filter),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp).clickable { menuOpen = true }.padding(6.dp),
                    )
                    ani.dantotsu.ui.components.AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text(allLabel) }, onClick = { filter = null; menuOpen = false })
                        groups.keys.sorted().forEach { name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { filter = name; menuOpen = false })
                        }
                    }
                }
            }
            LazyColumn(contentPadding = PaddingValues(vertical = 16.dp)) {
                val visible = groups.keys.sorted().filter { filter == null || it == filter }
                visible.forEach { name ->
                    val list = groups[name] ?: return@forEach
                    item(key = "group:$name") {
                        SourceRow(
                            name = name,
                            count = list.size,
                            icon = parserIcon(name),
                            onClick = { expanded[name] = expanded[name] != true },
                            onClear = {
                                context.customAlertDialog().apply {
                                    setTitle(R.string.remove_all_subscriptions)
                                    setMessage(R.string.remove_all_subscriptions_desc, name)
                                    setPosButton(R.string.ok) {
                                        list.forEach { SubscriptionHelper.deleteSubscription(it.id, false) }
                                        groups.remove(name)
                                    }
                                    setNegButton(R.string.cancel)
                                    show()
                                }
                            },
                        )
                    }
                    if (expanded[name] == true) {
                        items(list.toList(), key = { "sub:${it.id}" }) { media ->
                            SubscriptionRow(media) {
                                SubscriptionHelper.deleteSubscription(media.id, true)
                                list.remove(media)
                                if (list.isEmpty()) groups.remove(name)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun parserIcon(parserName: String): Drawable? =
        animeExtension.installedExtensionsFlow.value.find { it.name == parserName }?.icon
            ?: mangaExtensions.installedExtensionsFlow.value.find { it.name == parserName }?.icon

    @Composable
    private fun SourceRow(name: String, count: Int, icon: Drawable?, onClick: () -> Unit, onClear: () -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onClear)
                // the old row gave the icon a left margin of 28 raw pixels
                .padding(start = with(androidx.compose.ui.platform.LocalDensity.current) { 28.toDp() }, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val bitmap = remember(icon) { icon?.toBitmap()?.asImageBitmap() }
            if (bitmap != null) {
                Image(bitmap, contentDescription = null, modifier = Modifier.size(40.dp))
            } else {
                Box(Modifier.size(40.dp))
            }
            Text(
                name,
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
                modifier = Modifier.weight(1f).padding(start = 9.dp),
            )
            if (count > 0) {
                Text(
                    count.toString(),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                    modifier = Modifier.padding(12.dp),
                )
            }
            Icon(
                painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp).rotate(180f),
            )
            Icon(
                painterResource(R.drawable.ic_round_delete_24),
                contentDescription = stringResource(R.string.delete),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = 10.dp, end = 10.dp).clickable(onClick = onClear),
            )
        }
    }

    @Composable
    private fun SubscriptionRow(media: Subscription, onDelete: () -> Unit) {
        val context = LocalContext.current
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clickable {
                    context.startActivity(Intent(context, MediaDetailsActivity::class.java).putExtra("mediaId", media.id))
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NetworkImage(
                media.image,
                Modifier.padding(MaterialTheme.padding.medium).size(width = 108.dp, height = 160.dp).clip(RoundedCornerShape(16.dp)),
            )
            Text(
                media.name,
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                modifier = Modifier.weight(1f),
            )
            Icon(
                painterResource(R.drawable.ic_round_close_24),
                contentDescription = stringResource(R.string.delete),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(end = 8.dp).size(28.dp).clickable(onClick = onDelete),
            )
        }
    }

    companion object {
        fun newInstance(subscriptions: Map<Int, Subscription>): SubscriptionsBottomDialog {
            val dialog = SubscriptionsBottomDialog()
            dialog.subscriptions = subscriptions
            return dialog
        }
    }
}
