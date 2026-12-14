package ani.dantotsu.connections.remote

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inspector.WindowInspector
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner

/**
 * Plays a phone's presses on the TV, the way a keyboard sends keys, so focus moves and the app's own
 * remote handling runs. It only reaches this app's windows: Android lets no app press keys elsewhere.
 */
internal object RemoteInput {
    /** Everything the phone may press. Anything else is dropped. */
    val KEYS = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DEL,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    )

    fun press(activity: Activity, code: Int) {
        if (code !in KEYS) return
        val root = window(activity)
        if (code == KeyEvent.KEYCODE_BACK) back(root) else send(root.findFocus() ?: root, code)
    }

    /** Puts [text] into the focused text field. */
    fun type(activity: Activity, text: String) {
        val root = window(activity)
        val target = root.findFocus() ?: root
        if (target.onCreateInputConnection(EditorInfo())?.commitText(text, 1) == true) return
        // no field to commit into: typed as keys, which only covers what a keyboard has on it
        val keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())
        val input = target.context.getSystemService(InputMethodManager::class.java)
        keys?.forEach { input.dispatchKeyEventFromInputMethod(target, it) }
    }

    /** The window in front, which may be a sheet, dialog or menu rather than the screen. */
    private fun window(activity: Activity): View {
        val front = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WindowInspector.getGlobalWindowViews().lastOrNull { it.hasWindowFocus() }
        } else {
            null
        }
        return front ?: activity.window.decorView
    }

    /** A Back sent as a key is not delivered where the app uses the newer back callbacks. */
    private fun back(root: View) {
        val owner = root.findViewTreeOnBackPressedDispatcherOwner()
        if (owner != null) {
            owner.onBackPressedDispatcher.onBackPressed()
        } else {
            // a menu has no dispatcher of its own, and closes on Escape
            root.dispatchKeyEvent(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE))
            root.dispatchKeyEvent(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
        }
    }

    private fun send(target: View, code: Int) {
        val input = target.context.getSystemService(InputMethodManager::class.java)
        input.dispatchKeyEventFromInputMethod(target, key(KeyEvent.ACTION_DOWN, code))
        input.dispatchKeyEventFromInputMethod(target, key(KeyEvent.ACTION_UP, code))
    }

    private fun key(action: Int, code: Int): KeyEvent {
        val now = SystemClock.uptimeMillis()
        return KeyEvent(
            now, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
        )
    }
}
