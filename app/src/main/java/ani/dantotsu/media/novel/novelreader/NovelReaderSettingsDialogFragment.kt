package ani.dantotsu.media.novel.novelreader

import ani.dantotsu.ui.components.sheetScroller
import android.view.ViewGroup
import android.view.View
import android.view.LayoutInflater
import android.os.Bundle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.CompositionLocalProvider
import ani.dantotsu.ui.components.LocalSheetInset
import ani.dantotsu.ui.components.SpinnerLine
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.settings.CurrentNovelReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.ui.components.ComposeBottomSheetFragment
import ani.dantotsu.ui.components.IconChoiceLine
import ani.dantotsu.ui.components.InfoText
import ani.dantotsu.ui.components.SliderLine
import ani.dantotsu.ui.components.StepperLine
import ani.dantotsu.ui.components.SwitchLine
import ani.dantotsu.ui.theme.PoppinsFamily
import kotlinx.coroutines.delay

/** Live novel reader settings; each change is applied to the open reader straight away. */
class NovelReaderSettingsDialogFragment : ComposeBottomSheetFragment() {

    override val opensOverImmersiveScreen = true

    private val fonts = listOf(
        "Default", "Sans-Serif", "Serif", "Monospace", "Poppins", "OpenDyslexic", "Cursive",
        "AccessibleDfA", "IA Writer Duospace",
    )

    // The whole sheet scrolls in a NestedScrollView, as the XML one did.
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        requireContext().sheetScroller { Settings() }.apply { setBackgroundResource(R.drawable.bottom_sheet_background) }

    @Composable
    private fun Settings() {
        val activity = requireActivity() as NovelReaderActivity
        val settings = activity.defaultSettings

        var theme by remember { mutableStateOf(settings.currentThemeName) }
        var font by remember { mutableStateOf(PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, "Default")) }
        var fontSize by remember { mutableIntStateOf(PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, 100)) }
        var layout by remember { mutableIntStateOf(settings.layout.ordinal) }
        var dual by remember { mutableIntStateOf(settings.dualPageMode.ordinal) }
        var lineHeight by remember { mutableFloatStateOf(settings.lineHeight) }
        var margin by remember { mutableFloatStateOf(settings.margin) }
        var maxInline by remember { mutableIntStateOf(settings.maxInlineSize) }
        var maxBlock by remember { mutableIntStateOf(settings.maxBlockSize) }
        var dark by remember { mutableStateOf(settings.useDarkTheme) }
        var oled by remember { mutableStateOf(settings.useOledTheme) }
        var bold by remember { mutableStateOf(PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_BOLD_FONT, false)) }
        var keepOn by remember { mutableStateOf(settings.keepScreenOn) }
        var volume by remember { mutableStateOf(settings.volumeButtons) }
        var autoScroll by remember { mutableStateOf(PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL, false)) }
        var speed by remember {
            mutableFloatStateOf(PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL_SPEED, 3f).toFloat().coerceIn(0.5f, 10f))
        }

        // Theme and font changes are debounced so scrolling the menu doesn't re-render the book each time.
        LaunchedEffect(theme) {
            if (theme != settings.currentThemeName) {
                settings.currentThemeName = theme
                delay(150)
                activity.applySettings()
            }
        }
        LaunchedEffect(font) {
            if (font != PrefManager.getCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, "Default")) {
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_FAMILY, font)
                delay(100)
                activity.applySettings()
            }
        }

        CompositionLocalProvider(LocalSheetInset provides 32.dp) {
            Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
            Text(
                stringResource(R.string.reader_settings),
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(fontFamily = PoppinsFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp),
            )
            SpinnerLine(stringResource(R.string.theme), activity.themes.map { it.name }, theme) { theme = it }
            SpinnerLine("Font", fonts, font, top = 4) { font = it }
            StepperLine(
                "Font Size", fontSize.toString(),
                onMinus = { fontSize = (fontSize - 5).coerceAtLeast(50); saveFontSize(activity, fontSize) },
                onPlus = { fontSize = (fontSize + 5).coerceAtMost(300); saveFontSize(activity, fontSize) },
                onCommit = {
                    fontSize = (it.toIntOrNull() ?: 100).coerceIn(50, 300)
                    saveFontSize(activity, fontSize)
                },
            )
            IconChoiceLine(
                stringResource(R.string.layout), CurrentNovelReaderSettings.Layouts[layout]?.string.orEmpty(),
                listOf(R.drawable.ic_round_amp_stories_24, R.drawable.ic_round_view_column_24), layout,
                { index ->
                    settings.layout = CurrentNovelReaderSettings.Layouts[index] ?: CurrentNovelReaderSettings.Layouts.PAGED
                    layout = settings.layout.ordinal
                    activity.applySettings()
                },
                size = 48, spacing = 0, corner = 16, titleOnTop = true,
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
                size = 48, spacing = 0, top = 16, corner = 16, titleOnTop = true,
            )
            StepperLine(
                "Line Height", lineHeight.toString(),
                onMinus = { lineHeight = (Math.round((lineHeight - 0.1f) * 10f) / 10f).coerceAtLeast(0.5f); settings.lineHeight = lineHeight; activity.applySettings() },
                onPlus = { lineHeight = Math.round((lineHeight + 0.1f) * 10f) / 10f; settings.lineHeight = lineHeight; activity.applySettings() },
                onCommit = { lineHeight = it.toFloatOrNull() ?: 1.4f; settings.lineHeight = lineHeight; activity.applySettings() },
            )
            StepperLine(
                "Side Margin", margin.toString(),
                onMinus = {
                    val step = if (margin <= 0.4f) 0.01f else 0.1f
                    val factor = if (margin <= 0.4f) 100f else 10f
                    margin = (Math.round((margin - step) * factor) / factor).coerceAtLeast(0.01f)
                    settings.margin = margin; activity.applySettings()
                },
                onPlus = {
                    val step = if (margin < 0.4f) 0.01f else 0.1f
                    val factor = if (margin < 0.4f) 100f else 10f
                    margin = Math.round((margin + step) * factor) / factor
                    settings.margin = margin; activity.applySettings()
                },
                onCommit = { margin = it.toFloatOrNull() ?: 0.06f; settings.margin = margin; activity.applySettings() },
            )
            StepperLine(
                "Maximum Inline Size", maxInline.toString(),
                onMinus = { maxInline -= 10; settings.maxInlineSize = maxInline; activity.applySettings() },
                onPlus = { maxInline += 10; settings.maxInlineSize = maxInline; activity.applySettings() },
                onCommit = { maxInline = it.toIntOrNull() ?: 720; settings.maxInlineSize = maxInline; activity.applySettings() },
            )
            InfoText("Maximum column width (horizontal writing) or height (vertical writing)", size = 14)
            StepperLine(
                "Maximum Block Size", maxBlock.toString(),
                onMinus = { maxBlock -= 10; settings.maxBlockSize = maxBlock; activity.applySettings() },
                onPlus = { maxBlock += 10; settings.maxBlockSize = maxBlock; activity.applySettings() },
                onCommit = { maxBlock = it.toIntOrNull() ?: 720; settings.maxBlockSize = maxBlock; activity.applySettings() },
            )
            InfoText("Maximum height (horizontal writing) or width (vertical writing)", size = 14)
            SwitchLine(stringResource(R.string.use_dark_theme), R.drawable.ic_round_brightness_4_24, dark, height = 64) {
                dark = it; settings.useDarkTheme = it; activity.applySettings()
            }
            SwitchLine(stringResource(R.string.use_oled_theme), R.drawable.ic_round_brightness_4_24, oled, height = 64) {
                oled = it; settings.useOledTheme = it; activity.applySettings()
            }
            SwitchLine("Bold Text", R.drawable.format_bold_24, bold, height = 64) {
                bold = it
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_BOLD_FONT, it)
                activity.applySettings()
            }
            SwitchLine(stringResource(R.string.keep_screen_on), R.drawable.ic_baseline_screen_lock_portrait_24, keepOn, height = 64) {
                keepOn = it; settings.keepScreenOn = it; activity.applySettings()
            }
            SwitchLine(stringResource(R.string.volume_buttons), R.drawable.ic_round_touch_app_24, volume, height = 64) {
                volume = it; settings.volumeButtons = it; activity.applySettings()
            }
            SwitchLine(stringResource(R.string.auto_scroll), R.drawable.ic_round_swipe_vertical_24, autoScroll, height = 64) {
                autoScroll = it
                PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL, it)
                if (it && settings.layout == CurrentNovelReaderSettings.Layouts.PAGED) {
                    settings.layout = CurrentNovelReaderSettings.Layouts.SCROLLED
                    layout = settings.layout.ordinal
                }
                activity.applySettings()
            }
            SliderLine(
                stringResource(R.string.auto_scroll_speed), "${speed}x", speed, 0.5f, 10f, 0.5f,
                top = 4,
                onChange = {
                    speed = it
                    PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_AUTO_SCROLL_SPEED, it)
                    activity.autoScroll.speed = it
                },
            )
            }
        }
    }

    private fun saveFontSize(activity: NovelReaderActivity, size: Int) {
        PrefManager.setCustomVal(ExtraNovelReaderPrefs.PREF_FONT_SIZE_PX, size)
        activity.applySettings()
    }

    companion object {
        fun newInstance() = NovelReaderSettingsDialogFragment()
        const val TAG = "NovelReaderSettingsDialogFragment"
    }
}
