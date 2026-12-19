package ani.dantotsu.profile.service

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.MediaServiceType
import ani.dantotsu.copyToClipboard
import ani.dantotsu.initActivity
import ani.dantotsu.media.InfoRow
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.TitledRecycler
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.ui.components.NetworkImage
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.ui.theme.PoppinsFamily
import com.flaviofaria.kenburnsview.KenBurnsView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate

/** Holds the profile while it loads; `failed` is set when the service sent nothing usable. */
class ServiceProfileViewModel : ViewModel() {
    data class State(val profile: ServiceProfile? = null, val failed: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var started = false

    fun load(service: MediaServiceType, username: String?) {
        if (started) return
        started = true
        viewModelScope.launch(Dispatchers.IO) {
            val profile = runCatching { ServiceProfiles.load(service, username) }.getOrNull()
            _state.value = State(profile, failed = profile == null)
        }
    }
}

/**
 * The signed-in user's profile on MAL, MangaBaka or Comick. Its header matches the AniList
 * profile; below it come the stats cards, the activity heatmap (MangaBaka) and media rows.
 */
class ServiceProfileActivity : AppCompatActivity() {
    private val model: ServiceProfileViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        val service = intent.getStringExtra(EXTRA_SERVICE)?.let { MediaServiceType.fromId(it) }
            ?: MediaServiceType.current()
        model.load(service, intent.getStringExtra(EXTRA_USERNAME))
        setContent {
            DantotsuTheme {
                val state by model.state.collectAsState()
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    val profile = state.profile
                    when {
                        profile != null -> Body(profile)
                        state.failed -> Text(
                            getString(R.string.profile_load_failed), color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.Center).padding(32.dp),
                        )
                        else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }

    @Composable
    private fun Body(p: ServiceProfile) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
            item { Header(p) }
            item { Counters(p) }
            p.bio?.let { bio ->
                item {
                    Text(
                        bio, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp),
                    )
                }
            }
            p.texts.forEachIndexed { i, (title, body) ->
                item(key = "t:$i") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp)) {
                        if (title.isNotBlank()) Text(
                            title, color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                        )
                        Text(body, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                    }
                }
            }
            p.groups.forEach { group -> item(key = "g:${group.title}") { StatCard(group) } }
            // The Activity heading opens the feed (the user's own includes private entries and removals).
            val openFeed: (() -> Unit)? = p.activityUser?.let { user ->
                {
                    ani.dantotsu.media.mangabaka.MangaBakaActivityFeedActivity.open(
                        this@ServiceProfileActivity, username = user.takeUnless { p.isSelf }, title = getString(R.string.activity),
                    )
                }
            }
            if (p.heatmap.isNotEmpty() || openFeed != null) item { Heatmap(p.heatmap, openFeed) }
            if (p.stacks.isNotEmpty()) item {
                Box(Modifier.padding(top = 16.dp)) {
                    ani.dantotsu.media.stacks.StackRow(
                        getString(R.string.stacks), p.stacks,
                        onMore = { ani.dantotsu.media.stacks.StacksActivity.open(this@ServiceProfileActivity, username = p.stacksUser, title = getString(R.string.stacks_by, p.name)) },
                    ) { ani.dantotsu.media.stacks.openStack(this@ServiceProfileActivity, it, own = p.isSelf) }
                }
            }
            p.rows.forEachIndexed { i, row ->
                item(key = "r:$i") {
                    Box(Modifier.padding(top = 16.dp)) {
                        val stackId = row.stackId
                        val openStack: (() -> Unit)? = stackId?.let {
                            {
                                startActivity(
                                    Intent(this@ServiceProfileActivity, ani.dantotsu.media.stacks.StackActivity::class.java)
                                        .putExtra(ani.dantotsu.media.stacks.StackActivity.EXTRA_ID, it)
                                        .putExtra(ani.dantotsu.media.stacks.StackActivity.EXTRA_TITLE, row.title)
                                        .putExtra(ani.dantotsu.media.stacks.StackActivity.EXTRA_OWN, p.isSelf)
                                )
                            }
                        }
                        TitledRecycler(row.title, row, onMore = openStack) { MediaAdaptor(0, ArrayList(row.media), this@ServiceProfileActivity) }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun Header(p: ServiceProfile) {
        val statusBar = with(LocalDensity.current) { statusBarHeight.toDp() }
        val animated = remember { PrefManager.getVal<Boolean>(PrefName.BannerAnimations) }
        var menuOpen by rememberSaveable { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth().height(200.dp + statusBar)) {
            AndroidView(
                factory = { ctx ->
                    (if (animated) KenBurnsView(ctx) else ImageView(ctx)).apply {
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        blurImage(this, p.banner)
                    }
                },
                modifier = Modifier.fillMaxSize().clipToBounds(),
            )
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(colorResource(R.color.nav_bg_inv), MaterialTheme.colorScheme.background)))
                    .combinedClickable(
                        interactionSource = null, indication = null, onClick = {},
                        onLongClick = { ImageViewDialog.newInstance(this@ServiceProfileActivity, getString(R.string.banner, p.name), p.banner ?: "") },
                    )
            )
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(82.dp).clip(CircleShape).combinedClickable(
                        onClick = {},
                        onLongClick = { ImageViewDialog.newInstance(this@ServiceProfileActivity, getString(R.string.avatar, p.name), p.avatar ?: "") },
                    )
                ) { NetworkImage(p.avatar, Modifier.fillMaxSize()) }
                Text(
                    p.name, color = MaterialTheme.colorScheme.primary,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
                    modifier = Modifier.padding(top = 10.dp).clickable { copyToClipboard(p.name, true) },
                )
            }
            Box(
                Modifier.statusBarsPadding().padding(20.dp).size(32.dp).clip(CircleShape)
                    .background(colorResource(R.color.nav_bg)).clickable { onBackPressedDispatcher.onBackPressed() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_round_close_24), null, tint = colorResource(R.color.bg_opp), modifier = Modifier.size(24.dp))
            }
            val url = p.webUrl
            if (url != null) Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 20.dp, end = 16.dp)) {
                Icon(
                    painterResource(R.drawable.ic_round_dots_vertical_24), null, tint = colorResource(R.color.bg_opp),
                    modifier = Modifier.size(32.dp).clickable { menuOpen = true },
                )
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(getString(R.string.view_on_site, serviceName(p.service))) },
                        onClick = { menuOpen = false; openLinkInBrowser(url) },
                    )
                    DropdownMenuItem(
                        text = { Text(getString(R.string.share_profile)) },
                        onClick = {
                            menuOpen = false
                            val share = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, url) }
                            startActivity(Intent.createChooser(share, "Share Profile"))
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun Counters(p: ServiceProfile) {
        Surface(
            shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 2.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                p.counters.forEachIndexed { i, c ->
                    if (i > 0) Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                    val style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    // Lists open only for the user's own profile (the list screen shows the signed-in user's).
                    val click = c.anime?.takeIf { p.isSelf }?.let { anime ->
                        Modifier.clickable {
                            startActivity(
                                Intent(this@ServiceProfileActivity, ListActivity::class.java)
                                    .putExtra("anime", anime).putExtra("userId", 0).putExtra("username", p.name)
                            )
                        }
                    } ?: Modifier
                    Column(
                        Modifier.weight(1f).then(click).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(String.format(java.util.Locale.getDefault(), "%,d", c.count), color = MaterialTheme.colorScheme.primary, style = style)
                        Text(c.label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = style, maxLines = 1)
                    }
                }
            }
        }
    }

    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    private fun StatCard(group: ProfileStatGroup) {
        Surface(
            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 16.dp),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    group.title, color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                )
                val total = group.statuses.sumOf { it.count }
                if (total > 0) {
                    Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                        group.statuses.forEach { s ->
                            Box(Modifier.weight(s.count.toFloat()).fillMaxHeight().background(Color(s.color)))
                        }
                    }
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        group.statuses.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(s.color)))
                                Text(
                                    "${s.label} ${s.count}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                                    modifier = Modifier.padding(start = 4.dp),
                                )
                            }
                        }
                    }
                }
                Column(Modifier.padding(top = 8.dp)) {
                    group.stats.forEach { InfoRow(it.label, it.value) }
                }
            }
        }
    }

    /**
     * Daily list updates over the last 26 weeks, one column per week, like the site's heatmap.
     * The heading opens the activity feed when [onOpen] is given; tapping a day shows its count.
     */
    @Composable
    private fun Heatmap(days: Map<LocalDate, Int>, onOpen: (() -> Unit)?) {
        val weeks = 26
        val today = LocalDate.now()
        val start = today.minusWeeks((weeks - 1).toLong()).with(DayOfWeek.MONDAY)
        val max = (days.values.maxOrNull() ?: 1).coerceAtLeast(1)
        val primary = MaterialTheme.colorScheme.primary
        val empty = MaterialTheme.colorScheme.surfaceVariant
        var picked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<LocalDate?>(null) }
        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    getString(R.string.activity), color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                    modifier = Modifier.weight(1f).padding(horizontal = 32.dp, vertical = 8.dp),
                )
                if (onOpen != null) androidx.compose.material3.Icon(
                    androidx.compose.ui.res.painterResource(eltos.simpledialogfragment.R.drawable.ic_arrow_forward), null,
                    tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(end = 20.dp),
                )
            }
            if (days.isEmpty()) return@Column
            Row(
                Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)).padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                for (w in 0 until weeks) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (d in 0 until 7) {
                            val date = start.plusDays((w * 7 + d).toLong())
                            val count = days[date] ?: 0
                            val colour = when {
                                date.isAfter(today) -> Color.Transparent
                                count == 0 -> empty
                                else -> primary.copy(alpha = 0.25f + 0.75f * count / max)
                            }
                            val future = date.isAfter(today)
                            Box(
                                Modifier.size(11.dp).clip(RoundedCornerShape(2.dp)).background(colour)
                                    .then(if (date == picked) Modifier.border(1.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(2.dp)) else Modifier)
                                    .then(if (future) Modifier else Modifier.clickable { picked = date.takeUnless { it == picked } }),
                            )
                        }
                    }
                }
            }
            // The count the API gives for the tapped day.
            picked?.let { date ->
                val count = days[date] ?: 0
                Text(
                    resources.getQuantityString(R.plurals.updates_on_day, count, count) + " · " +
                        date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                )
            }
        }
    }

    private fun serviceName(service: MediaServiceType) = when (service) {
        MediaServiceType.MAL -> "MyAnimeList"
        MediaServiceType.MANGABAKA -> "MangaBaka"
        MediaServiceType.COMICK -> "Comick"
        MediaServiceType.ANILIST -> "AniList"
    }

    companion object {
        const val EXTRA_SERVICE = "service"
        const val EXTRA_USERNAME = "username"

        /** Opens [username]'s profile on [service], or the signed-in user's when it is null. */
        fun open(context: android.content.Context, service: MediaServiceType, username: String? = null) {
            context.startActivity(
                Intent(context, ServiceProfileActivity::class.java)
                    .putExtra(EXTRA_SERVICE, service.id).putExtra(EXTRA_USERNAME, username)
            )
        }
    }
}
