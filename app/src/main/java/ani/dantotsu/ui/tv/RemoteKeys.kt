package ani.dantotsu.ui.tv

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.view.InputDevice
import android.view.KeyEvent

fun Context.isTelevision(): Boolean =
    getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

/**
 * True for a key from a TV remote or a gamepad. A full keyboard on a phone or tablet is not one, so
 * it keeps its own shortcuts.
 */
fun KeyEvent.isFromRemote(context: Context): Boolean {
    if (context.isTelevision()) return true
    val source = device ?: return true
    return source.isVirtual || source.keyboardType != InputDevice.KEYBOARD_TYPE_ALPHABETIC
}

/** The OK button of a remote, or its stand-in on a keyboard or gamepad. */
fun KeyEvent.isConfirmKey(): Boolean =
    keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER ||
        keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_BUTTON_A
