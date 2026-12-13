package ani.dantotsu.settings

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import ani.dantotsu.ui.components.StepperLine
import ani.dantotsu.ui.components.IconChoiceLine
import ani.dantotsu.ui.components.SwitchLine
import ani.dantotsu.ui.theme.DantotsuTheme
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.initActivity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.padding
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import android.os.Bundle
import ani.dantotsu.R
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.stepperRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString

class ReaderSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        setContent { DantotsuTheme { ReaderSettingsPage { onBackPressedDispatcher.onBackPressed() } } }
    }
}

/** activity_reader_settings. */
@Composable
private fun ReaderSettingsPage(onBack: () -> Unit) {
    BespokeSettingsPage(R.string.reader_settings, null, R.drawable.ic_round_reader_settings, onBack) {
        ExpandableSection(stringResource(R.string.default_manga_settings)) { MangaDefaults() }
        ExpandableSection(stringResource(R.string.default_novel_settings)) { NovelDefaults() }
        SectionTitle(stringResource(R.string.general), top = 28)
        Toggle(PrefName.ShowSource, R.string.source_info, R.drawable.ic_round_info_24)
        Spacer(Modifier.height(8.dp))
        Toggle(PrefName.ShowSystemBars, R.string.show_system_bars, R.drawable.ic_round_smart_button_24)
        Spacer(Modifier.height(8.dp))
        SectionTitle(stringResource(R.string.update_progress), top = 16)
        var ask by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.AskIndividualReader)) }
        SwitchLine(stringResource(R.string.ask_update_progress_manga), R.drawable.ic_anilist, ask, height = 64) {
            ask = it
            PrefManager.setVal(PrefName.AskIndividualReader, it)
        }
        InfoLine(R.string.ask_update_progress_info_chap, Modifier.padding(bottom = 8.dp))
        Toggle(PrefName.ChapterZeroReader, R.string.ask_update_progress_chapter_zero, R.drawable.ic_round_assist_walker_24, enabled = !ask)
        InfoLine(R.string.ask_update_progress_info_zero, Modifier.padding(bottom = 8.dp))
        val veryBold = stringResource(R.string.very_bold)
        Toggle(PrefName.UpdateForHReader, R.string.ask_update_progress_doujin, R.drawable.ic_round_auto_awesome_24) {
            if (it) snackString(veryBold)
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** A 64dp switch row bound to a preference. */
@Composable
private fun Toggle(key: PrefName, title: Int, icon: Int, enabled: Boolean = true, onChange: (Boolean) -> Unit = {}) {
    var checked by remember { mutableStateOf(PrefManager.getVal<Boolean>(key)) }
    SwitchLine(stringResource(title), icon, checked, enabled = enabled, height = 64) {
        checked = it
        PrefManager.setVal(key, it)
        onChange(it)
    }
}

/** A row of dimmed icon buttons bound to an ordinal preference. */
@Composable
private fun Picker(key: PrefName, title: Int, icons: List<Int>, label: (Int) -> String) {
    // the rows of the old layout sat 16dp below what was above them and 8dp above what followed
    var selected by remember { mutableIntStateOf(PrefManager.getVal<Int>(key).coerceIn(0, icons.lastIndex)) }
    IconChoiceLine(
        stringResource(title), label(selected), icons, selected,
        { selected = it; PrefManager.setVal(key, it) },
        size = 48, spacing = 0, top = 16,
    )
}

private val dualIcons = listOf(R.drawable.ic_round_close_24, R.drawable.ic_round_screen_rotation_24, R.drawable.ic_round_menu_book_24)

private fun dualLabel(index: Int) = CurrentReaderSettings.DualPageModes[index]?.toString().orEmpty()

@Composable
private fun MangaDefaults() {
    val layouts = stringArrayResource(R.array.manga_layouts)
    val directions = stringArrayResource(R.array.manga_directions)
    Toggle(PrefName.AutoDetectWebtoon, R.string.auto_detect_webtoon, R.drawable.ic_round_auto_awesome_24)
    InfoLine(R.string.auto_detect_webtoon_info, Modifier.padding(bottom = 8.dp))
    Picker(
        PrefName.LayoutReader, R.string.layout,
        listOf(R.drawable.ic_round_amp_stories_24, R.drawable.ic_round_view_array_24, R.drawable.ic_round_view_column_24),
    ) { layouts[it] }
    var direction by remember { mutableIntStateOf(PrefManager.getVal<Int>(PrefName.Direction).coerceIn(0, directions.lastIndex)) }
    IconChoiceLine(
        stringResource(R.string.direction), directions[direction], listOf(R.drawable.ic_round_swipe_up_alt_24), 0,
        {
            direction = (direction + 1) % directions.size
            PrefManager.setVal(PrefName.Direction, direction)
        },
        size = 48, iconRotation = 90f * direction,
    )
    Picker(PrefName.DualPageModeReader, R.string.dual_page, dualIcons, ::dualLabel)
    InfoLine(R.string.dual_page_info, Modifier.pullUp(8).padding(bottom = 8.dp))
    Toggle(PrefName.OverScrollMode, R.string.over_scroll, R.drawable.ic_round_swipe_vertical_24)
    Toggle(PrefName.TrueColors, R.string.true_colors, R.drawable.ic_round_high_quality_24)
    InfoLine(R.string.true_colors_info, Modifier.pullUp(8).padding(bottom = 8.dp))
    Toggle(PrefName.Rotation, R.string.image_rotation, R.drawable.ic_round_screen_rotation_alt_24)
    Toggle(PrefName.CropBorders, R.string.crop_borders, R.drawable.ic_round_auto_awesome_24)
    Toggle(PrefName.Padding, R.string.spaced_pages, R.drawable.ic_round_space_bar_24)
    Toggle(PrefName.HideScrollBar, R.string.hide_scroll_bar, R.drawable.ic_round_no_scroll_bar)
    Toggle(PrefName.HidePageNumbers, R.string.hide_page_numbers, R.drawable.ic_page_numbering)
    Toggle(PrefName.HorizontalScrollBar, R.string.horizontal_scroll_bar, R.drawable.ic_round_straighten_24)
    Toggle(PrefName.KeepScreenOn, R.string.keep_screen_on, R.drawable.ic_baseline_screen_lock_portrait_24)
    Toggle(PrefName.VolumeButtonsReader, R.string.volume_buttons, R.drawable.ic_round_touch_app_24)
    Toggle(PrefName.WrapImages, R.string.wrap_images, R.drawable.ic_round_fullscreen_24)
    InfoLine(R.string.wrap_images_info, Modifier.pullUp(8).padding(bottom = 8.dp))
    Toggle(PrefName.LongClickImage, R.string.image_long_clicking, R.drawable.ic_round_touch_app_24)
}

@Composable
private fun NovelDefaults() {
    Picker(PrefName.LayoutNovel, R.string.layout, listOf(R.drawable.ic_round_amp_stories_24, R.drawable.ic_round_view_column_24)) {
        CurrentNovelReaderSettings.Layouts[it]?.string.orEmpty()
    }
    Picker(PrefName.DualPageModeNovel, R.string.dual_page, dualIcons, ::dualLabel)
    FloatStepper(PrefName.LineHeight, R.string.novel_line_height, 0.1f, 1.4f)
    FloatStepper(PrefName.Margin, R.string.novel_margin, 0.01f, 0.06f)
    IntStepper(PrefName.MaxInlineSize, R.string.novel_max_inline_size)
    InfoLine(R.string.novel_max_inline_size_info, Modifier.padding(bottom = 8.dp))
    IntStepper(PrefName.MaxBlockSize, R.string.novel_max_block_size)
    InfoLine(R.string.novel_max_block_size_info, Modifier.padding(bottom = 8.dp))
    Toggle(PrefName.UseDarkThemeNovel, R.string.use_dark_theme, R.drawable.ic_round_brightness_4_24)
    Toggle(PrefName.UseOledThemeNovel, R.string.use_oled_theme, R.drawable.ic_round_brightness_4_24)
    Toggle(PrefName.KeepScreenOnNovel, R.string.keep_screen_on, R.drawable.ic_baseline_screen_lock_portrait_24)
    Toggle(PrefName.VolumeButtonsNovel, R.string.volume_buttons, R.drawable.ic_round_touch_app_24)
}

@Composable
private fun FloatStepper(key: PrefName, title: Int, step: Float, fallback: Float) {
    var value by remember { mutableFloatStateOf(PrefManager.getVal(key)) }
    fun set(new: Float) {
        value = Math.round(new * 100f) / 100f
        PrefManager.setVal(key, value)
    }
    StepperLine(
        stringResource(title), value.toString(),
        onMinus = { set(value - step) }, onPlus = { set(value + step) },
        onCommit = { set(it.toFloatOrNull() ?: fallback) },
        top = 16,
    )
}

@Composable
private fun IntStepper(key: PrefName, title: Int) {
    var value by remember { mutableIntStateOf(PrefManager.getVal(key)) }
    fun set(new: Int) {
        value = new
        PrefManager.setVal(key, value)
    }
    StepperLine(
        stringResource(title), value.toString(),
        onMinus = { set(value - 10) }, onPlus = { set(value + 10) },
        onCommit = { set(it.toIntOrNull() ?: 720) },
        top = 16,
    )
}

/** Defaults for the manga reader and the novel reader (each reader can still override them while reading). */
object ReaderScreen : SettingsScreen("reader", R.string.reader_settings, R.drawable.ic_round_reader_settings, R.string.reader_settings_desc) {

    override val activity get() = ReaderSettingsActivity::class.java

    private fun segments(key: PrefName, title: Int, summary: Int?, icon: Int?, options: List<Segment>) = Row(
        id = key.name, title = title, summary = summary, icon = icon, keys = listOf(key),
        kind = Kind.Segmented(
            options = options,
            get = { PrefManager.getVal(key) },
            set = { _, value -> PrefManager.setVal(key, value) },
        ),
    )

    private fun layoutLabel(index: Int) = Segment(null) { c -> c.resources.getStringArray(R.array.manga_layouts)[index] }

    private val dualPage = listOf(
        Segment(R.drawable.ic_round_close_24, labelText = { CurrentReaderSettings.DualPageModes.No.toString() }),
        Segment(R.drawable.ic_round_screen_rotation_24, labelText = { CurrentReaderSettings.DualPageModes.Automatic.toString() }),
        Segment(R.drawable.ic_round_menu_book_24, labelText = { CurrentReaderSettings.DualPageModes.Force.toString() }),
    )

    override fun sections() = listOf(
        Section(R.string.general, listOf(
            switchRow(PrefName.ShowSource, R.string.source_info, null, R.drawable.ic_round_info_24),
            switchRow(PrefName.ShowSystemBars, R.string.show_system_bars, null, R.drawable.ic_round_smart_button_24),
        )),
        Section(R.string.default_manga_settings, listOf(
            switchRow(PrefName.AutoDetectWebtoon, R.string.auto_detect_webtoon, R.string.auto_detect_webtoon_info,
                R.drawable.ic_round_auto_awesome_24),
            segments(PrefName.LayoutReader, R.string.layout, null, null, listOf(
                Segment(R.drawable.ic_round_amp_stories_24) { c -> c.resources.getStringArray(R.array.manga_layouts)[0] },
                Segment(R.drawable.ic_round_view_array_24) { c -> c.resources.getStringArray(R.array.manga_layouts)[1] },
                Segment(R.drawable.ic_round_view_column_24) { c -> c.resources.getStringArray(R.array.manga_layouts)[2] },
            )),
            choiceRow(PrefName.Direction, R.string.direction, R.drawable.ic_round_swipe_up_alt_24,
                labels = { it.resources.getStringArray(R.array.manga_directions).toList() }),
            segments(PrefName.DualPageModeReader, R.string.dual_page, R.string.dual_page_info, null, dualPage),
            switchRow(PrefName.OverScrollMode, R.string.over_scroll, null, R.drawable.ic_round_swipe_vertical_24),
            switchRow(PrefName.TrueColors, R.string.true_colors, R.string.true_colors_info, R.drawable.ic_round_high_quality_24),
            switchRow(PrefName.Rotation, R.string.image_rotation, null, R.drawable.ic_round_screen_rotation_alt_24),
            switchRow(PrefName.CropBorders, R.string.crop_borders, null, R.drawable.ic_round_auto_awesome_24),
            switchRow(PrefName.Padding, R.string.spaced_pages, null, R.drawable.ic_round_space_bar_24),
            switchRow(PrefName.HideScrollBar, R.string.hide_scroll_bar, null, R.drawable.ic_round_no_scroll_bar),
            switchRow(PrefName.HidePageNumbers, R.string.hide_page_numbers, null, R.drawable.ic_page_numbering),
            switchRow(PrefName.HorizontalScrollBar, R.string.horizontal_scroll_bar, null, R.drawable.ic_round_straighten_24),
            switchRow(PrefName.KeepScreenOn, R.string.keep_screen_on, null, R.drawable.ic_baseline_screen_lock_portrait_24),
            switchRow(PrefName.VolumeButtonsReader, R.string.volume_buttons, null, R.drawable.ic_round_touch_app_24),
            switchRow(PrefName.WrapImages, R.string.wrap_images, R.string.wrap_images_info, R.drawable.ic_round_fullscreen_24),
            switchRow(PrefName.LongClickImage, R.string.image_long_clicking, null, R.drawable.ic_round_touch_app_24),
        )),
        Section(R.string.default_novel_settings, listOf(
            segments(PrefName.LayoutNovel, R.string.layout, null, null, listOf(
                Segment(R.drawable.ic_round_amp_stories_24) { CurrentNovelReaderSettings.Layouts.PAGED.string },
                Segment(R.drawable.ic_round_view_column_24) { CurrentNovelReaderSettings.Layouts.SCROLLED.string },
            )),
            segments(PrefName.DualPageModeNovel, R.string.dual_page, null, null, dualPage),
            stepperRow(PrefName.LineHeight, R.string.novel_line_height, null, null, from = 0.5f, to = 3f, step = 0.1f,
                format = { _, v -> "%.1f".format(v) }),
            stepperRow(PrefName.Margin, R.string.novel_margin, null, null, from = 0f, to = 0.5f, step = 0.01f,
                format = { _, v -> "%.2f".format(v) }),
            stepperRow(PrefName.MaxInlineSize, R.string.novel_max_inline_size, R.string.novel_max_inline_size_info, null,
                from = 100f, to = 3000f, step = 10f, format = { _, v -> v.toInt().toString() }),
            stepperRow(PrefName.MaxBlockSize, R.string.novel_max_block_size, R.string.novel_max_block_size_info, null,
                from = 100f, to = 3000f, step = 10f, format = { _, v -> v.toInt().toString() }),
            switchRow(PrefName.UseDarkThemeNovel, R.string.use_dark_theme, null, R.drawable.ic_round_brightness_4_24),
            switchRow(PrefName.UseOledThemeNovel, R.string.use_oled_theme, null, R.drawable.ic_round_brightness_4_24),
            switchRow(PrefName.KeepScreenOnNovel, R.string.keep_screen_on, null, R.drawable.ic_baseline_screen_lock_portrait_24),
            switchRow(PrefName.VolumeButtonsNovel, R.string.volume_buttons, null, R.drawable.ic_round_touch_app_24),
        )),
        Section(R.string.update_progress, listOf(
            switchRow(PrefName.AskIndividualReader, R.string.ask_update_progress_manga,
                R.string.ask_update_progress_info_chap, R.drawable.ic_anilist, refresh = true),
            switchRow(PrefName.ChapterZeroReader, R.string.ask_update_progress_chapter_zero,
                R.string.ask_update_progress_info_zero, R.drawable.ic_round_assist_walker_24,
                enabled = { !PrefManager.getVal<Boolean>(PrefName.AskIndividualReader) }),
            switchRow(PrefName.UpdateForHReader, R.string.ask_update_progress_doujin, null,
                R.drawable.ic_round_auto_awesome_24,
                onChange = { host, on -> if (on) snackString(host.activity.getString(R.string.very_bold)) }),
        )),
    )
}
