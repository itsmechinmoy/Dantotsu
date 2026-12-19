package ani.dantotsu.media.stacks

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import ani.dantotsu.ui.theme.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.connections.mangabaka.MangaBaka
import ani.dantotsu.connections.mangabaka.MangaBakaStack
import ani.dantotsu.media.Media
import ani.dantotsu.snackString
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.PoppinsFamily
import ani.dantotsu.util.TextBoxState
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.textBoxView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens a stack's page. */
fun openStack(context: Context, stack: MangaBakaStack, own: Boolean = false) {
    context.startActivity(
        Intent(context, StackActivity::class.java)
            .putExtra(StackActivity.EXTRA_ID, stack.id)
            .putExtra(StackActivity.EXTRA_TITLE, stack.title)
            .putExtra(StackActivity.EXTRA_OWN, own)
    )
}

/** A stack as a card: its first covers fanned out, the title, owner and counts. */
@Composable
fun StackCard(stack: MangaBakaStack, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(Modifier.fillMaxHeight().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverFan(stack.covers, coverWidth = 56.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    stack.title, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp),
                )
                stack.ownerName?.let {
                    Text(
                        it, color = MaterialTheme.colorScheme.primary, maxLines = 1,
                        style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                    )
                }
                Text(
                    stackCounts(stack), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** "12 titles · 4 votes · 3 saves", plus "Spoilers" / "Draft" where they apply. */
fun stackCounts(stack: MangaBakaStack): String = buildList {
    add("${stack.entryCount} ${if (stack.entryCount == 1) "title" else "titles"}")
    if (stack.voteCount > 0) add("${stack.voteCount} ${if (stack.voteCount == 1) "vote" else "votes"}")
    if (stack.saveCount > 0) add("${stack.saveCount} ${if (stack.saveCount == 1) "save" else "saves"}")
    if (stack.isSpoiler) add("Spoilers")
    when (stack.visibility) {
        "draft" -> add("Draft")
        "unlisted" -> add("Unlisted")
    }
}.joinToString(" · ")

/** Up to three covers, each overlapping the one before it. */
@Composable
fun CoverFan(covers: List<String>, coverWidth: Dp) {
    val shown = covers.take(3)
    val step = coverWidth * 0.45f
    val height = coverWidth * 1.45f
    Box(Modifier.width(coverWidth + step * (3 - 1)).height(height)) {
        if (shown.isEmpty()) {
            Box(Modifier.width(coverWidth).height(height).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface))
        }
        shown.forEachIndexed { i, url ->
            Box(
                Modifier.offset(x = step * i).width(coverWidth).height(height).clip(RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
            ) { NetworkImage(url, Modifier.fillMaxSize()) }
        }
    }
}

/** A titled horizontal row of stack cards with an arrow to see more. */
@Composable
fun StackRow(title: String, stacks: List<MangaBakaStack>, onMore: (() -> Unit)?, onOpen: (MangaBakaStack) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        // The same header as the other home rows: bold title, arrow to the full list.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f).padding(start = 32.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
            )
            if (onMore != null) {
                androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), title,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 12.dp).clickable(onClick = onMore).padding(MaterialTheme.padding.small),
                )
            }
        }
        // Every card the same size, whatever its title's length.
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(stacks, key = { it.id }) { s -> StackCard(s, Modifier.width(300.dp).height(112.dp)) { onOpen(s) } }
        }
    }
}

/** The MangaBaka series id behind [media], when it has one. */
suspend fun mangaBakaSeriesId(media: Media): Long? = MangaBaka.query.findMangaBakaId(media)

/**
 * "Add to stack": lists the user's own stacks (those that already hold the title or are full
 * are left out) plus "New stack…", which makes a draft holding just this title.
 */
fun showAddToStack(context: Context, scope: CoroutineScope, media: Media) {
    if (MangaBaka.token == null) {
        snackString(context.getString(R.string.mangabaka_login_needed))
        return
    }
    if (!MangaBaka.hasScope("stack.write")) {
        snackString(context.getString(R.string.mangabaka_relogin_stacks))
        return
    }
    scope.launch {
        val seriesId = withContext(Dispatchers.IO) { mangaBakaSeriesId(media) }
        if (seriesId == null) {
            snackString(context.getString(R.string.stack_not_on_mangabaka))
            return@launch
        }
        val own = withContext(Dispatchers.IO) { MangaBaka.stacks.mineForSeries(seriesId) }.filter { it.canAdd }
        val names = own.map { "${it.title} (${it.entryCount})" } + context.getString(R.string.new_stack)
        context.customAlertDialog().apply {
            setTitle(context.getString(R.string.add_to_stack))
            singleChoiceItems(names.toTypedArray()) { i ->
                if (i == own.size) {
                    askNewStack(context, scope, seriesId)
                } else scope.launch {
                    val ok = withContext(Dispatchers.IO) { MangaBaka.stacks.addEntry(own[i].id, seriesId) }
                    snackString(context.getString(if (ok) R.string.added_to_stack else R.string.stack_update_failed, own[i].title))
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }
}

private fun askNewStack(context: Context, scope: CoroutineScope, seriesId: Long) {
    val box = TextBoxState()
    context.customAlertDialog().apply {
        setTitle(context.getString(R.string.new_stack))
        setCustomView(context.textBoxView(box, context.getString(R.string.stack_title_hint), context.getString(R.string.new_stack_desc), singleLine = true))
        setPosButton(R.string.ok) {
            val title = box.text.trim()
            if (title.isEmpty()) return@setPosButton
            scope.launch {
                val id = withContext(Dispatchers.IO) { MangaBaka.stacks.create(title, null, listOf(seriesId)) }
                snackString(context.getString(if (id != null) R.string.added_to_stack else R.string.stack_update_failed, title))
            }
        }
        setNegButton(R.string.cancel)
        show()
    }
}

/** Spacer for stack lists. */
@Composable
fun StackGap() = Box(Modifier.size(12.dp))
