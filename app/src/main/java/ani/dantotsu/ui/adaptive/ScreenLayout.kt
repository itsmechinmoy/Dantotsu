package ani.dantotsu.ui.adaptive

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.staticCompositionLocalOf
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.tv.isTelevision

/** The layout a screen is drawn in: the phone one, or a big-screen one with a side menu. */
enum class ScreenLayout {
    PHONE, TABLET, TV;

    val isBigScreen: Boolean get() = this != PHONE
}

/** What the Screen layout setting holds, in the order its options are shown. */
enum class LayoutChoice { AUTO, PHONE, TABLET, TV }

// Material's medium width: from here a side menu fits beside the content.
private const val TABLET_SMALLEST_WIDTH_DP = 600

fun Context.screenLayout(config: Configuration = resources.configuration): ScreenLayout {
    val choice = LayoutChoice.entries.getOrElse(PrefManager.getVal<Int>(PrefName.LayoutMode)) { LayoutChoice.AUTO }
    return when (choice) {
        LayoutChoice.PHONE -> ScreenLayout.PHONE
        LayoutChoice.TABLET -> ScreenLayout.TABLET
        LayoutChoice.TV -> ScreenLayout.TV
        LayoutChoice.AUTO -> when {
            isTelevision() -> ScreenLayout.TV
            config.smallestScreenWidthDp >= TABLET_SMALLEST_WIDTH_DP -> ScreenLayout.TABLET
            else -> ScreenLayout.PHONE
        }
    }
}

/** The layout of the screen being drawn, provided by [ani.dantotsu.ui.theme.DantotsuTheme]. */
val LocalScreenLayout = staticCompositionLocalOf { ScreenLayout.PHONE }
