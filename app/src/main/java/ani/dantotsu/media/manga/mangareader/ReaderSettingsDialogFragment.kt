package ani.dantotsu.media.manga.mangareader

import android.os.Bundle
import ani.dantotsu.ui.components.sheetScroller
import ani.dantotsu.ui.components.sheetCompose
import android.widget.LinearLayout
import android.view.ViewGroup
import android.view.LayoutInflater
import ani.dantotsu.ui.theme.PoppinsFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.key
import ani.dantotsu.ui.components.SheetHandle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.view.View
import com.google.android.material.bottomsheet.BottomSheetBehavior
import ani.dantotsu.R
import ani.dantotsu.media.manga.MangaCache
import ani.dantotsu.media.manga.mangareader.webgpu.WebGpuManager
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.components.ChipChoiceLine
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.IconChoiceLine
import ani.dantotsu.ui.components.InfoText
import ani.dantotsu.ui.components.SectionLabel
import ani.dantotsu.ui.components.SheetTabs
import ani.dantotsu.ui.components.SheetTitleBar
import ani.dantotsu.ui.components.SliderLine
import ani.dantotsu.ui.components.SwitchLine
import ani.dantotsu.util.orDefault
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Live manga reader settings: every change is applied to the open reader straight away. */
class ReaderSettingsDialogFragment : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    override fun onStart() {
        super.onStart()
        // Lock the bottom sheet to expanded so tab switches don't change its height/position
        val bottomSheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        if (bottomSheet != null) {
            val behavior = BottomSheetBehavior.from(bottomSheet)
            behavior.isFitToContents = true
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private fun clearBitmaps() {
        try { Injekt.get<MangaCache>().clearBitmaps() } catch (_: Exception) {}
    }

    private var tab by mutableIntStateOf(0)
    private var layout by mutableIntStateOf(0)

    // A fixed header above a NestedScrollView, as the XML sheet was, so scrolling and swiping hand over.
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val activity = requireActivity() as MangaReaderActivity
        val settings = activity.defaultSettings
        // Defensive null safety for settings deserialized from older versions
        settings.imageQuality = settings.imageQuality.orDefault(CurrentReaderSettings.ImageQuality.FAST)
        settings.layout = settings.layout.orDefault(CurrentReaderSettings.Layouts.CONTINUOUS)
        settings.direction = settings.direction.orDefault(Directions.TOP_TO_BOTTOM)
        settings.dualPageMode = settings.dualPageMode.orDefault(CurrentReaderSettings.DualPageModes.Automatic)
        layout = settings.layout.ordinal
        tab = savedInstanceState?.getInt(KEY_TAB) ?: 0

        // A fixed 340dp, so switching tabs does not move the sheet.
        val body = context.sheetScroller {
            val layouts = stringArrayResource(R.array.manga_layouts)
            val directions = stringArrayResource(R.array.manga_directions)
            key(tab) {
                Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                    when (tab) {
                        0 -> LayoutTab(activity, settings, layouts, directions, layout) { layout = it }
                        1 -> NavigationTab(activity, settings)
                        2 -> DisplayTab(activity, settings)
                        else -> DataTab(activity, settings)
                    }
                }
            }
        }
        val header = context.sheetCompose {
            val layouts = stringArrayResource(R.array.manga_layouts)
            Column(Modifier.fillMaxWidth()) {
                SheetHandle()
                SheetTitleBar(stringResource(R.string.reader_settings), layouts[layout]) { dismiss() }
                SheetTabs(
                    listOf(
                        stringResource(R.string.tab_layout), stringResource(R.string.tab_navigation),
                        stringResource(R.string.tab_display), stringResource(R.string.tab_data_preload),
                    ),
                    tab,
                ) {
                    tab = it
                    body.scrollTo(0, 0)
                }
            }
        }
        val density = resources.displayMetrics.density
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bottom_sheet_background)
            setPadding(0, 0, 0, (16 * density).toInt())
            addView(header, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            addView(body, LinearLayout.LayoutParams.MATCH_PARENT, (340 * density).toInt())
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, tab)
    }

    @Composable
    private fun LayoutTab(
        activity: MangaReaderActivity,
        settings: CurrentReaderSettings,
        layouts: Array<String>,
        directions: Array<String>,
        layout: Int,
        onLayout: (Int) -> Unit,
    ) {
        var direction by remember { mutableIntStateOf(settings.direction.ordinal) }
        var dual by remember { mutableIntStateOf(settings.dualPageMode.ordinal) }
        var sidePadding by remember { mutableFloatStateOf(settings.continuousSidePadding.toFloat()) }
        var padding by remember { mutableStateOf(settings.padding) }
        var crop by remember { mutableStateOf(settings.cropBorders) }
        var wrap by remember { mutableStateOf(settings.wrapImages) }

        IconChoiceLine(
            stringResource(R.string.layout), layouts[layout],
            listOf(R.drawable.ic_round_amp_stories_24, R.drawable.ic_round_view_array_24, R.drawable.ic_round_view_column_24),
            layout,
            { index ->
                settings.layout = CurrentReaderSettings.Layouts[index] ?: CurrentReaderSettings.Layouts.CONTINUOUS
                onLayout(settings.layout.ordinal)
                activity.applySettings()
            },
            descriptions = layouts.toList(),
        )
        // The direction button cycles through the four directions, as before.
        IconChoiceLine(
            stringResource(R.string.direction), directions[direction],
            listOf(R.drawable.ic_round_swipe_up_alt_24), 0,
            {
                settings.direction = Directions[settings.direction.ordinal + 1] ?: Directions.TOP_TO_BOTTOM
                direction = settings.direction.ordinal
                activity.applySettings()
            },
            iconRotation = 90f * direction,
        )
        IconChoiceLine(
            stringResource(R.string.dual_page), CurrentReaderSettings.DualPageModes[dual].toString(),
            listOf(R.drawable.ic_round_close_24, R.drawable.ic_round_screen_rotation_24, R.drawable.ic_round_menu_book_24),
            dual,
            { index ->
                settings.dualPageMode = CurrentReaderSettings.DualPageModes[index] ?: CurrentReaderSettings.DualPageModes.Automatic
                dual = settings.dualPageMode.ordinal
                activity.applySettings()
            },
            bottom = 4,
        )
        InfoText(stringResource(R.string.dual_page_info))
        SliderLine(
            stringResource(R.string.continuous_side_padding), "${sidePadding.toInt()}%", sidePadding, 0f, 25f, 1f,
            onChange = {
                sidePadding = it
                val value = it.toInt()
                settings.continuousSidePadding = value
                PrefManager.setVal(PrefName.ContinuousSidePadding, value)
                activity.applySidePadding(value)
            },
        )
        SwitchLine(stringResource(R.string.spaced_pages), R.drawable.ic_round_space_bar_24, padding, enabled = layout != 0) {
            padding = it; settings.padding = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.crop_borders), R.drawable.ic_round_auto_awesome_24, crop) {
            crop = it; settings.cropBorders = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.wrap_images), R.drawable.ic_round_fullscreen_24, wrap) {
            wrap = it; settings.wrapImages = it; activity.applySettings()
        }
        InfoText(stringResource(R.string.wrap_images_info), pull = 4)
    }

    @Composable
    private fun NavigationTab(activity: MangaReaderActivity, settings: CurrentReaderSettings) {
        var oneHand by remember { mutableStateOf(settings.oneHandZoom) }
        var autoScroll by remember { mutableStateOf(settings.autoScroll) }
        var speed by remember { mutableFloatStateOf(settings.autoScrollSpeed.toFloat()) }
        var overscroll by remember { mutableStateOf(settings.overScrollMode) }
        var volume by remember { mutableStateOf(settings.volumeButtons) }
        var longClick by remember { mutableStateOf(settings.longClickImage) }

        SwitchLine(stringResource(R.string.one_hand_zoom), R.drawable.ic_round_touch_app_24, oneHand) {
            oneHand = it
            settings.oneHandZoom = it
            PrefManager.setVal(PrefName.OneHandZoom, it)
            activity.applyOneHandZoom(it)
        }
        InfoText(stringResource(R.string.one_hand_zoom_info), pull = 4)
        SwitchLine(stringResource(R.string.auto_scroll), R.drawable.ic_round_swipe_vertical_24, autoScroll) {
            autoScroll = it
            settings.autoScroll = it
            activity.updateAutoScrollState(it)
        }
        SliderLine(
            stringResource(R.string.auto_scroll_speed), "${speed.toInt()}x", speed, 1f, 10f, 1f,
            top = 4,
            onChange = {
                speed = it
                settings.autoScrollSpeed = it
                PrefManager.setVal(PrefName.AutoScrollSpeed, it)
                activity.updateAutoScrollSpeed(it)
            },
        )
        SwitchLine(stringResource(R.string.over_scroll), R.drawable.ic_round_swipe_vertical_24, overscroll) {
            overscroll = it; settings.overScrollMode = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.volume_buttons), R.drawable.ic_round_touch_app_24, volume) {
            volume = it; settings.volumeButtons = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.image_long_clicking), R.drawable.ic_round_touch_app_24, longClick) {
            longClick = it; settings.longClickImage = it; activity.applySettings()
        }
    }

    @Composable
    private fun DisplayTab(activity: MangaReaderActivity, settings: CurrentReaderSettings) {
        val context = LocalContext.current
        var quality by remember { mutableIntStateOf(settings.imageQuality.ordinal) }
        var background by remember { mutableIntStateOf(settings.backgroundColor.coerceIn(0, 3)) }
        var filterMode by remember { mutableIntStateOf(settings.colorFilterMode) }
        var brightness by remember { mutableFloatStateOf((settings.filterBrightness * 100f).coerceIn(-100f, 100f)) }
        var contrast by remember { mutableFloatStateOf((settings.filterContrast * 100f).coerceIn(-100f, 100f)) }
        var saturation by remember { mutableFloatStateOf((settings.filterSaturation * 100f).coerceIn(0f, 200f)) }
        var temperature by remember { mutableFloatStateOf((settings.filterTemperature * 100f).coerceIn(-100f, 100f)) }
        var rotationLock by remember { mutableIntStateOf(settings.defaultRotation.coerceIn(0, 2)) }
        var eInk by remember { mutableStateOf(settings.eInkFlash) }
        var trueColors by remember { mutableStateOf(settings.trueColors) }
        val webGpuSupported = remember { WebGpuManager.isSupported(context) }
        var webGpu by remember { mutableStateOf(webGpuSupported && settings.webGpuRenderer) }
        var imageRotation by remember { mutableStateOf(settings.rotation) }
        var keepOn by remember { mutableStateOf(settings.keepScreenOn) }
        var hideScroll by remember { mutableStateOf(settings.hideScrollBar) }
        var hideNumbers by remember { mutableStateOf(settings.hidePageNumbers) }
        var horizontalBar by remember { mutableStateOf(settings.horizontalScrollBar) }

        SectionLabel(stringResource(R.string.image_quality), R.drawable.ic_round_high_quality_24)
        InfoText(stringResource(R.string.image_quality_info), pull = 4)
        ChipChoiceLine(
            "",
            listOf(
                stringResource(R.string.image_quality_fast), stringResource(R.string.image_quality_balanced),
                stringResource(R.string.image_quality_lanczos),
            ),
            quality,
            bottom = 16,
            // these chips kept the chip style's 14sp label
            labelStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp),
        ) { index ->
            quality = index
            val value = CurrentReaderSettings.ImageQuality.entries[index]
            settings.imageQuality = value
            PrefManager.setVal(PrefName.ImageQuality, value.ordinal)
            activity.applySettings()
        }
        ChipChoiceLine(
            stringResource(R.string.reader_bg_color),
            listOf(
                stringResource(R.string.reader_bg_auto), stringResource(R.string.reader_bg_black),
                stringResource(R.string.reader_bg_gray), stringResource(R.string.reader_bg_white),
            ),
            background,
        ) {
            background = it
            settings.backgroundColor = it
            PrefManager.setVal(PrefName.ReaderBackgroundColor, it)
            activity.applyBackgroundColor(it)
        }
        val modes = listOf(
            MangaColorFilterManager.MODE_DEFAULT, MangaColorFilterManager.MODE_GRAYSCALE,
            MangaColorFilterManager.MODE_INVERTED, MangaColorFilterManager.MODE_SEPIA,
            MangaColorFilterManager.MODE_CUSTOM,
        )
        ChipChoiceLine(
            stringResource(R.string.color_filter),
            listOf(
                stringResource(R.string.filter_default), stringResource(R.string.filter_grayscale),
                stringResource(R.string.filter_inverted), stringResource(R.string.filter_sepia),
                stringResource(R.string.filter_custom),
            ),
            modes.indexOf(filterMode).coerceAtLeast(0),
            bottom = 8,
        ) { index ->
            filterMode = modes[index]
            settings.colorFilterMode = filterMode
            PrefManager.setVal(PrefName.ReaderColorFilterMode, filterMode)
            activity.applyColorFilter()
        }
        if (filterMode == MangaColorFilterManager.MODE_CUSTOM) {
            val filterStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            SliderLine(stringResource(R.string.filter_brightness), "", brightness, -100f, 100f, 5f, labelStyle = filterStyle, top = 0, onChange = {
                brightness = it
                settings.filterBrightness = it / 100f
                PrefManager.setVal(PrefName.ReaderFilterBrightness, settings.filterBrightness)
                activity.applyColorFilter()
            })
            SliderLine(stringResource(R.string.filter_contrast), "", contrast, -100f, 100f, 5f, labelStyle = filterStyle, top = 0, onChange = {
                contrast = it
                settings.filterContrast = it / 100f
                PrefManager.setVal(PrefName.ReaderFilterContrast, settings.filterContrast)
                activity.applyColorFilter()
            })
            SliderLine(stringResource(R.string.filter_saturation), "", saturation, 0f, 200f, 5f, labelStyle = filterStyle, top = 0, onChange = {
                saturation = it
                settings.filterSaturation = it / 100f
                PrefManager.setVal(PrefName.ReaderFilterSaturation, settings.filterSaturation)
                activity.applyColorFilter()
            })
            SliderLine(stringResource(R.string.filter_temperature), "", temperature, -100f, 100f, 5f, labelStyle = filterStyle, top = 0, onChange = {
                temperature = it
                settings.filterTemperature = it / 100f
                PrefManager.setVal(PrefName.ReaderFilterTemperature, settings.filterTemperature)
                activity.applyColorFilter()
            })
        }
        ChipChoiceLine(
            stringResource(R.string.screen_rotation),
            listOf(
                stringResource(R.string.rotation_free), stringResource(R.string.rotation_portrait),
                stringResource(R.string.rotation_landscape),
            ),
            rotationLock,
        ) {
            rotationLock = it
            settings.defaultRotation = it
            PrefManager.setVal(PrefName.DefaultRotation, it)
            activity.applyOrientationLock(it)
        }
        SwitchLine(stringResource(R.string.e_ink_flash), R.drawable.ic_round_refresh_24, eInk) {
            eInk = it
            settings.eInkFlash = it
            PrefManager.setVal(PrefName.EInkFlashPageChange, it)
            activity.saveCurrentSettings()
        }
        InfoText(stringResource(R.string.e_ink_flash_info), pull = 4)
        SwitchLine(stringResource(R.string.true_colors), R.drawable.ic_round_high_quality_24, trueColors) {
            trueColors = it; settings.trueColors = it; activity.applySettings()
        }
        InfoText(stringResource(R.string.true_colors_info), pull = 4)
        SwitchLine(stringResource(R.string.use_webgpu_renderer), R.drawable.ic_round_high_quality_24, webGpu, enabled = webGpuSupported) {
            webGpu = it
            settings.webGpuRenderer = it
            PrefManager.setVal(PrefName.WebGpuRenderer, it)
            activity.saveCurrentSettings()
            activity.applySettings()
        }
        InfoText(
            stringResource(R.string.use_webgpu_renderer_info) +
                if (webGpuSupported) "" else " (Unsupported on this device/OS)",
            pull = 4,
        )
        SwitchLine(stringResource(R.string.image_rotation), R.drawable.ic_round_screen_rotation_alt_24, imageRotation) {
            imageRotation = it; settings.rotation = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.keep_screen_on), R.drawable.ic_baseline_screen_lock_portrait_24, keepOn) {
            keepOn = it; settings.keepScreenOn = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.hide_scroll_bar), R.drawable.ic_round_no_scroll_bar, hideScroll) {
            hideScroll = it; settings.hideScrollBar = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.hide_page_numbers), R.drawable.ic_page_numbering, hideNumbers) {
            hideNumbers = it; settings.hidePageNumbers = it; activity.applySettings()
        }
        SwitchLine(stringResource(R.string.horizontal_scroll_bar), R.drawable.ic_round_straighten_24, horizontalBar) {
            horizontalBar = it; settings.horizontalScrollBar = it; activity.applySettings()
        }
    }

    @Composable
    private fun DataTab(activity: MangaReaderActivity, settings: CurrentReaderSettings) {
        var preload by remember { mutableFloatStateOf(settings.preloadAmount.toFloat()) }
        var chapterTransition by remember { mutableStateOf(settings.alwaysShowChapterTransition) }
        var playMusic by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.ReaderPlayMusic)) }
        var mode by remember { mutableIntStateOf(settings.dataSaverMode) }
        var quality by remember { mutableFloatStateOf(settings.dataSaverImageQuality.toFloat()) }
        var ignoreJpeg by remember { mutableStateOf(settings.dataSaverIgnoreJpeg) }
        var ignoreGif by remember { mutableStateOf(settings.dataSaverIgnoreGif) }
        var formatJpeg by remember { mutableStateOf(settings.dataSaverImageFormatJpeg) }
        val modeNames = listOf(
            stringResource(R.string.disabled), stringResource(R.string.bandwidth_hero), stringResource(R.string.wsrv_nl),
        )

        SliderLine(
            stringResource(R.string.preload_amount), "${preload.toInt()} Pages", preload, 1f, 10f, 1f,
            onChange = {
                preload = it
                val amount = it.toInt()
                settings.preloadAmount = amount
                PrefManager.setVal(PrefName.PagePreloadAmount, amount)
                activity.updatePreloadAmount(amount)
            },
        )
        SwitchLine(stringResource(R.string.always_show_chapter_transition), R.drawable.ic_round_view_column_24, chapterTransition) {
            chapterTransition = it
            settings.alwaysShowChapterTransition = it
            PrefManager.setVal(PrefName.AlwaysShowChapterTransition, it)
            activity.saveCurrentSettings()
        }
        SwitchLine(stringResource(R.string.reader_play_music), R.drawable.ic_round_music_note_24, playMusic) {
            playMusic = it
            activity.setMusicPlaybackEnabled(it)
        }
        SectionLabel(stringResource(R.string.data_saver), top = 16)
        IconChoiceLine(
            stringResource(R.string.data_saver_mode), modeNames[mode],
            listOf(R.drawable.ic_round_close_24, R.drawable.ic_round_refresh_24, R.drawable.ic_round_photo_size_select_actual_24),
            mode,
            size = 42,
            spacing = 8,
            end = 4,
            // borderless, centerInside ImageButtons with no card behind them
            card = null,
            iconSize = 24,
            tint = MaterialTheme.colorScheme.primary,
            valueColor = MaterialTheme.colorScheme.onSurface,
            valueStyle = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
            onSelect = { index ->
                mode = index
                settings.dataSaverMode = index
                PrefManager.setVal(PrefName.DataSaverMode, index)
                clearBitmaps()
                activity.applySettings()
            },
            descriptions = modeNames,
        )
        SliderLine(
            "${stringResource(R.string.data_saver_quality)} (${quality.toInt()}%)", "", quality, 10f, 100f, 5f,
            labelStyle = TextStyle(fontFamily = PoppinsFamily, fontSize = 13.sp),
            top = 12,
            labelAlpha = 0.58f,
            onChange = { quality = it },
            onFinished = {
                val q = quality.toInt()
                settings.dataSaverImageQuality = q
                PrefManager.setVal(PrefName.DataSaverImageQuality, q)
                clearBitmaps()
                activity.applySettings()
            },
        )
        SwitchLine(stringResource(R.string.data_saver_ignore_jpeg), R.drawable.ic_round_photo_size_select_actual_24, ignoreJpeg) {
            ignoreJpeg = it
            settings.dataSaverIgnoreJpeg = it
            PrefManager.setVal(PrefName.DataSaverIgnoreJpeg, it)
            clearBitmaps()
            activity.applySettings()
        }
        SwitchLine(stringResource(R.string.data_saver_ignore_gif), R.drawable.ic_round_animation_24, ignoreGif) {
            ignoreGif = it
            settings.dataSaverIgnoreGif = it
            PrefManager.setVal(PrefName.DataSaverIgnoreGif, it)
            clearBitmaps()
            activity.applySettings()
        }
        SwitchLine(stringResource(R.string.data_saver_image_format_jpeg), R.drawable.ic_round_photo_size_select_actual_24, formatJpeg) {
            formatJpeg = it
            settings.dataSaverImageFormatJpeg = it
            PrefManager.setVal(PrefName.DataSaverImageFormatJpeg, it)
            clearBitmaps()
            activity.applySettings()
        }
        InfoText(stringResource(R.string.data_saver_image_format_info), pull = 4)
    }

    override fun onDestroyView() {
        (activity as? MangaReaderActivity)?.saveCurrentSettings()
        super.onDestroyView()
    }

    companion object {
        private const val KEY_TAB = "tab"
        fun newInstance() = ReaderSettingsDialogFragment()
    }
}
