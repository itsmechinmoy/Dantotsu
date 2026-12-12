package ani.dantotsu

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/** One dropdown row: a 56dp single-line Poppins bold label in the theme's secondary text colour. */
fun dropdownItemView(context: Context): TextView = TextView(context).apply {
    val density = resources.displayMetrics.density
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (56 * density).toInt())
    ellipsize = TextUtils.TruncateAt.MARQUEE
    marqueeRepeatLimit = -1
    isSingleLine = true
    val pad = (16 * density).toInt()
    setPadding(pad, pad, pad, pad)
    ResourcesCompat.getFont(context, R.font.poppins_bold)?.let { typeface = it }
    val attr = TypedValue()
    if (context.theme.resolveAttribute(android.R.attr.textColorSecondary, attr, true)) {
        androidx.core.content.ContextCompat.getColorStateList(context, attr.resourceId)?.let { setTextColor(it) }
    }
}

/** Adapter for the dropdown menus and spinners; builds its rows in code. */
open class DropdownAdapter<T>(context: Context, items: List<T>) : ArrayAdapter<T>(context, 0, items) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = row(position, convertView)

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View = row(position, convertView)

    protected fun row(position: Int, convertView: View?): TextView {
        val view = convertView as? TextView ?: dropdownItemView(context)
        view.text = getItem(position)?.toString().orEmpty()
        return view
    }
}

/** A [DropdownAdapter] whose selected-item view drops its start padding and uses white text. */
open class NoPaddingArrayAdapter<T>(context: Context, items: List<T>) : DropdownAdapter<T>(context, items) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = row(position, convertView)
        view.setPadding(0, view.paddingTop, view.paddingRight, view.paddingBottom)
        view.setTextColor(Color.WHITE)
        return view
    }
}

/** A suffix-styled filter chip (used for chapter ranges and search filters), built in code. */
fun suffixChip(context: Context, params: ViewGroup.MarginLayoutParams = ViewGroup.MarginLayoutParams(
    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
)): com.google.android.material.chip.Chip {
    val density = context.resources.displayMetrics.density
    params.setMargins((4 * density).toInt(), (-4 * density).toInt(), (4 * density).toInt(), (-4 * density).toInt())
    return com.google.android.material.chip.Chip(context).apply {
        layoutParams = params
        setTextAppearance(R.style.Suffix)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        chipBackgroundColor = androidx.core.content.ContextCompat.getColorStateList(context, R.color.chip_background_color)
        chipStrokeColor = android.content.res.ColorStateList.valueOf(
            com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimaryContainer)
        )
    }
}
