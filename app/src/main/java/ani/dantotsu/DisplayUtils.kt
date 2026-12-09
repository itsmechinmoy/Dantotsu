package ani.dantotsu

import android.content.Context
import android.content.res.Resources.getSystem
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.math.MathUtils.clamp
import uy.kohesive.injekt.api.get
import java.lang.reflect.Field
import kotlin.math.log2
import kotlin.math.pow

var statusBarHeight = 0

var navBarHeight = 0

val Int.dp: Float get() = this / getSystem().displayMetrics.density

val Float.px: Int get() = (this * getSystem().displayMetrics.density).toInt()

val Int.px: Int get() = (this * getSystem().displayMetrics.density).toInt()

val Double.px: Int get() = (this * getSystem().displayMetrics.density).toInt()

val Int.toPx
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, this.toFloat(), getSystem().displayMetrics
    ).toInt()

fun getCurrentBrightnessValue(context: Context): Float {
    fun getMax(): Int {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

        val fields: Array<Field> = powerManager.javaClass.declaredFields
        for (field in fields) {
            if (field.name.equals("BRIGHTNESS_ON")) {
                field.isAccessible = true
                return try {
                    field.get(powerManager)?.toString()?.toInt() ?: 255
                } catch (_: IllegalAccessException) {
                    255
                }
            }
        }
        return 255
    }

    fun getCur(): Float {
        return Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            127
        ).toFloat()
    }

    return brightnessConverter(getCur() / getMax(), true)
}

fun brightnessConverter(it: Float, fromLog: Boolean) =
    clamp(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            if (fromLog) log2(it * 256f) * 12.5f / 100f else 2f.pow(it * 100f / 12.5f) / 256f
        else it, 0.001f, 1f
    )
