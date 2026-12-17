package ani.dantotsu.media.manga.mangareader

import android.view.ContextThemeWrapper
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.SpinnerNoSwipe
import ani.dantotsu.getThemeColor
import ani.dantotsu.others.OutlineTextView
import com.alexvasilkov.gestures.views.GestureFrameLayout
import com.google.android.material.card.MaterialCardView
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider

/**
 * The manga reader's view tree, built in code. Property names match the former view binding so
 * the activity reads the same as before.
 */
class MangaReaderViews(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).toInt()
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun font(res: Int) = ResourcesCompat.getFont(context, res)
    private fun themeColor(attr: Int) = context.getThemeColor(attr)

    private fun borderlessBackground(view: View) {
        val out = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
        view.setBackgroundResource(out.resourceId)
    }

    private fun iconButton(iconRes: Int, tint: Int? = Color.WHITE, size: Int = 48, fit: Boolean = false) = ImageButton(context).apply {
        setImageResource(iconRes)
        scaleType = if (fit) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER
        borderlessBackground(this)
        tint?.let { imageTintList = ColorStateList.valueOf(it) }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    private fun gradient(res: Int, flip: Boolean = false, rotation: Float = 0f) = ImageView(context).apply {
        setImageResource(res)
        scaleType = ImageView.ScaleType.FIT_XY
        if (flip) scaleY = -1f
        this.rotation = rotation
        layoutParams = FrameLayout.LayoutParams(match, match)
    }

    private fun swipeLabel() = TextView(context).apply {
        typeface = font(R.font.poppins_bold)
        text = context.getString(R.string.app_name)
        setTextColor(themeColor(com.google.android.material.R.attr.colorOnSurface))
        textSize = 16f
        layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        }
    }

    private fun swipeCard(label: TextView, gravity: Int) = MaterialCardView(context).apply {
        setCardBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
        radius = 16 * density
        setContentPadding(dp(8), dp(8), dp(8), dp(8))
        strokeColor = themeColor(com.google.android.material.R.attr.colorSecondary)
        strokeWidth = dp(2)
        layoutParams = FrameLayout.LayoutParams(wrap, wrap, gravity)
        addView(label)
    }

    val mangaReaderPager = ViewPager2(context).apply {
        orientation = ViewPager2.ORIENTATION_VERTICAL
        layoutParams = FrameLayout.LayoutParams(match, match)
    }
    val mangaReaderRecycler = RecyclerView(context).apply {
        clipToPadding = false
        layoutParams = FrameLayout.LayoutParams(match, match)
    }
    val mangaReaderRecyclerContainer = GestureFrameLayout(context).apply {
        controller.settings.apply {
            doubleTapZoom = 1.5f
            maxZoom = 6f
            isRestrictRotation = true
            isRotationEnabled = true
        }
        layoutParams = FrameLayout.LayoutParams(match, match)
        addView(mangaReaderRecycler)
    }
    val mangaReaderWebGpuContainer = FrameLayout(context).apply {
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(match, match)
    }
    val mangaReaderSwipy = Swipy(context).apply {
        layoutParams = FrameLayout.LayoutParams(match, match)
        addView(mangaReaderPager)
        addView(mangaReaderRecyclerContainer)
        addView(mangaReaderWebGpuContainer)
    }

    val BottomSwipeText = swipeLabel()
    val BottomSwipeContainer = FrameLayout(context).apply {
        alpha = 0f
        layoutParams = FrameLayout.LayoutParams(match, dp(192), Gravity.BOTTOM)
        addView(gradient(R.drawable.linear_gradient_black))
        addView(swipeCard(BottomSwipeText, Gravity.CENTER_HORIZONTAL))
    }
    val TopSwipeText = swipeLabel()
    val TopSwipeContainer = FrameLayout(context).apply {
        alpha = 0f
        layoutParams = FrameLayout.LayoutParams(match, dp(192))
        addView(gradient(R.drawable.linear_gradient_black, rotation = 180f))
        addView(swipeCard(TopSwipeText, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }
    val RightSwipeText = swipeLabel()
    val RightSwipeContainer = FrameLayout(context).apply {
        alpha = 0f
        layoutParams = FrameLayout.LayoutParams(dp(192), match, Gravity.RIGHT)
        addView(gradient(R.drawable.linear_gradient_black_horizontal, rotation = 180f))
        addView(swipeCard(RightSwipeText, Gravity.CENTER))
    }
    val LeftSwipeText = swipeLabel()
    val LeftSwipeContainer = FrameLayout(context).apply {
        alpha = 0f
        layoutParams = FrameLayout.LayoutParams(dp(192), match)
        addView(gradient(R.drawable.linear_gradient_black_horizontal))
        addView(swipeCard(LeftSwipeText, Gravity.CENTER))
    }

    val mangaReaderBack = iconButton(R.drawable.ic_round_arrow_back_ios_new_24)
    val mangaReaderChapterSelect = SpinnerNoSwipe(context).apply {
        setBackgroundResource(R.drawable.spinner_icon_manga)
        backgroundTintList = ColorStateList.valueOf(Color.WHITE)
        backgroundTintMode = android.graphics.PorterDuff.Mode.SRC_ATOP
        setPopupBackgroundResource(R.drawable.round_corner)
        layoutParams = LinearLayout.LayoutParams(match, dp(48)).apply { bottomMargin = -dp(10) }
    }
    val mangaReaderTitle = TextView(context).apply {
        ellipsize = TextUtils.TruncateAt.END
        typeface = font(R.font.poppins)
        maxLines = 1
        setShadowLayer(1f, 1f, 1f, Color.BLACK)
        setTextColor(context.getColor(R.color.bg_white))
        textSize = 12f
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { marginEnd = dp(48) }
    }
    val mangaReaderDownload = iconButton(R.drawable.ic_download_24, tint = null).apply {
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(wrap, dp(48))
    }
    val mangaReaderTranslate = iconButton(R.drawable.ic_round_translate_24, fit = true)
    val mangaReaderSettings = iconButton(R.drawable.ic_round_settings_24, fit = true)
    val mangaReaderSource = TextView(context).apply {
        typeface = font(R.font.poppins_bold)
        textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        setTextColor(Color.WHITE)
        textSize = 12f
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = -dp(8)
            marginEnd = dp(16)
        }
    }

    val mangaReaderTopLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipToPadding = false
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = FrameLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(32) }
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                addView(mangaReaderBack)
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(mangaReaderChapterSelect)
                        addView(mangaReaderTitle)
                    },
                    LinearLayout.LayoutParams(0, wrap, 1f)
                )
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        addView(mangaReaderDownload)
                        addView(mangaReaderTranslate)
                        addView(mangaReaderSettings)
                    },
                    LinearLayout.LayoutParams(wrap, wrap)
                )
            },
            LinearLayout.LayoutParams(match, wrap)
        )
        addView(mangaReaderSource)
    }
    val mangaReaderTopCont = FrameLayout(context).apply {
        addView(gradient(R.drawable.linear_gradient_black, flip = true))
        addView(gradient(R.drawable.linear_gradient_black, flip = true))
        addView(mangaReaderTopLayout)
    }

    val mangaReaderSlider = Slider(ContextThemeWrapper(context, R.style.ThemeOverlay_Dantotsu_ReaderSlider)).apply {
        stepSize = 1f
        valueFrom = 1f
        valueTo = 100f
        // the default value is 0, below valueFrom; a reader whose pages never load would crash on layout
        value = 1f
        labelBehavior = LabelFormatter.LABEL_FLOATING
        thumbRadius = dp(8)
        trackHeight = dp(2)
        tickActiveTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        tickInactiveTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        trackActiveTintList = ColorStateList.valueOf(themeColor(androidx.appcompat.R.attr.colorPrimary))
        trackInactiveTintList = ColorStateList.valueOf(context.getColor(R.color.grey_60))
        layoutParams = FrameLayout.LayoutParams(match, match, Gravity.CENTER).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        }
    }
    val mangaReaderSliderContainer = FrameLayout(context).apply {
        layoutParams = FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(dp(16), dp(16), dp(16), dp(16)) }
        addView(gradient(R.drawable.rounded_top_nav))
        addView(mangaReaderSlider)
    }

    private fun chapterButton(iconRes: Int) = iconButton(iconRes).apply {
        scaleX = 1.5f
        scaleY = 1.5f
    }

    private fun chapterLabel(end: Boolean) = TextView(context).apply {
        ellipsize = TextUtils.TruncateAt.END
        typeface = font(R.font.poppins_bold)
        maxLines = 1
        isElegantTextHeight = true
        setTextColor(Color.WHITE)
        if (end) textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        layoutParams = LinearLayout.LayoutParams(match, wrap)
    }

    private fun labelColumn(label: TextView) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(0, match, 1f).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) }
        addView(label)
    }

    val mangaReaderPreviousChapter = chapterButton(R.drawable.ic_round_skip_previous_24)
    val mangaReaderPrevChap = chapterLabel(false)
    val mangaReaderNextChap = chapterLabel(true)
    val mangaReaderNextChapter = chapterButton(R.drawable.ic_round_skip_next_24)

    val mangaReaderBottomLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        layoutParams = FrameLayout.LayoutParams(match, match).apply {
            topMargin = dp(24)
            bottomMargin = dp(8)
        }
        addView(mangaReaderPreviousChapter)
        addView(labelColumn(mangaReaderPrevChap))
        addView(labelColumn(mangaReaderNextChap))
        addView(mangaReaderNextChapter)
    }
    val mangaReaderBottomCont = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = -dp(48) }
        addView(gradient(R.drawable.linear_gradient_black))
        addView(gradient(R.drawable.linear_gradient_black))
        addView(mangaReaderBottomLayout)
    }

    val mangaReaderCont = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(match, match)
        addView(mangaReaderTopCont, LinearLayout.LayoutParams(match, wrap))
        addView(
            FrameLayout(context).apply { addView(mangaReaderSliderContainer) },
            LinearLayout.LayoutParams(match, 0, 1f).apply {
                topMargin = -dp(24)
                bottomMargin = -dp(24)
            }
        )
        addView(mangaReaderBottomCont)
    }

    val mangaReaderPageNumber = OutlineTextView(context).apply {
        typeface = font(R.font.poppins_bold)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        textAlignment = View.TEXT_ALIGNMENT_CENTER
        setTextColor(Color.WHITE)
        setOutline(Color.parseColor("#A9000000"), 1f)
        layoutParams = FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM or Gravity.CENTER)
    }

    private fun autoScrollButton(iconRes: Int) = ImageButton(context).apply {
        setImageResource(iconRes)
        borderlessBackground(this)
        imageTintList = ColorStateList.valueOf(themeColor(androidx.appcompat.R.attr.colorPrimary))
        layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
    }

    val autoScrollSpeedUp = autoScrollButton(R.drawable.ic_add)
    val autoScrollPlayPause = autoScrollButton(R.drawable.ic_round_play_arrow_24).apply {
        (layoutParams as LinearLayout.LayoutParams).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        }
    }
    val autoScrollSpeedDown = autoScrollButton(R.drawable.ic_minus)
    val mangaReaderAutoScrollPlayBar = MaterialCardView(context).apply {
        radius = 24 * density
        cardElevation = 6 * density
        setCardBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
        strokeColor = themeColor(com.google.android.material.R.attr.colorSecondary)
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

    val mangaReaderEInkOverlay = View(context).apply {
        setBackgroundColor(Color.BLACK)
        alpha = 0f
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(match, match)
    }

    val root = FrameLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(match, match)
        addView(mangaReaderSwipy)
        addView(BottomSwipeContainer)
        addView(TopSwipeContainer)
        addView(RightSwipeContainer)
        addView(LeftSwipeContainer)
        addView(mangaReaderCont)
        addView(mangaReaderPageNumber)
        addView(mangaReaderAutoScrollPlayBar)
        addView(mangaReaderEInkOverlay)
    }
}
