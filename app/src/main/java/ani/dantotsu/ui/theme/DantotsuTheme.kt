package ani.dantotsu.ui.theme

import android.content.Context
import androidx.annotation.AttrRes
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.ui.adaptive.LocalScreenLayout
import ani.dantotsu.ui.adaptive.screenLayout
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors

/**
 * Compose theme that reads its colours from the activity's XML theme (ThemeManager, Material You
 * and the custom colour all end up there), so Compose screens look exactly like the View ones.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DantotsuTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = remember(context) { context.themedColorScheme() }
    val typography = remember(context) { dantotsuTypography() }
    val bounce = remember(context) { PrefManager.getVal<Boolean>(PrefName.BounceEffect) }
    val configuration = LocalConfiguration.current
    val layout = remember(context, configuration) { context.screenLayout(configuration) }
    val expressive = remember(context) { Expressive.enabled }
    val body: @Composable () -> Unit = {
        // the "Bounce effect" setting also covers the Compose scrollers (home tab, lists, rows)
        // MaterialTheme hands every Text a 24sp line height and 0.5sp tracking; the XML TextViews had
        // neither, so text sat lower than its neighbours and overflowed small badges.
        ProvideTextStyle(TextStyle(fontFamily = PoppinsFamily)) {
            CompositionLocalProvider(
                LocalRippleConfiguration provides noFocusFill(),
                LocalScreenLayout provides layout,
                LocalExpressive provides expressive,
            ) {
                if (bounce) content() else CompositionLocalProvider(LocalOverscrollFactory provides null, content = content)
            }
        }
    }
    if (expressive) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            motionScheme = MotionScheme.expressive(),
            shapes = ExpressiveShapes,
            typography = typography,
            content = body,
        )
    } else {
        MaterialTheme(colorScheme = colors, typography = typography, content = body)
    }
}

private val BuiltInPoppins = FontFamily(
    Font(R.font.poppins_thin, FontWeight.Thin),
    Font(R.font.poppins, FontWeight.Normal),
    Font(R.font.poppins_semi_bold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

private var customTypeface: android.graphics.Typeface? = null
private var customFamily: FontFamily? = null

/**
 * The app font: Poppins, unless the user picked a custom font or the system font in the settings
 * (which the View screens already honour), so Compose text follows the same choice.
 */
val PoppinsFamily: FontFamily
    get() {
        val custom = ani.dantotsu.themes.CustomFontManager.getActiveTypeface()
        if (custom != null) {
            if (custom !== customTypeface) {
                customTypeface = custom
                customFamily = FontFamily(custom)
            }
            return customFamily!!
        }
        if (ani.dantotsu.settings.saving.PrefManager.getVal<Boolean>(ani.dantotsu.settings.saving.PrefName.UseSystemFont)) {
            return FontFamily.SansSerif
        }
        return BuiltInPoppins
    }

private fun dantotsuTypography(): Typography = Typography().let { base ->
    val family = PoppinsFamily
    fun TextStyle.poppins() = copy(fontFamily = family)
    base.copy(
        displayLarge = base.displayLarge.poppins(),
        displayMedium = base.displayMedium.poppins(),
        displaySmall = base.displaySmall.poppins(),
        headlineLarge = base.headlineLarge.poppins(),
        headlineMedium = base.headlineMedium.poppins(),
        headlineSmall = base.headlineSmall.poppins(),
        titleLarge = base.titleLarge.poppins(),
        titleMedium = base.titleMedium.poppins(),
        titleSmall = base.titleSmall.poppins(),
        bodyLarge = base.bodyLarge.poppins(),
        bodyMedium = base.bodyMedium.poppins(),
        bodySmall = base.bodySmall.poppins(),
        labelLarge = base.labelLarge.poppins(),
        labelMedium = base.labelMedium.poppins(),
        labelSmall = base.labelSmall.poppins(),
    )
}

private fun Context.attrColor(@AttrRes attr: Int, fallback: Int = 0): Color =
    Color(MaterialColors.getColor(this, attr, fallback))

private fun Context.themedColorScheme(): ColorScheme {
    val surface = attrColor(MaterialR.attr.colorSurface)
    return lightColorScheme(
        primary = attrColor(androidx.appcompat.R.attr.colorPrimary),
        onPrimary = attrColor(MaterialR.attr.colorOnPrimary),
        primaryContainer = attrColor(MaterialR.attr.colorPrimaryContainer),
        onPrimaryContainer = attrColor(MaterialR.attr.colorOnPrimaryContainer),
        secondary = attrColor(MaterialR.attr.colorSecondary),
        onSecondary = attrColor(MaterialR.attr.colorOnSecondary),
        secondaryContainer = attrColor(MaterialR.attr.colorSecondaryContainer),
        onSecondaryContainer = attrColor(MaterialR.attr.colorOnSecondaryContainer),
        tertiary = attrColor(MaterialR.attr.colorTertiary),
        onTertiary = attrColor(MaterialR.attr.colorOnTertiary),
        background = attrColor(android.R.attr.colorBackground),
        onBackground = attrColor(MaterialR.attr.colorOnBackground),
        surface = surface,
        onSurface = attrColor(MaterialR.attr.colorOnSurface),
        surfaceVariant = attrColor(MaterialR.attr.colorSurfaceVariant),
        onSurfaceVariant = attrColor(MaterialR.attr.colorOnSurfaceVariant),
        surfaceTint = attrColor(androidx.appcompat.R.attr.colorPrimary),
        outline = attrColor(MaterialR.attr.colorOutline),
        outlineVariant = attrColor(MaterialR.attr.colorOutlineVariant),
        error = attrColor(androidx.appcompat.R.attr.colorError),
        onError = attrColor(MaterialR.attr.colorOnError),
        surfaceContainerLowest = attrColor(MaterialR.attr.colorSurfaceContainerLowest, surface.toArgbInt()),
        surfaceContainerLow = attrColor(MaterialR.attr.colorSurfaceContainerLow, surface.toArgbInt()),
        surfaceContainer = attrColor(MaterialR.attr.colorSurfaceContainer, surface.toArgbInt()),
        surfaceContainerHigh = attrColor(MaterialR.attr.colorSurfaceContainerHigh, surface.toArgbInt()),
        surfaceContainerHighest = attrColor(MaterialR.attr.colorSurfaceContainerHighest, surface.toArgbInt()),
    )
}

private fun Color.toArgbInt(): Int = this.toArgb()

// The focus fill covers an item's whole rectangle, square corners and all. FocusHighlight outlines
// the focused item instead, so only the fill goes; the touch ripple stays.
@OptIn(ExperimentalMaterial3Api::class)
private fun noFocusFill() = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        pressedAlpha = RippleDefaults.RippleAlpha.pressedAlpha,
        focusedAlpha = 0f,
        draggedAlpha = RippleDefaults.RippleAlpha.draggedAlpha,
        hoveredAlpha = RippleDefaults.RippleAlpha.hoveredAlpha,
    )
)
