package ani.dantotsu.media.novel.novelreader

import androidx.cardview.widget.CardView
import android.view.ContextThemeWrapper
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.FragmentContainerView
import ani.dantotsu.R
import ani.dantotsu.SpinnerNoSwipe
import ani.dantotsu.getThemeColor
import com.google.android.material.card.MaterialCardView
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider

/**
 * The novel reader's overlay controls, built in code. Property names match the former view
 * binding so the activity reads the same as before.
 */
class NovelReaderViews(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun font(res: Int) = ResourcesCompat.getFont(context, res)

    private fun iconButton(
        iconRes: Int,
        width: Int = 48,
        height: Int = 48,
        tint: Int? = Color.WHITE,
        transparentBg: Boolean = true,
        fit: Boolean = false,
    ) = ImageButton(context).apply {
        setImageResource(iconRes)
        scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER
        if (transparentBg) {
            val out = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
            setBackgroundResource(out.resourceId)
        }
        tint?.let { imageTintList = ColorStateList.valueOf(it) }
        layoutParams = LinearLayout.LayoutParams(dp(width), dp(height))
    }

    private fun gradient(flip: Boolean) = ImageView(context).apply {
        setImageResource(R.drawable.linear_gradient_black)
        scaleType = ImageView.ScaleType.FIT_XY
        if (flip) scaleY = -1f
        layoutParams = FrameLayout.LayoutParams(match, match)
    }

    val novelReaderFragmentContainer = FragmentContainerView(context).apply {
        id = R.id.novelReaderFragmentContainer
    }

    val novelReaderBack = iconButton(R.drawable.ic_round_arrow_back_ios_new_24)
    val novelReaderChapterSelect = SpinnerNoSwipe(context).apply {
        setBackgroundResource(R.drawable.spinner_icon_manga)
        backgroundTintList = ColorStateList.valueOf(Color.WHITE)
        backgroundTintMode = android.graphics.PorterDuff.Mode.SRC_ATOP
        setPopupBackgroundResource(R.drawable.round_corner)
        layoutParams = LinearLayout.LayoutParams(match, dp(48)).apply { bottomMargin = -dp(10) }
    }
    val novelReaderTitle = TextView(context).apply {
        ellipsize = android.text.TextUtils.TruncateAt.END
        typeface = font(R.font.poppins)
        maxLines = 1
        setTextColor(context.getColor(R.color.bg_white))
        textSize = 12f
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { marginEnd = dp(48) }
    }
    val novelReaderDownload = iconButton(R.drawable.ic_download_24, tint = null).apply {
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(wrap, dp(48))
    }
    val novelReaderTts = iconButton(R.drawable.ic_round_volume_up_24, fit = true)
    val novelReaderAutoScroll = iconButton(R.drawable.ic_round_swipe_vertical_24, fit = true)
    val novelReaderSettings = iconButton(R.drawable.ic_round_settings_24, fit = true)
    val novelReaderSource = TextView(context).apply {
        typeface = font(R.font.poppins_bold)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        setTextColor(Color.WHITE)
        textSize = 12f
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = -dp(8)
            marginEnd = dp(16)
        }
    }

    val novelReaderTopLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipToPadding = false
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = FrameLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(32) }
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                addView(novelReaderBack)
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(novelReaderChapterSelect)
                        addView(novelReaderTitle)
                    },
                    LinearLayout.LayoutParams(0, wrap, 1f)
                )
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(novelReaderDownload)
                        addView(novelReaderTts)
                        addView(novelReaderAutoScroll)
                        addView(novelReaderSettings)
                    },
                    LinearLayout.LayoutParams(wrap, wrap)
                )
            },
            LinearLayout.LayoutParams(match, wrap)
        )
        addView(novelReaderSource)
    }

    val novelReaderTopCont = FrameLayout(context).apply {
        addView(gradient(true))
        addView(gradient(true))
        addView(novelReaderTopLayout)
    }

    val novelReaderTtsPrev = iconButton(R.drawable.ic_round_skip_previous_24, 36, 36)
    val novelReaderTtsPlayPause = iconButton(R.drawable.ic_round_play_arrow_24, 44, 44)
    val novelReaderTtsNext = iconButton(R.drawable.ic_round_skip_next_24, 36, 36)
    val novelReaderTtsSpeed = TextView(context).apply {
        typeface = font(R.font.poppins_bold)
        text = "1.0x"
        setTextColor(Color.WHITE)
        textSize = 13f
        layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        }
    }
    val novelReaderTtsStop = iconButton(R.drawable.ic_round_close_24, 36, 36, Color.parseColor("#FF5252"))

    val novelReaderTtsCard = CardView(context).apply {
        setCardBackgroundColor(Color.parseColor("#E618181B"))
        radius = 24 * density
        cardElevation = 8 * density
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = dp(90) }
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(12), dp(6))
                addView(novelReaderTtsPrev)
                addView(novelReaderTtsPlayPause)
                addView(novelReaderTtsNext)
                addView(novelReaderTtsSpeed)
                addView(novelReaderTtsStop)
            }
        )
    }

    val novelReaderPageNumber = TextView(context).apply {
        typeface = font(R.font.poppins_bold)
        setTextColor(Color.WHITE)
        textSize = 12f
        layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply { gravity = Gravity.CENTER_HORIZONTAL }
    }
    val novelReaderSlider = Slider(ContextThemeWrapper(context, R.style.ThemeOverlay_Dantotsu_ReaderSlider)).apply {
        valueFrom = 0f
        valueTo = 1f
        labelBehavior = LabelFormatter.LABEL_FLOATING
        thumbRadius = dp(8)
        trackHeight = dp(2)
        tickActiveTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        tickInactiveTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        trackActiveTintList = ColorStateList.valueOf(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
        trackInactiveTintList = ColorStateList.valueOf(context.getColor(R.color.grey_60))
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        }
    }
    val novelReaderSliderContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.rounded_top_nav)
        setPadding(0, dp(6), 0, dp(2))
        layoutParams = FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(dp(16), dp(16), dp(16), dp(16)) }
        addView(novelReaderPageNumber)
        addView(novelReaderSlider)
    }

    private fun chapterButton(iconRes: Int) = iconButton(iconRes).apply {
        scaleX = 1.5f
        scaleY = 1.5f
    }

    private fun chapterLabel(end: Boolean) = TextView(context).apply {
        ellipsize = android.text.TextUtils.TruncateAt.END
        typeface = font(R.font.poppins_bold)
        maxLines = 1
        isElegantTextHeight = true
        setTextColor(Color.WHITE)
        if (end) textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        layoutParams = LinearLayout.LayoutParams(match, wrap)
    }

    val novelReaderPreviousChapter = chapterButton(R.drawable.ic_round_skip_previous_24)
    val novelReaderPrevChap = chapterLabel(false)
    val novelReaderNextChap = chapterLabel(true)
    val novelReaderNextChapter = chapterButton(R.drawable.ic_round_skip_next_24)

    private fun labelColumn(label: TextView) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(0, match, 1f).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) }
        addView(label)
    }

    val novelReaderBottomLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = FrameLayout.LayoutParams(match, match).apply {
            topMargin = dp(24)
            bottomMargin = dp(8)
        }
        addView(novelReaderPreviousChapter)
        addView(labelColumn(novelReaderPrevChap))
        addView(labelColumn(novelReaderNextChap))
        addView(novelReaderNextChapter)
    }

    val novelReaderBottomCont = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = -dp(48) }
        addView(gradient(false))
        addView(gradient(false))
        addView(novelReaderBottomLayout)
    }

    val novelReaderCont = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        addView(novelReaderTopCont, LinearLayout.LayoutParams(match, wrap))
        addView(
            FrameLayout(context).apply {
                addView(novelReaderTtsCard)
                addView(novelReaderSliderContainer)
            },
            LinearLayout.LayoutParams(match, 0, 1f).apply {
                topMargin = -dp(24)
                bottomMargin = -dp(24)
            }
        )
        addView(novelReaderBottomCont)
    }

    val progress = ProgressBar(context).apply {
        layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER)
    }

    val autoScrollSpeedUp = autoScrollButton(R.drawable.ic_add)
    val autoScrollPlayPause = autoScrollButton(R.drawable.ic_round_play_arrow_24).apply {
        (layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        }
    }
    val autoScrollSpeedDown = autoScrollButton(R.drawable.ic_minus)

    private fun autoScrollButton(iconRes: Int) = ImageButton(context).apply {
        setImageResource(iconRes)
        val out = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
        setBackgroundResource(out.resourceId)
        imageTintList = ColorStateList.valueOf(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
    }

    val novelReaderAutoScrollPlayBar = MaterialCardView(context).apply {
        radius = 24 * density
        cardElevation = 6 * density
        setCardBackgroundColor(context.getThemeColor(com.google.android.material.R.attr.colorSurface))
        strokeColor = context.getThemeColor(com.google.android.material.R.attr.colorSecondary)
        strokeWidth = dp(1)
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER_VERTICAL or Gravity.END)
            .apply { marginEnd = dp(16) }
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(8), dp(8), dp(8))
                addView(autoScrollSpeedUp)
                addView(autoScrollPlayPause)
                addView(autoScrollSpeedDown)
            }
        )
    }

    val root = FrameLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(match, match)
        addView(novelReaderFragmentContainer, FrameLayout.LayoutParams(match, match))
        addView(novelReaderCont, FrameLayout.LayoutParams(match, match))
        addView(progress)
        addView(novelReaderAutoScrollPlayBar)
    }
}
