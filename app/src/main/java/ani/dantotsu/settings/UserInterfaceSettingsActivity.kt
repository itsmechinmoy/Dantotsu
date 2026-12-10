package ani.dantotsu.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.sliderRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.materialswitch.MaterialSwitch

class UserInterfaceSettingsActivity : SettingsScreenActivity() {
    override val screen get() = UserInterfaceScreen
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

    override fun sections() = listOf(
        Section(R.string.app, listOf(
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
                        PrefManager.setVal(PrefName.AnimationSpeed, speeds[value] ?: 1f)
                        host.activity.restartApp()
                    },
                    format = { _, value -> "%.2f".format(value) },
                ),
            ),
        )),
        Section(R.string.blur, listOf(
            switchRow(PrefName.BlurBanners, R.string.blur_banners, null, R.drawable.blur_on,
                onChange = { host, _ -> host.activity.restartApp() }),
            sliderRow(PrefName.BlurRadius, R.string.radius, null, R.drawable.adjust, from = 1f, to = 10f, step = 1f,
                format = { _, v -> v.toInt().toString() }, onChange = { host, _ -> host.activity.restartApp() }),
            sliderRow(PrefName.BlurSampling, R.string.sampling, null, R.drawable.adjust, from = 1f, to = 10f, step = 1f,
                format = { _, v -> v.toInt().toString() }, onChange = { host, _ -> host.activity.restartApp() }),
        )),
    )

    /** Pick which home sections show, and drag them into order. */
    private fun showHomeLayoutDialog(activity: AppCompatActivity) {
        val service = ani.dantotsu.connections.MediaServiceType.current()
        val hasFixed = HomeLayoutPrefs.hasFixedFirst(service)
        val currentVisibility = HomeLayoutPrefs.show(service).toMutableList()
        var currentOrder = HomeLayoutPrefs.order(service).toMutableList()
        val views = activity.resources.getStringArray(R.array.home_layouts)
        val fixedIndex = HomeLayoutPrefs.SOCIAL

        if (currentVisibility.size < views.size) {
            repeat(views.size - currentVisibility.size) { currentVisibility.add(true) }
        } else if (currentVisibility.size > views.size) {
            currentVisibility.subList(views.size, currentVisibility.size).clear()
        }

        val supportedSections = HomeLayoutPrefs.supported(service)
        val reorderable = views.indices.filter { it in supportedSections && !(hasFixed && it == fixedIndex) }
        if (currentOrder.isEmpty()) {
            currentOrder = reorderable.toMutableList()
        } else {
            val sanitizedOrder = currentOrder.filter { it in reorderable }.distinct().toMutableList()
            val missing = reorderable.filterNot { it in sanitizedOrder }
            sanitizedOrder.addAll(missing)
            currentOrder = sanitizedOrder
        }

        val displayList = if (hasFixed) mutableListOf(fixedIndex) else mutableListOf()
        displayList.addAll(currentOrder.filter { it != fixedIndex || !hasFixed })

        val recyclerView = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            setPadding(0, 32, 0, 0)
            clipToPadding = false
        }
        val adapter = HomeLayoutAdapter(displayList, views, currentVisibility, hasFixed)
        recyclerView.adapter = adapter

        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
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
        })
        itemTouchHelper.attachToRecyclerView(recyclerView)

        activity.customAlertDialog().apply {
            setTitle(activity.getString(R.string.home_layout_show) + " (" + service.name + ")")
            setCustomView(recyclerView)
            setPosButton(R.string.ok) {
                HomeLayoutPrefs.save(service, currentVisibility, displayList.drop(if (hasFixed) 1 else 0))
                activity.restartApp()
            }
            setNegButton(R.string.cancel, null)
            show()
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
                    Switch(checked, { checked = it; currentVisibility[originalIndex] = it })
                }
            }
        }

        override fun getItemCount(): Int = displayList.size
    }
}
