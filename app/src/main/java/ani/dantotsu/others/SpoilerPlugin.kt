package ani.dantotsu.others

import android.graphics.Color
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.utils.ColorUtils
import java.util.regex.Pattern

class SpoilerPlugin(private val anilist: Boolean = false) : AbstractMarkwonPlugin() {
    override fun beforeSetText(textView: TextView, markdown: Spanned) {
        val ssb = markdown as? android.text.SpannableStringBuilder
        if (ssb != null) {
            collapseSpoilerBlocks(textView, ssb)
        }
        if (!anilist) {
            val spannable = markdown as? Spannable ?: return
            applySpoilerSpans(spannable, RE)
        }
    }

    override fun afterSetText(textView: TextView) {
        val spanned = textView.text as? Spanned ?: return
        val hasClickable = spanned.getSpans(0, spanned.length, android.text.style.ClickableSpan::class.java).isNotEmpty()
        if (hasClickable && textView.movementMethod == null) {
            textView.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        }
    }

    private fun collapseSpoilerBlocks(
        textView: TextView,
        ssb: android.text.SpannableStringBuilder
    ) {
        val density = textView.resources.displayMetrics.density
        val accentColor = textView.linkTextColors?.defaultColor ?: textView.currentTextColor
        val markers = ssb.getSpans(0, ssb.length, SpoilerMarkerSpan::class.java)
            .mapNotNull { marker ->
                val start = ssb.getSpanStart(marker)
                val end = ssb.getSpanEnd(marker)
                if (start >= 0 && end > start) SpoilerRange(start, end, start, end, marker.label, marker) else null
            }

        val topLevelMarkers = markers.filter { candidate ->
            markers.none { other ->
                other !== candidate &&
                    other.replaceStart <= candidate.replaceStart &&
                    other.replaceEnd >= candidate.replaceEnd
            }
        }.sortedByDescending { it.replaceStart }

        for (range in topLevelMarkers) {
            replaceWithSpoilerPill(ssb, range, density, accentColor)
        }

        collapseRegexMatches(ssb, ARE, density, accentColor, onlyWithImages = false)
        if (!anilist) {
            collapseRegexMatches(ssb, RE, density, accentColor, onlyWithImages = true)
        }
    }

    private fun collapseRegexMatches(
        ssb: android.text.SpannableStringBuilder,
        pattern: Pattern,
        density: Float,
        accentColor: Int,
        onlyWithImages: Boolean
    ) {
        val matcher = pattern.matcher(ssb)
        val matches = mutableListOf<SpoilerRange>()
        while (matcher.find()) {
            val matchStart = matcher.start()
            val matchEnd = matcher.end()
            val alreadyCollapsed = ssb.getSpans(matchStart, matchEnd, SpoilerPillSpan::class.java).isNotEmpty()
            if (alreadyCollapsed) continue

            val (bodyStart, bodyEnd, label) = if (matcher.groupCount() >= 2) {
                Triple(matcher.start(2), matcher.end(2), matcher.group(1)?.trim())
            } else {
                Triple(matchStart + 2, matchEnd - 2, null)
            }
            if (bodyStart < 0 || bodyEnd <= bodyStart) continue

            val hasImage = ssb.getSpans(bodyStart, bodyEnd, io.noties.markwon.image.AsyncDrawableSpan::class.java).isNotEmpty()
            if (onlyWithImages && !hasImage) continue

            matches.add(SpoilerRange(matchStart, matchEnd, bodyStart, bodyEnd, label, null))
        }
        for (range in matches.asReversed()) {
            replaceWithSpoilerPill(ssb, range, density, accentColor)
        }
    }

    private fun replaceWithSpoilerPill(
        ssb: android.text.SpannableStringBuilder,
        range: SpoilerRange,
        density: Float,
        accentColor: Int
    ) {
        if (range.markerSpan != null) {
            ssb.removeSpan(range.markerSpan)
        }
        val rawBody = android.text.SpannableStringBuilder(ssb, range.bodyStart, range.bodyEnd)
        val hiddenContent = trimBoundaryWhitespace(rawBody)
        if (hiddenContent.isEmpty()) return

        val cleanLabel = range.label?.takeIf { it.isNotEmpty() && !it.equals("Spoiler", ignoreCase = true) }
        val pillText = if (cleanLabel != null) {
            val truncated = if (cleanLabel.length > 24) cleanLabel.take(24) + "..." else cleanLabel
            "Spoiler: $truncated (click to view)"
        } else {
            "Spoiler (click to view)"
        }

        ssb.replace(range.replaceStart, range.replaceEnd, pillText)
        val pillEnd = range.replaceStart + pillText.length
        val pillSpan = SpoilerPillSpan(density, accentColor)
        val clickableSpan = RevealSpoilerClickableSpan(hiddenContent, pillSpan)
        ssb.setSpan(pillSpan, range.replaceStart, pillEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        ssb.setSpan(clickableSpan, range.replaceStart, pillEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    class RedditSpoilerSpan : CharacterStyle() {
        var revealed = false
            private set

        override fun updateDrawState(tp: TextPaint) {
            if (!revealed) {
                tp.bgColor = Color.DKGRAY
                tp.color = Color.DKGRAY
            } else {
                tp.bgColor = ColorUtils.applyAlpha(Color.DKGRAY, 25)
            }
        }

        fun setRevealed(revealed: Boolean) {
            this.revealed = revealed
        }
    }

    private class HideSpoilerSyntaxSpan : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.color = 0
        }
    }

    class SpoilerMarkerSpan(val label: String? = null)

    companion object {
        private val RE = Pattern.compile("\\|\\|.+?\\|\\|", Pattern.DOTALL)
        // Matches ~! text !~ and ~!{Label} text !~ with multiline and closest pairing support
        private val ARE = Pattern.compile("~!(?:\\{([^}\r\n<>]*)\\})?(.+?)!~", Pattern.DOTALL)

        private data class SpoilerRange(
            val replaceStart: Int,
            val replaceEnd: Int,
            val bodyStart: Int,
            val bodyEnd: Int,
            val label: String?,
            val markerSpan: SpoilerMarkerSpan?
        )

        private class SpoilerPillSpan(
            private val density: Float,
            private val accentColor: Int
        ) : android.text.style.ReplacementSpan() {
            override fun getSize(
                paint: android.graphics.Paint,
                text: CharSequence,
                start: Int,
                end: Int,
                fm: android.graphics.Paint.FontMetricsInt?
            ): Int {
                if (fm != null) {
                    val vPad = (3f * density).toInt()
                    val fontFm = paint.fontMetricsInt
                    fm.ascent = fontFm.ascent - vPad
                    fm.descent = fontFm.descent + vPad
                    fm.top = fontFm.top - vPad
                    fm.bottom = fontFm.bottom + vPad
                }
                val padX = 8f * density
                return kotlin.math.ceil((paint.measureText(text, start, end) + padX * 2f).toDouble()).toInt()
            }

            override fun draw(
                canvas: android.graphics.Canvas,
                text: CharSequence,
                start: Int,
                end: Int,
                x: Float,
                top: Int,
                y: Int,
                bottom: Int,
                paint: android.graphics.Paint
            ) {
                val origColor = paint.color
                val origStyle = paint.style
                val origUnderline = paint.isUnderlineText

                val accent = (paint as? TextPaint)?.linkColor?.takeIf { it != 0 } ?: accentColor
                val padX = 8f * density
                val padY = 2f * density
                val width = paint.measureText(text, start, end) + padX * 2f
                val rect = android.graphics.RectF(
                    x,
                    y + paint.ascent() - padY,
                    x + width,
                    y + paint.descent() + padY
                )
                val radius = 6f * density
                paint.style = android.graphics.Paint.Style.FILL
                paint.color = androidx.core.graphics.ColorUtils.setAlphaComponent(accent, 38)
                canvas.drawRoundRect(rect, radius, radius, paint)

                paint.color = accent
                paint.isUnderlineText = false
                canvas.drawText(text, start, end, x + padX, y.toFloat(), paint)

                paint.color = origColor
                paint.style = origStyle
                paint.isUnderlineText = origUnderline
            }
        }

        private class RevealSpoilerClickableSpan(
            private val hiddenContent: android.text.SpannableStringBuilder,
            private val pillSpan: SpoilerPillSpan
        ) : android.text.style.ClickableSpan() {
            override fun onClick(widget: android.view.View) {
                val tv = widget as? TextView ?: return
                val spanned = tv.text as? Spanned ?: return
                val start = spanned.getSpanStart(this)
                val end = spanned.getSpanEnd(this)
                if (start < 0 || end < start) return

                val updated = android.text.SpannableStringBuilder(spanned)
                updated.removeSpan(pillSpan)
                updated.removeSpan(this)
                updated.replace(start, end, hiddenContent)
                tv.text = updated
                if (hiddenContent.getSpans(
                        0,
                        hiddenContent.length,
                        io.noties.markwon.image.AsyncDrawableSpan::class.java
                    ).isNotEmpty()
                ) {
                    io.noties.markwon.image.AsyncDrawableScheduler.schedule(tv)
                }
                tv.requestLayout()
                tv.invalidate()
            }

            override fun updateDrawState(ds: android.text.TextPaint) {
                // Visual styling is rendered by SpoilerPillSpan
            }
        }

        private fun trimBoundaryWhitespace(
            sb: android.text.SpannableStringBuilder
        ): android.text.SpannableStringBuilder {
            var start = 0
            var end = sb.length
            while (start < end && isTrimWhitespace(sb[start])) {
                start++
            }
            while (end > start && isTrimWhitespace(sb[end - 1])) {
                end--
            }
            return if (start > 0 || end < sb.length) {
                android.text.SpannableStringBuilder(sb, start, end)
            } else {
                sb
            }
        }

        private fun isTrimWhitespace(c: Char): Boolean {
            return c == '\n' || c == '\r' || c == ' ' || c == '\t'
        }

        private fun applySpoilerSpans(spannable: Spannable, regex: Pattern = RE) {
            val text = spannable.toString()
            val matcher = regex.matcher(text)
            while (matcher.find()) {
                val spoilerSpan = RedditSpoilerSpan()
                val clickableSpan: ClickableSpan = object : ClickableSpan() {
                    override fun onClick(widget: View) {
                        spoilerSpan.setRevealed(true)
                        if (widget is TextView && widget.text is Spannable) {
                            (widget.text as Spannable).removeSpan(this)
                        }
                        widget.postInvalidateOnAnimation()
                    }

                    override fun updateDrawState(ds: TextPaint) {}
                }
                val s = matcher.start()
                val e = matcher.end()
                spannable.setSpan(spoilerSpan, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                spannable.setSpan(clickableSpan, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

                // Calculate opening syntax length: ~! (2) or ~!{Label} (2 + label.length + 2)
                val openerEnd = if (matcher.groupCount() >= 1 && matcher.group(1) != null) {
                    matcher.end(1) + 1
                } else {
                    s + 2
                }

                // Hide opening syntax (~!, ||, or ~!{Label})
                spannable.setSpan(
                    HideSpoilerSyntaxSpan(),
                    s,
                    openerEnd.coerceAtMost(e),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                // Hide closing syntax (!~ or ||)
                spannable.setSpan(
                    HideSpoilerSyntaxSpan(),
                    (e - 2).coerceAtLeast(s),
                    e,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
    }
}
