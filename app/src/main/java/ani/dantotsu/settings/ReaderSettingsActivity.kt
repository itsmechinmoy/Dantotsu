package ani.dantotsu.settings

import ani.dantotsu.R
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.stepperRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString

class ReaderSettingsActivity : SettingsScreenActivity() {
    override val screen get() = ReaderScreen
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
