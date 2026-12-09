package ani.dantotsu

import android.app.Activity
import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

fun applySystemFont(activity: Activity) {
    val customTypeface = ani.dantotsu.themes.CustomFontManager.getActiveTypeface()
    val useSystemFont = PrefManager.getVal<Boolean>(PrefName.UseSystemFont)
    if (customTypeface == null && !useSystemFont) return

    val decorView = activity.window.decorView
    applySystemFontToViewTree(decorView)

    if (decorView.getTag(R.id.tag_system_font_applied) == true) return
    decorView.setTag(R.id.tag_system_font_applied, true)

    val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            if (activity.isFinishing || activity.isDestroyed) {
                if (decorView.viewTreeObserver.isAlive) {
                    decorView.viewTreeObserver.removeOnGlobalLayoutListener(this)
                }
                return
            }
            applySystemFontToViewTree(decorView)
        }
    }
    decorView.viewTreeObserver.addOnGlobalLayoutListener(listener)
}

fun applySystemFontToViewTree(view: View) {
    if (view is TextView) {
        applySystemFontToTextView(view)
    } else if (view is ViewGroup) {
        if (view is RecyclerView) {
            if (view.getTag(R.id.tag_system_font_applied) != true) {
                view.setTag(R.id.tag_system_font_applied, true)
                view.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                    override fun onChildViewAttachedToWindow(child: View) {
                        applySystemFontToViewTree(child)
                    }
                    override fun onChildViewDetachedFromWindow(child: View) {}
                })
            }
        }
        for (i in 0 until view.childCount) {
            applySystemFontToViewTree(view.getChildAt(i))
        }
    }
}

private fun applySystemFontToTextView(textView: TextView) {
    if (textView.getTag(R.id.tag_system_font_applied) == true) return
    textView.setTag(R.id.tag_system_font_applied, true)

    val baseTypeface = ani.dantotsu.themes.CustomFontManager.getActiveTypeface() ?: Typeface.DEFAULT
    val currentTf = textView.typeface
    val isBold = currentTf?.isBold == true
    val isItalic = currentTf?.isItalic == true
    val style = when {
        isBold && isItalic -> Typeface.BOLD_ITALIC
        isBold -> Typeface.BOLD
        isItalic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && currentTf != null && currentTf.weight > 0) {
        val weight = when {
            currentTf.weight >= 700 -> Typeface.BOLD
            currentTf.weight >= 600 -> 600
            currentTf.weight >= 500 -> 500
            currentTf.weight <= 300 -> 300
            else -> 400
        }
        textView.typeface = Typeface.create(baseTypeface, weight, isItalic)
    } else {
        textView.setTypeface(baseTypeface, style)
    }
}
