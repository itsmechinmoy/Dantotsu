package ani.dantotsu.settings

import androidx.compose.foundation.layout.Spacer
import ani.dantotsu.ui.components.switchColors
import ani.dantotsu.ui.components.SwitchLine
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.initActivity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import ani.dantotsu.ui.components.ListDivider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.activity.compose.setContent
import android.os.Bundle
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.ui.components.ComposeItemHolder
import ani.dantotsu.ui.theme.PoppinsFamily
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.restartApp
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.segmentedRow
import ani.dantotsu.settings.rows.sliderRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.materialswitch.MaterialSwitch

class UserInterfaceSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent { DantotsuTheme { InterfaceSettingsPage(this) } }
    }
}

/** activity_user_interface_settings. */
@Composable
private fun InterfaceSettingsPage(activity: AppCompatActivity) {
    BespokeSettingsPage(
        R.string.ui_settings, R.string.immersive_mode_info, R.drawable.ic_round_auto_awesome_24,
        { activity.onBackPressedDispatcher.onBackPressed() },
    ) {
        val restart = { _: Boolean -> activity.restartApp() }
        SectionTitle(stringResource(R.string.app))
        LayoutModeChoice(activity)
        Spacer(Modifier.height(8.dp))
        Toggle(PrefName.ImmersiveMode, R.string.immersive_mode, R.drawable.ic_round_fullscreen_24, restart)
        Spacer(Modifier.height(8.dp))
        var hideDot by remember { mutableStateOf(!PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot)) }
        SwitchLine(stringResource(R.string.hide_notification_dot), R.drawable.ic_round_notifications_active_24, hideDot, height = 64) {
            hideDot = it
            PrefManager.setVal(PrefName.ShowNotificationRedDot, !it)
        }
        Spacer(Modifier.height(8.dp))
        ListDivider(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp))
        Row(
            Modifier.fillMaxWidth().height(64.dp).clickable { UserInterfaceScreen.showHomeLayoutDialog(activity) }.padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_round_playlist_add_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Text(
                stringResource(R.string.home_layout_show), color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.weight(1f).padding(start = 16.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().height(64.dp).clickable { UserInterfaceScreen.showInfoSectionsDialog(activity) }.padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_round_sort_24), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Text(
                stringResource(R.string.info_sections), color = MaterialTheme.colorScheme.onBackground,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp),
                modifier = Modifier.weight(1f).padding(start = 16.dp),
            )
        }
        ListDivider(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        Toggle(PrefName.SmallView, R.string.small_view, R.drawable.ic_round_art_track_24, restart)
        Toggle(PrefName.CarouselClearLogo, R.string.carousel_clearlogo, R.drawable.ic_round_auto_awesome_24, restart)
        Toggle(PrefName.HideSpoilerTags, R.string.hide_spoiler_tags, R.drawable.format_spoiler_24)
        Toggle(PrefName.ShowUnreadCount, R.string.show_unread_count, R.drawable.format_list_numbered_24)
        Toggle(PrefName.ClassicLayout, R.string.classic_layout, R.drawable.ic_round_view_list_24)
        Toggle(PrefName.LayoutContainers, R.string.layout_containers, R.drawable.ic_round_art_track_24)

        SectionTitle(stringResource(R.string.animations))
        Toggle(PrefName.BannerAnimations, R.string.banner_animations, R.drawable.ic_round_photo_size_select_actual_24, restart)
        Toggle(PrefName.TrailerBanner, R.string.trailer_banner, R.drawable.ic_round_play_circle_24)
        Toggle(PrefName.LayoutAnimations, R.string.layout_animations, R.drawable.ic_round_animation_24, restart)
        Toggle(PrefName.TrendingScroller, R.string.trending_scroller, R.drawable.trail_length_short)
        Spacer(Modifier.height(8.dp))
        IconLabel(stringResource(R.string.animation_speed), R.drawable.ic_round_slow_motion_video_24)
        SettingsSlider(UserInterfaceScreen.speedPosition(), 0f, 2f, 0.25f) {
            UserInterfaceScreen.setSpeed(it)
        }

        SectionTitle(stringResource(R.string.blur))
        Toggle(PrefName.BlurBanners, R.string.blur_banners, R.drawable.blur_on, restart)
        IconLabel(stringResource(R.string.radius), R.drawable.adjust)
        SettingsSlider(PrefManager.getVal(PrefName.BlurRadius), 1f, 10f, 1f) {
            PrefManager.setVal(PrefName.BlurRadius, it)
            UserInterfaceScreen.applyOnLeave()
        }
        IconLabel(stringResource(R.string.sampling), R.drawable.stacks)
        SettingsSlider(PrefManager.getVal(PrefName.BlurSampling), 1f, 10f, 1f) {
            PrefManager.setVal(PrefName.BlurSampling, it)
            UserInterfaceScreen.applyOnLeave()
        }
    }
}

/**
 * The layout is read once when a screen opens, so the home screen under Settings would keep the old one.
 * Start the app again from its home screen instead of reopening only this page.
 */
private fun relaunchForLayout(activity: AppCompatActivity) {
    val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return activity.restartApp()
    activity.startActivity(android.content.Intent.makeRestartActivityTask(launch.component))
    activity.finishAffinity()
}

/** Auto / Phone / Tablet / TV: a tablet can go back to the phone layouts. The app restarts to apply it. */
@Composable
private fun LayoutModeChoice(activity: AppCompatActivity) {
    val options = listOf(R.string.layout_mode_auto, R.string.layout_mode_phone, R.string.layout_mode_tablet, R.string.layout_mode_tv)
    var selected by remember { mutableStateOf(PrefManager.getVal<Int>(PrefName.LayoutMode)) }
    IconLabel(stringResource(R.string.layout_mode), R.drawable.ic_round_view_list_24)
    SingleChoiceSegmentedButtonRow(
        Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 8.dp),
    ) {
        options.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected,
                onClick = {
                    if (i != selected) {
                        selected = i
                        PrefManager.setVal(PrefName.LayoutMode, i)
                        relaunchForLayout(activity)
                    }
                },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                icon = { SegmentedButtonDefaults.Icon(i == selected) },
                label = { Text(stringResource(label), maxLines = 1) },
            )
        }
    }
}

@Composable
private fun Toggle(key: PrefName, title: Int, icon: Int, onChange: (Boolean) -> Unit = {}) {
    var checked by remember { mutableStateOf(PrefManager.getVal<Boolean>(key)) }
    SwitchLine(stringResource(title), icon, checked, height = 64) {
        checked = it
        PrefManager.setVal(key, it)
        onChange(it)
    }
}

/** Layout, animation and blur options of the app's own screens. */
object UserInterfaceScreen : SettingsScreen("interface", R.string.ui_settings, R.drawable.ic_round_auto_awesome_24, R.string.ui_settings_desc) {

    override val activity get() = UserInterfaceSettingsActivity::class.java

    /** Slider position (0 slowest .. 2 fastest) to the stored animation multiplier. */
    private val speeds = mapOf(
        2f to 0.5f, 1.75f to 0.625f, 1.5f to 0.75f, 1.25f to 0.875f, 1f to 1f,
        0.75f to 1.25f, 0.5f to 1.5f, 0.25f to 1.75f, 0f to 0f,
    )
    private val speedPositions = speeds.map { it.value to it.key }.toMap()

    fun speedPosition(): Float = speedPositions[PrefManager.getVal<Float>(PrefName.AnimationSpeed)] ?: 1f

    fun setSpeed(position: Float) {
        // nearest stop: a snapped slider value can be off by a rounding error
        val stop = speeds.keys.minBy { kotlin.math.abs(it - position) }
        PrefManager.setVal(PrefName.AnimationSpeed, speeds.getValue(stop))
        applyOnLeave()
    }

    /**
     * Sliders used to restart the screen on every change, which dropped the drag. The value is read
     * when a screen is built, so the app only needs rebuilding once the user leaves the settings.
     */
    fun applyOnLeave() = PrefManager.setCustomVal("reload", true)

    override fun sections() = listOf(
        Section(R.string.app, listOf(
            segmentedRow(PrefName.LayoutMode, R.string.layout_mode, R.drawable.ic_round_view_list_24,
                options = listOf(
                    Segment(null, R.string.layout_mode_auto),
                    Segment(null, R.string.layout_mode_phone),
                    Segment(null, R.string.layout_mode_tablet),
                    Segment(null, R.string.layout_mode_tv),
                ),
                onChange = { host, _ -> relaunchForLayout(host.activity) }),
            switchRow(PrefName.ImmersiveMode, R.string.immersive_mode, R.string.immersive_mode_info,
                R.drawable.ic_round_fullscreen_24, onChange = { host, _ -> host.activity.restartApp() }),
            Row(
                id = PrefName.ShowNotificationRedDot.name, title = R.string.hide_notification_dot,
                icon = R.drawable.ic_round_notifications_active_24,
                keys = listOf(PrefName.ShowNotificationRedDot),
                kind = Kind.Switch(
                    get = { !PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) },
                    set = { _, hide -> PrefManager.setVal(PrefName.ShowNotificationRedDot, !hide) },
                ),
            ),
            actionRow("ui_home_layout", R.string.home_layout_show, null, R.drawable.ic_round_playlist_add_24,
                onClick = { host, _ -> showHomeLayoutDialog(host.activity) }),
            switchRow(PrefName.SmallView, R.string.small_view, null, R.drawable.ic_round_art_track_24,
                onChange = { host, _ -> host.activity.restartApp() }),
            switchRow(PrefName.CarouselClearLogo, R.string.carousel_clearlogo, null, R.drawable.ic_round_auto_awesome_24,
                onChange = { host, _ -> host.activity.restartApp() }),
            switchRow(PrefName.HideSpoilerTags, R.string.hide_spoiler_tags, null, R.drawable.format_spoiler_24),
            switchRow(PrefName.ShowUnreadCount, R.string.show_unread_count, null, R.drawable.format_list_numbered_24),
            switchRow(PrefName.ClassicLayout, R.string.classic_layout, R.string.classic_layout_desc, R.drawable.ic_round_view_list_24),
            switchRow(PrefName.LayoutContainers, R.string.layout_containers, R.string.layout_containers_desc, R.drawable.ic_round_art_track_24),
            actionRow("ui_info_sections", R.string.info_sections, R.string.info_sections_desc, R.drawable.ic_round_sort_24,
                onClick = { host, _ -> showInfoSectionsDialog(host.activity) }),
        )),
        Section(R.string.animations, listOf(
            switchRow(PrefName.BannerAnimations, R.string.banner_animations, null,
                R.drawable.ic_round_photo_size_select_actual_24, onChange = { host, _ -> host.activity.restartApp() }),
            switchRow(PrefName.TrailerBanner, R.string.trailer_banner, null, R.drawable.ic_round_play_circle_24),
            switchRow(PrefName.LayoutAnimations, R.string.layout_animations, null, R.drawable.ic_round_animation_24,
                onChange = { host, _ -> host.activity.restartApp() }),
            switchRow(PrefName.TrendingScroller, R.string.trending_scroller, null, R.drawable.trail_length_short),
            Row(
                id = PrefName.AnimationSpeed.name, title = R.string.animation_speed,
                icon = R.drawable.ic_round_slow_motion_video_24,
                keys = listOf(PrefName.AnimationSpeed),
                kind = Kind.Slider(
                    from = 0f, to = 2f, step = 0.25f,
                    get = { speedPositions[PrefManager.getVal<Float>(PrefName.AnimationSpeed)] ?: 1f },
                    set = { host, value ->
                        setSpeed(value)
                    },
                    format = { _, value -> "%.2f".format(value) },
                ),
            ),
        )),
        Section(R.string.blur, listOf(
            switchRow(PrefName.BlurBanners, R.string.blur_banners, null, R.drawable.blur_on,
                onChange = { host, _ -> host.activity.restartApp() }),
            sliderRow(PrefName.BlurRadius, R.string.radius, null, R.drawable.adjust, from = 1f, to = 10f, step = 1f,
                format = { _, v -> v.toInt().toString() }, onChange = { _, _ -> applyOnLeave() }),
            sliderRow(PrefName.BlurSampling, R.string.sampling, null, R.drawable.adjust, from = 1f, to = 10f, step = 1f,
                format = { _, v -> v.toInt().toString() }, onChange = { _, _ -> applyOnLeave() }),
        )),
    )

    /** The show/hide and order sheet for [service]'s home sections, only those it can fill. */
    fun showHomeLayoutDialog(
        activity: AppCompatActivity,
        service: ani.dantotsu.connections.MediaServiceType = ani.dantotsu.connections.MediaServiceType.current(),
    ) {
        val hasFixed = HomeLayoutPrefs.hasFixedFirst(service)
        val views = activity.resources.getStringArray(R.array.home_layouts)
        val currentVisibility = homeVisibility(service, views.size)
        val displayList = homeDisplayOrder(service, views.size, hasFixed)

        val recyclerView = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            setPadding(0, 32, 0, 0)
            clipToPadding = false
        }
        val adapter = HomeLayoutAdapter(displayList, views, currentVisibility, hasFixed)
        recyclerView.adapter = adapter
        ItemTouchHelper(HomeLayoutDragCallback(displayList, adapter, hasFixed)).attachToRecyclerView(recyclerView)

        activity.customAlertDialog().apply {
            setTitle(activity.getString(R.string.home_layout_show) + " (" + service.name + ")")
            setCustomView(recyclerView)
            setPosButton(R.string.ok) {
                HomeLayoutPrefs.save(service, currentVisibility, displayList.drop(if (hasFixed) 1 else 0))
                // Another service's layout applies when it is next switched to.
                if (service == ani.dantotsu.connections.MediaServiceType.current()) activity.restartApp()
            }
            setNegButton(R.string.cancel, null)
            show()
        }
    }

    /** Order and show/hide of the new Info tab's sections, with the same drag list as the home layout. */
    fun showInfoSectionsDialog(activity: AppCompatActivity, onSaved: () -> Unit = {}) {
        val saved = ani.dantotsu.media.InfoSectionPrefs.load()
        val all = ani.dantotsu.media.InfoSection.entries
        val titles = all.map { activity.getString(it.title) }.toTypedArray()
        val order = saved.map { it.first.ordinal }.toMutableList()
        val shown = all.map { s -> saved.first { it.first == s }.second }.toMutableList()
        val recyclerView = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            setPadding(0, 32, 0, 0)
            clipToPadding = false
        }
        val adapter = HomeLayoutAdapter(order, titles, shown, false)
        recyclerView.adapter = adapter
        ItemTouchHelper(HomeLayoutDragCallback(order, adapter, false)).attachToRecyclerView(recyclerView)
        activity.customAlertDialog().apply {
            setTitle(R.string.info_sections)
            setCustomView(recyclerView)
            setPosButton(R.string.ok) {
                ani.dantotsu.media.InfoSectionPrefs.save(order.map { all[it] }) { shown[it.ordinal] }
                onSaved()
            }
            setNeutralButton(R.string.reset) {
                ani.dantotsu.media.InfoSectionPrefs.reset()
                onSaved()
            }
            setNegButton(R.string.cancel, null)
            show()
        }
    }

    /** The saved show/hide flags, one per section: new sections show, flags for removed ones go. */
    private fun homeVisibility(service: ani.dantotsu.connections.MediaServiceType, count: Int): MutableList<Boolean> {
        val visibility = HomeLayoutPrefs.show(service).toMutableList()
        if (visibility.size < count) {
            repeat(count - visibility.size) { visibility.add(true) }
        } else if (visibility.size > count) {
            visibility.subList(count, visibility.size).clear()
        }
        return visibility
    }

    /**
     * The sections in their saved order, only those [service] can fill, with any new ones at the
     * end. A fixed first section leads the list and is never moved.
     */
    private fun homeDisplayOrder(
        service: ani.dantotsu.connections.MediaServiceType,
        count: Int,
        hasFixed: Boolean,
    ): MutableList<Int> {
        val fixedIndex = HomeLayoutPrefs.SOCIAL
        val supportedSections = HomeLayoutPrefs.supported(service)
        val reorderable = (0 until count).filter { it in supportedSections && !(hasFixed && it == fixedIndex) }
        val saved = HomeLayoutPrefs.order(service)
        val order = if (saved.isEmpty()) {
            reorderable
        } else {
            val sanitized = saved.filter { it in reorderable }.distinct()
            sanitized + reorderable.filterNot { it in sanitized }
        }
        val displayList = if (hasFixed) mutableListOf(fixedIndex) else mutableListOf()
        displayList.addAll(order.filter { it != fixedIndex || !hasFixed })
        return displayList
    }

    /** Drags the home sections up and down; a fixed first section stays put. */
    private class HomeLayoutDragCallback(
        private val displayList: MutableList<Int>,
        private val adapter: RecyclerView.Adapter<*>,
        private val hasFixed: Boolean,
    ) : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
        override fun onMove(
            recyclerView: RecyclerView,
            viewHolder: RecyclerView.ViewHolder,
            target: RecyclerView.ViewHolder
        ): Boolean {
            val fromPos = viewHolder.bindingAdapterPosition
            val toPos = target.bindingAdapterPosition

            if (hasFixed && (fromPos == 0 || toPos == 0)) return false

            val item = displayList.removeAt(fromPos)
            displayList.add(toPos, item)
            adapter.notifyItemMoved(fromPos, toPos)
            return true
        }

        override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

        override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
            super.clearView(recyclerView, viewHolder)
            viewHolder.itemView.elevation = 0f
        }

        override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
            super.onSelectedChanged(viewHolder, actionState)
            if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) {
                viewHolder?.itemView?.elevation = 8f
            }
        }
    }

    private class HomeLayoutAdapter(
        private val displayList: MutableList<Int>,
        private val views: Array<String>,
        private val currentVisibility: MutableList<Boolean>,
        private val hasFixedFirst: Boolean
    ) : RecyclerView.Adapter<ComposeItemHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComposeItemHolder =
            ComposeItemHolder.create(parent)

        override fun onBindViewHolder(holder: ComposeItemHolder, position: Int) {
            val originalIndex = displayList[position]
            val showHandle = !(position == 0 && hasFixedFirst)
            holder.show {
                var checked by remember(originalIndex) { mutableStateOf(currentVisibility[originalIndex]) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_round_sort_24), null,
                        tint = if (showHandle) MaterialTheme.colorScheme.onSurfaceVariant else Color.Transparent,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        views[originalIndex], color = MaterialTheme.colorScheme.onBackground,
                        style = TextStyle(fontFamily = PoppinsFamily, fontSize = 16.sp),
                        modifier = Modifier.weight(1f).padding(start = 16.dp),
                    )
                    Switch(checked, { checked = it; currentVisibility[originalIndex] = it }, colors = switchColors())
                }
            }
        }

        override fun getItemCount(): Int = displayList.size
    }
}
