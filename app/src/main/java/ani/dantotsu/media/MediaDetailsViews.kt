package ani.dantotsu.media

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PorterDuff
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.constraintlayout.utils.widget.ImageFilterView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.anime.mpv.DantotsuPlayerView
import ani.dantotsu.ui.tv.keepFocusOnCurrentPage
import com.flaviofaria.kenburnsview.KenBurnsView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.RelativeCornerSize
import com.google.android.material.shape.ShapeAppearanceModel
import ani.dantotsu.ui.adaptive.ScreenLayout
import ani.dantotsu.ui.adaptive.screenLayout
import ani.dantotsu.ui.components.BottomNavBar

/**
 * The media details screen's view tree, built in code. Property names match the former view
 * binding so [MediaDetailsActivity] and the comments fragment read the same as before.
 */
class MediaDetailsViews(private val context: Context) {
    private val density = context.resources.displayMetrics.density
    private val landscape =
        context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    private val bannerHeight get() = dp(if (landscape) 288 else 384)
    private fun dp(value: Int) = (value * density).toInt()
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun font(res: Int) = ResourcesCompat.getFont(context, res)
    private fun themeColor(attr: Int) = context.getThemeColor(attr)

    private fun borderless(view: View) {
        val out = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
        view.setBackgroundResource(out.resourceId)
    }

    private fun selectable(view: View) {
        val out = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, out, true)
        view.setBackgroundResource(out.resourceId)
    }

    private fun tinted(color: Int) = ColorStateList.valueOf(color)

    private fun roundCard(size: Int, bg: Int) = CardView(context).apply {
        setCardBackgroundColor(bg)
        radius = 16 * density
        translationZ = 7 * density
    }

    // ----- banner / collapsing header -----
    val mediaBanner = KenBurnsView(context).apply {
        id = R.id.mediaBanner
        scaleType = ImageView.ScaleType.CENTER_CROP
    }
    val mediaBannerNoKen = ImageView(context).apply {
        id = R.id.mediaBannerNoKen
        scaleType = ImageView.ScaleType.CENTER_CROP
    }
    val mediaTrailerWebView = WebView(context).apply {
        id = R.id.mediaTrailerWebView
        visibility = View.GONE
    }

    val mediaTrailerPlayPause = ImageButton(context).apply {
        id = R.id.mediaTrailerPlayPause
        borderless(this)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(R.drawable.ic_round_pause_24)
        imageTintList = tinted(Color.WHITE)
        contentDescription = context.getString(R.string.play)
    }
    val mediaTrailerMute = ImageButton(context).apply {
        id = R.id.mediaTrailerMute
        borderless(this)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(R.drawable.ic_round_volume_off_24)
        imageTintList = tinted(Color.WHITE)
        contentDescription = context.getString(R.string.more_options)
    }
    val mediaTrailerControls = CardView(context).apply {
        id = R.id.mediaTrailerControls
        translationZ = 8 * density
        visibility = View.GONE
        setCardBackgroundColor(Color.parseColor("#99000000"))
        radius = 18 * density
        cardElevation = 0f
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(6), 0)
                addView(mediaTrailerPlayPause, LinearLayout.LayoutParams(dp(32), dp(32)))
                addView(mediaTrailerMute, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(2) })
            },
            FrameLayout.LayoutParams(wrap, match)
        )
    }

    val compactPlayerView = DantotsuPlayerView(context).apply { id = R.id.compactPlayerView }
    val compactPlayerClose = CardView(context).apply {
        id = R.id.compactPlayerClose
        setCardBackgroundColor(Color.parseColor("#99000000"))
        radius = 16 * density
        cardElevation = 0f
        addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_round_close_24)
                imageTintList = tinted(Color.WHITE)
            },
            FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
        )
    }
    val compactPlayerContainer = FrameLayout(context).apply {
        id = R.id.compactPlayerContainer
        setBackgroundColor(Color.BLACK)
        visibility = View.GONE
        addView(compactPlayerView, FrameLayout.LayoutParams(match, dp(220)))
        addView(
            compactPlayerClose,
            FrameLayout.LayoutParams(dp(32), dp(32), Gravity.END or Gravity.TOP).apply {
                topMargin = dp(8)
                marginEnd = dp(12)
            }
        )
    }

    val mediaTitleCollapse = TextView(context).apply {
        id = R.id.mediaTitleCollapse
        ellipsize = TextUtils.TruncateAt.END
        isFocusable = true
        isFocusableInTouchMode = true
        typeface = font(R.font.poppins_bold)
        maxLines = 4
        setHorizontallyScrolling(false)
        text = context.getString(R.string.slogan)
        setTextColor(themeColor(com.google.android.material.R.attr.colorOnBackground))
        // M3 Expressive: the title in emphasized type, a size up and slightly tighter.
        textSize = if (ani.dantotsu.ui.theme.Expressive.enabled) 19f else 16f
        if (ani.dantotsu.ui.theme.Expressive.enabled) letterSpacing = -0.01f
        ViewCompat.setTransitionName(this, "mediaTitle")
    }
    val mediaStatus = TextView(context).apply {
        id = R.id.mediaStatus
        alpha = 0.66f
        ellipsize = TextUtils.TruncateAt.MARQUEE
        marqueeRepeatLimit = -1
        typeface = font(R.font.poppins_bold)
        setPadding(0, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 4f, context.resources.displayMetrics).toInt(), 0, 0)
        isSingleLine = true
        text = context.getString(R.string.status)
        setTextColor(themeColor(androidx.appcompat.R.attr.colorPrimary))
        textSize = 14f
    }
    val mediaTitleCollapseContainer = LinearLayout(context).apply {
        id = R.id.mediaTitleCollapseContainer
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), 0, dp(16), 0)
        addView(mediaTitleCollapse, LinearLayout.LayoutParams(match, wrap))
        addView(mediaStatus, LinearLayout.LayoutParams(wrap, wrap))
    }
    val mediaAddToList = MaterialButton(
        context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
    ).apply {
        id = R.id.mediaAddToList
        ellipsize = TextUtils.TruncateAt.MARQUEE
        typeface = font(R.font.poppins_bold)
        insetTop = 0
        insetBottom = 0
        marqueeRepeatLimit = -1
        setPadding(dp(8), dp(8), dp(8), dp(8))
        isSingleLine = true
        text = context.getString(R.string.add_list)
        isAllCaps = true
        setTextColor(themeColor(com.google.android.material.R.attr.colorSecondary))
        textSize = 14f
        cornerRadius = dp(16)
        strokeColor = tinted(context.getColor(R.color.bg_opp))
        if (ani.dantotsu.ui.theme.Expressive.enabled) {
            // M3 Expressive: a full pill with a drop-down mark, as the list status opens the editor.
            cornerRadius = dp(24)
            setIconResource(R.drawable.ic_round_arrow_drop_down_24)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
            iconTint = tinted(themeColor(com.google.android.material.R.attr.colorSecondary))
            iconPadding = dp(4)
        }
    }
    val mediaCollapseContainer = LinearLayout(context).apply {
        id = R.id.mediaCollapseContainer
        orientation = LinearLayout.VERTICAL
        addView(
            mediaTitleCollapseContainer,
            LinearLayout.LayoutParams(match, match).apply {
                marginStart = dp(140)
                marginEnd = dp(16)
                bottomMargin = if (landscape) 0 else dp(16)
            }
        )
        addView(
            mediaAddToList,
            LinearLayout.LayoutParams(match, dp(48)).apply {
                gravity = Gravity.BOTTOM
                if (landscape) {
                    topMargin = dp(8)
                } else {
                    marginStart = dp(32)
                    marginEnd = dp(32)
                }
            }
        )
    }

    private fun collapsingParams(width: Int, height: Int, mode: Int? = null, gravity: Int? = null) =
        CollapsingToolbarLayout.LayoutParams(width, height).apply {
            mode?.let { collapseMode = it }
            gravity?.let { this.gravity = it }
        }

    val mediaCollapsing = CollapsingToolbarLayout(context).apply {
        id = R.id.mediaCollapsing
        fitsSystemWindows = false
        setContentScrimColor(themeColor(android.R.attr.colorBackground))
        addView(
            mediaBanner,
            collapsingParams(match, bannerHeight, CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PARALLAX)
        )
        addView(
            mediaBannerNoKen,
            collapsingParams(match, bannerHeight, CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PARALLAX)
        )
        addView(
            mediaTrailerWebView,
            collapsingParams(match, bannerHeight, CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PARALLAX)
        )
        addView(
            ImageView(context).apply {
                isClickable = false
                scaleType = ImageView.ScaleType.FIT_XY
                setImageResource(R.drawable.linear_gradient_bg)
            },
            collapsingParams(match, match)
        )
        addView(
            ImageView(context).apply {
                alpha = 0.66f
                isClickable = false
                scaleY = -1f
                scaleType = ImageView.ScaleType.FIT_XY
                setImageResource(R.drawable.linear_gradient_bg)
            },
            collapsingParams(match, dp(48))
        )
        addView(
            mediaTrailerControls,
            collapsingParams(wrap, dp(36), gravity = Gravity.END or Gravity.BOTTOM).apply {
                marginEnd = dp(16)
                bottomMargin = dp(64)
            }
        )
        addView(
            compactPlayerContainer,
            collapsingParams(match, wrap, CollapsingToolbarLayout.LayoutParams.COLLAPSE_MODE_PIN)
        )
        addView(mediaCollapseContainer, collapsingParams(match, wrap, gravity = Gravity.BOTTOM))
    }

    // ----- title row -----
    val mediaTitle = TextView(context).apply {
        id = R.id.mediaTitle
        if (!landscape) setBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
        ellipsize = TextUtils.TruncateAt.MARQUEE
        isFocusable = true
        isFocusableInTouchMode = true
        typeface = font(R.font.poppins_bold)
        gravity = Gravity.CENTER_VERTICAL
        marqueeRepeatLimit = -1
        setPadding(dp(if (landscape) 32 else 64), 0, dp(64), 0)
        setHorizontallyScrolling(true)
        isSingleLine = true
        text = context.getString(R.string.slogan)
        textSize = 16f
        ViewCompat.setTransitionName(this, "mediaTitle")
    }
    val mediaTotal = TextView(context).apply {
        id = R.id.mediaTotal
        ellipsize = TextUtils.TruncateAt.END
        typeface = font(R.font.poppins_family)
        setLineSpacing(-8 * context.resources.displayMetrics.scaledDensity, 1f)
        marqueeRepeatLimit = -1
        maxLines = 2
        setTextColor(themeColor(com.google.android.material.R.attr.colorOnBackground))
        textSize = 16f
    }
    val mediaMapping = ImageView(context).apply {
        id = R.id.mediaMapping
        setPadding(dp(4), dp(4), dp(4), dp(4))
        visibility = View.GONE
        setImageResource(R.drawable.ic_round_search_sources_24)
        imageTintList = tinted(context.getColor(R.color.bg_opp))
        imageTintMode = PorterDuff.Mode.SRC_ATOP
    }
    val mediaFav = ImageView(context).apply {
        id = R.id.mediaFav
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setImageResource(R.drawable.ic_round_favorite_border_24)
        imageTintList = tinted(context.getColor(R.color.bg_opp))
        imageTintMode = PorterDuff.Mode.SRC_ATOP
    }
    val mediaNotify = ImageView(context).apply {
        id = R.id.mediaNotify
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setImageResource(R.drawable.ic_round_share_24)
        imageTintList = tinted(context.getColor(R.color.bg_opp))
        imageTintMode = PorterDuff.Mode.SRC_ATOP
    }
    val mediaAccessContainer = LinearLayout(context).apply {
        id = R.id.mediaAccessContainer
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(dp(32), 0, dp(32), 0)
        addView(mediaTotal, LinearLayout.LayoutParams(0, wrap, 1f))
        // the landscape layout has no mapping button; it stays detached so its click wiring still works
        if (!landscape) addView(mediaMapping, LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) })
        if (ani.dantotsu.ui.theme.Expressive.enabled) {
            // M3 Expressive: favourite and share as one connected tonal button group.
            val fill = themeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh)
            mediaFav.background = ani.dantotsu.ui.components.GroupSegmentDrawable(fill, dp(24).toFloat(), dp(6).toFloat(), first = true)
            mediaNotify.background = ani.dantotsu.ui.components.GroupSegmentDrawable(fill, dp(24).toFloat(), dp(6).toFloat(), last = true)
            mediaFav.setPadding(dp(12), dp(12), dp(12), dp(12))
            mediaNotify.setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(mediaFav, LinearLayout.LayoutParams(dp(56), dp(48)).apply { setMargins(dp(8), dp(8), dp(2), dp(8)) })
            addView(mediaNotify, LinearLayout.LayoutParams(dp(56), dp(48)))
        } else {
            addView(mediaFav, LinearLayout.LayoutParams(dp(48), dp(48)).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) })
            addView(mediaNotify, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = -dp(8) })
        }
    }
    val mediaTitleContainer = FrameLayout(context).apply {
        id = R.id.mediaTitleContainer
        foregroundGravity = Gravity.CENTER
        minimumHeight = dp(64)
        addView(mediaTitle, FrameLayout.LayoutParams(match, match, Gravity.CENTER_VERTICAL))
        addView(mediaAccessContainer, FrameLayout.LayoutParams(match, dp(60), Gravity.END))
    }

    val mediaAppBar = AppBarLayout(context).apply {
        id = R.id.mediaAppBar
        setBackgroundColor(themeColor(android.R.attr.colorBackground))
        translationZ = 5 * density
        addView(
            mediaCollapsing,
            AppBarLayout.LayoutParams(match, wrap).apply {
                scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                    AppBarLayout.LayoutParams.SCROLL_FLAG_EXIT_UNTIL_COLLAPSED or
                    AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
            }
        )
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(mediaTitleContainer, LinearLayout.LayoutParams(match, wrap).apply { gravity = Gravity.CENTER })
            },
            AppBarLayout.LayoutParams(match, wrap)
        )
    }

    // ----- pager -----
    val mediaViewPager = ViewPager2(context).apply {
        keepFocusOnCurrentPage()
        id = R.id.mediaViewPager
        isNestedScrollingEnabled = !landscape
    }
    val mediaViewPagerContainer = LinearLayout(context).apply {
        id = R.id.mediaViewPagerContainer
        orientation = LinearLayout.VERTICAL
        addView(mediaViewPager, LinearLayout.LayoutParams(match, match))
    }

    // ----- comment input + bottom bar -----
    val commentReplyTo = TextView(context).apply {
        id = R.id.commentReplyTo
        ellipsize = TextUtils.TruncateAt.END
        typeface = font(R.font.poppins_semi_bold)
        isSingleLine = true
        text = "Replying to "
        setTextColor(themeColor(com.google.android.material.R.attr.colorOnBackground))
        textSize = 14f
    }
    val commentReplyToCancel = ImageView(context).apply {
        id = R.id.commentReplyToCancel
        selectable(this)
        setImageResource(R.drawable.ic_round_close_24)
        imageTintList = tinted(themeColor(com.google.android.material.R.attr.colorOnBackground))
    }
    val commentReplyToContainer = LinearLayout(context).apply {
        id = R.id.commentReplyToContainer
        orientation = LinearLayout.HORIZONTAL
        visibility = View.GONE
        addView(
            commentReplyTo,
            LinearLayout.LayoutParams(0, wrap, 1f).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = dp(16)
                marginEnd = dp(16)
            }
        )
        addView(
            commentReplyToCancel,
            LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginEnd = dp(16)
            }
        )
    }

    val commentUserAvatar = ShapeableImageView(context).apply {
        id = R.id.commentUserAvatar
        scaleType = ImageView.ScaleType.CENTER
        shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCorners(CornerFamily.ROUNDED, 0f).setAllCornerSizes(RelativeCornerSize(0.5f))
            .build()
        setImageResource(R.drawable.ic_round_add_circle_24)
    }
    val commentInput = EditText(context).apply {
        id = R.id.commentInput
        setAutofillHints("The One Piece is real")
        setBackgroundResource(R.drawable.card_outline)
        typeface = font(R.font.poppins_semi_bold)
        hint = "Add a comment..."
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        filters = arrayOf(android.text.InputFilter.LengthFilter(300))
        maxLines = 8
        setPadding(dp(8), dp(8), dp(36), dp(8))
        textSize = 12f
    }
    private fun commentIcon(id: Int, icon: Int, size: Int, alpha: Float = 1f) = ImageButton(context).apply {
        this.id = id
        borderless(this)
        setImageResource(icon)
        imageTintList = tinted(themeColor(com.google.android.material.R.attr.colorOnBackground))
        this.alpha = alpha
        visibility = View.GONE
        setPadding(dp(2), dp(2), dp(2), dp(2))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }
    val commentAttachMedia = commentIcon(R.id.commentAttachMedia, R.drawable.format_image_24, 28, 0.5f).apply {
        (layoutParams as LinearLayout.LayoutParams).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; marginEnd = dp(4) }
    }
    val commentGif = commentIcon(R.id.commentGif, R.drawable.ic_round_gif_24, 28, 0.5f).apply {
        (layoutParams as LinearLayout.LayoutParams).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; marginEnd = dp(4) }
    }
    val commentSpoiler = commentIcon(R.id.commentSpoiler, R.drawable.ic_round_remove_red_eye_24, 24, 0.5f).apply {
        setPadding(0, 0, 0, 0)
        (layoutParams as LinearLayout.LayoutParams).apply { gravity = Gravity.CENTER; marginEnd = dp(8) }
    }
    val commentLabel = ImageButton(context).apply {
        id = R.id.commentLabel
        setBackgroundResource(R.drawable.ic_label_off_24)
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { gravity = Gravity.CENTER; marginEnd = dp(8) }
    }
    val commentSend = ImageButton(context).apply {
        id = R.id.commentSend
        setBackgroundResource(R.drawable.ic_round_send_24)
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { gravity = Gravity.CENTER; marginEnd = dp(12) }
    }
    val commentInputLayout = LinearLayout(context).apply {
        id = R.id.commentInputLayout
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(themeColor(android.R.attr.colorBackground))
        setPadding(0, dp(8), 0, dp(8))
        addView(commentUserAvatar, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(12) })
        addView(
            commentInput,
            LinearLayout.LayoutParams(0, wrap, 1f).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        )
        if (landscape) {
            // old layout-land: GIF first, then a smaller attach button
            addView(commentGif)
            addView(commentAttachMedia, LinearLayout.LayoutParams(dp(24), dp(24)).apply { gravity = Gravity.CENTER; marginEnd = dp(8) })
        } else {
            addView(commentAttachMedia)
            addView(commentGif)
        }
        addView(commentSpoiler)
        addView(commentLabel)
        addView(commentSend)
    }
    val commentMessageContainer = LinearLayout(context).apply {
        id = R.id.commentMessageContainer
        orientation = LinearLayout.VERTICAL
        if (landscape) setBackgroundColor(context.getColor(R.color.nav_bg)) else background = null
        addView(
            commentReplyToContainer,
            LinearLayout.LayoutParams(match, wrap).apply {
                topMargin = dp(10)
                bottomMargin = dp(10)
            }
        )
        addView(commentInputLayout, LinearLayout.LayoutParams(match, wrap))
    }

    val mediaBottomBar = BottomNavBar(context).apply {
        id = R.id.mediaBottomBar
        setPadding(0, 0, 0, 0)
        textAppearance = R.style.NavBarText
        if (landscape) {
            setBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
            isVerticalBar = true
        } else {
            setBackgroundColor(Color.TRANSPARENT)
            indicatorAppearance = BottomNavBar.IndicatorAppearance.ROUND
            indicatorLocation = BottomNavBar.IndicatorLocation.TOP
        }
        animationInterpolator = AnimationUtils.loadInterpolator(context, R.anim.over_shoot)
        tabColorSelected = themeColor(androidx.appcompat.R.attr.colorPrimary)
    }
    val mediaBottomBarContainer = LinearLayout(context).apply {
        id = R.id.mediaBottomBarContainer
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
        if (!landscape) {
            addView(
                commentMessageContainer,
                LinearLayout.LayoutParams(match, wrap).apply { gravity = Gravity.BOTTOM or Gravity.END }
            )
        }
        addView(
            mediaBottomBar,
            if (landscape) {
                LinearLayout.LayoutParams(wrap, match)
            } else {
                LinearLayout.LayoutParams(match, dp(64)).apply { gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP }
            }
        )
    }

    // ----- floating buttons -----
    val mediaHomeImage = ImageFilterView(context).apply {
        id = R.id.mediaHomeImage
        setImageResource(R.drawable.ic_round_home_24)
    }
    val mediaHome = roundCard(32, context.getColor(R.color.nav_bg)).apply {
        id = R.id.mediaHome
        addView(mediaHomeImage, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
    }
    val incognitoImage = ImageFilterView(context).apply {
        id = R.id.incognitoImage
        setImageResource(R.drawable.ic_incognito_24)
        imageTintList = tinted(context.getColor(if (landscape) R.color.incognito else R.color.bg))
    }
    val incognito = roundCard(32, context.getColor(if (landscape) R.color.nav_bg else R.color.bg_opp)).apply {
        id = R.id.incognito
        visibility = View.GONE
        addView(incognitoImage, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
    }
    val mediaCloseImage = ImageFilterView(context).apply {
        id = R.id.mediaCloseImage
        setImageResource(R.drawable.ic_round_close_24)
    }
    val mediaClose = roundCard(32, if (landscape) themeColor(android.R.attr.colorBackground) else context.getColor(R.color.nav_bg)).apply {
        id = R.id.mediaClose
        addView(mediaCloseImage, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
    }
    val mediaCoverImage = ShapeableImageView(context).apply {
        id = R.id.mediaCoverImage
        scaleType = ImageView.ScaleType.CENTER_CROP
        shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCorners(CornerFamily.ROUNDED, dp(16).toFloat()).build()
        ViewCompat.setTransitionName(this, "mediaCover")
    }
    val mediaCover = CardView(context).apply {
        id = R.id.mediaCover
        translationZ = 5 * density
        radius = 16 * density
        cardElevation = 16 * density
        addView(mediaCoverImage, FrameLayout.LayoutParams(dp(108), dp(160)))
    }
    val fragmentExtensionsContainer = FrameLayout(context).apply {
        id = R.id.fragmentExtensionsContainer
        setPadding(0, dp(16), 0, 0)
        visibility = View.GONE
    }

    private val coordinator = CoordinatorLayout(context).apply {
        fitsSystemWindows = false
        layoutParams = ViewGroup.LayoutParams(match, match)
        addView(mediaAppBar, CoordinatorLayout.LayoutParams(match, wrap))
        addView(
            mediaViewPagerContainer,
            CoordinatorLayout.LayoutParams(match, match).apply { behavior = AppBarLayout.ScrollingViewBehavior() }
        )
        if (landscape) {
            addView(
                commentMessageContainer,
                CoordinatorLayout.LayoutParams(match, wrap).apply { gravity = Gravity.BOTTOM or Gravity.END }
            )
        } else {
            addView(
                mediaBottomBarContainer,
                CoordinatorLayout.LayoutParams(match, wrap).apply { gravity = Gravity.CENTER or Gravity.BOTTOM }
            )
        }
        addView(
            mediaHome,
            CoordinatorLayout.LayoutParams(dp(32), dp(32)).apply {
                gravity = Gravity.START
                setMargins(dp(16), dp(16), dp(16), dp(16))
            }
        )
        addView(
            incognito,
            CoordinatorLayout.LayoutParams(dp(32), dp(32)).apply {
                gravity = Gravity.START
                topMargin = dp(16)
                marginStart = dp(56)
            }
        )
        addView(
            mediaClose,
            CoordinatorLayout.LayoutParams(dp(32), dp(32)).apply {
                gravity = Gravity.END
                setMargins(dp(16), dp(16), dp(16), dp(16))
            }
        )
        addView(
            mediaCover,
            CoordinatorLayout.LayoutParams(wrap, wrap).apply {
                gravity = Gravity.START or Gravity.TOP
                anchorId = R.id.mediaTitleCollapseContainer
                anchorGravity = Gravity.BOTTOM
            }
        )
        addView(fragmentExtensionsContainer, CoordinatorLayout.LayoutParams(match, match))
    }

    /** TVs and tablets: the header, tabs and pages laid out for a wide screen and the remote. */
    internal val big: MediaDetailsBigLayout? = context.screenLayout().takeIf { it.isBigScreen }
        ?.let { MediaDetailsBigLayout(context, this, it == ScreenLayout.TV) }
    val bigScreen get() = big != null

    /** Portrait: the coordinator alone. Landscape: the coordinator with the tab bar docked to its side. */
    val root: ViewGroup = if (big != null) {
        big.build()
    } else if (landscape) {
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(match, match)
            addView(coordinator, LinearLayout.LayoutParams(match, match, 1f))
            addView(mediaBottomBarContainer, LinearLayout.LayoutParams(wrap, match))
        }
    } else {
        coordinator
    }
}
