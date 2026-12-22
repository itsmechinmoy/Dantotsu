package ani.dantotsu.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The "Material 3 Expressive" setting. Off keeps the classic look; on swaps in spring motion,
 * rounder shapes and the expressive components (loading indicator, button groups, pill indicators).
 * Changing it reloads the app, so reading it once per screen is enough.
 */
object Expressive {
    val enabled: Boolean get() = PrefManager.getVal(PrefName.ExpressiveUi)
}

/** Whether the screen is drawn in the expressive style; set by [DantotsuTheme]. */
val LocalExpressive = staticCompositionLocalOf { false }

/** M3 Expressive leans on bigger, softer corners for containers. */
internal val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)
