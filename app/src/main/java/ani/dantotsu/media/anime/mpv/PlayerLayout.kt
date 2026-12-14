package ani.dantotsu.media.anime.mpv

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PorterDuff
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import ani.dantotsu.R
import ani.dantotsu.SpinnerNoSwipe
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.anime.CustomCastButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider

/**
 * Builds the mpv player's view tree in code. The child ids are the ones declared in `ids.xml`
 * (`exo_*`), so the player and its activity look views up exactly as they did before.
 */
private class PlayerLayoutScope(val context: Context) {
    val density = context.resources.displayMetrics.density
    val match = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    fun dp(value: Int) = (value * density).toInt()
    fun font(res: Int) = ResourcesCompat.getFont(context, res)
    fun themeColor(attr: Int) = context.getThemeColor(attr)

    fun borderless(view: View) {
        val out = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
        view.setBackgroundResource(out.resourceId)
    }

    fun iconButton(
        id: Int,
        icon: Int,
        tint: Int? = Color.WHITE,
        size: Int = 48,
        visible: Boolean = true,
    ) = ImageButton(context).apply {
        this.id = id
        setImageResource(icon)
        scaleType = ImageView.ScaleType.CENTER
        borderless(this)
        tint?.let { imageTintList = ColorStateList.valueOf(it) }
        if (!visible) visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    fun transparentCard(child: View, margin: Int = 0, id: Int = View.NO_ID) = CardView(context).apply {
        if (id != View.NO_ID) this.id = id
        setCardBackgroundColor(Color.TRANSPARENT)
        radius = 16 * density
        cardElevation = 0f
        addView(child)
        layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply { setMargins(margin, margin, margin, margin) }
    }

    fun mediaButton(id: Int, icon: Int) = ImageButton(context).apply {
        this.id = id
        setImageResource(icon)
        scaleType = ImageView.ScaleType.CENTER
        borderless(this)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        scaleX = 1.5f
        scaleY = 1.5f
        layoutParams = FrameLayout.LayoutParams(dp(72), dp(72))
    }

    fun label(
        id: Int = View.NO_ID,
        text: CharSequence? = null,
        size: Float,
        color: Int,
        fontRes: Int? = null,
    ) = TextView(context).apply {
        if (id != View.NO_ID) this.id = id
        text?.let { this.text = it }
        textSize = size
        setTextColor(color)
        fontRes?.let { typeface = font(it) }
        layoutParams = LinearLayout.LayoutParams(wrap, wrap)
    }

    fun spacer(widthDp: Int) = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), match)
    }

    fun overlayContext() = ContextThemeWrapper(context, R.style.ThemeOverlay_Dantotsu_Player)

    fun verticalSliderCard(cardId: Int, sliderId: Int, icon: Int, gravity: Int) = CardView(context).apply {
        id = cardId
        clipChildren = true
        visibility = View.GONE
        setCardBackgroundColor(Color.parseColor("#A9000000"))
        radius = 24 * density
        setContentPadding(dp(4), dp(4), dp(4), dp(4))
        layoutParams = FrameLayout.LayoutParams(wrap, wrap, gravity).apply {
            setMargins(dp(16), dp(16), dp(16), dp(16))
        }
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(dp(32), dp(236))
                addView(
                    Slider(overlayContext()).apply {
                        id = sliderId
                        valueFrom = 0f
                        valueTo = 10f
                        value = 2f
                        rotation = 270f
                        labelBehavior = LabelFormatter.LABEL_GONE
                        thumbElevation = 0f
                        thumbRadius = dp(12)
                        trackHeight = dp(24)
                        trackActiveTintList =
                            ColorStateList.valueOf(themeColor(androidx.appcompat.R.attr.colorPrimary))
                        trackInactiveTintList =
                            ColorStateList.valueOf(themeColor(com.google.android.material.R.attr.colorOnPrimary))
                        layoutParams = LinearLayout.LayoutParams(dp(200), wrap).apply {
                            this.gravity = Gravity.CENTER
                            topMargin = dp(76)
                            bottomMargin = -dp(20)
                        }
                    }
                )
                addView(
                    ImageView(context).apply {
                        setImageResource(icon)
                        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(100) }
                    }
                )
            }
        )
    }
}

/** Fills [parent] with the player surface, gesture areas and overlays, placing [controller] in its slot. */
internal fun buildPlayerSurface(parent: FrameLayout, controller: View) {
    val context = parent.context
    with(PlayerLayoutScope(context)) {
        parent.addView(
            FrameLayout(context).apply {
                id = R.id.exo_content_frame
                addView(View(context).apply {
                    id = R.id.exo_shutter
                    setBackgroundColor(Color.parseColor("#8F000000"))
                }, FrameLayout.LayoutParams(match, match))
                addView(ImageView(context).apply {
                    id = R.id.exo_artwork
                    scaleType = ImageView.ScaleType.FIT_XY
                }, FrameLayout.LayoutParams(match, match))
                addView(TextView(context).apply {
                    id = R.id.exo_error_message
                    setBackgroundColor(context.getColor(R.color.bg))
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    visibility = View.GONE
                }, FrameLayout.LayoutParams(match, match, Gravity.CENTER))
            },
            FrameLayout.LayoutParams(match, match, Gravity.CENTER)
        )
        parent.addView(
            View(context).apply {
                id = R.id.exo_subtitles
                visibility = View.GONE
            },
            FrameLayout.LayoutParams(match, match, Gravity.BOTTOM).apply { bottomMargin = dp(16) }
        )
        parent.addView(
            ani.dantotsu.others.Xubtitle(context).apply {
                id = R.id.customSubtitleView
                visibility = View.GONE
            },
            FrameLayout.LayoutParams(match, wrap, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM)
        )

        val fastCard = { cardId: Int ->
            MaterialCardView(context).apply {
                id = cardId
                alpha = 0f
                setCardBackgroundColor(Color.parseColor("#80000000"))
                radius = 500 * density
                strokeWidth = 0
            }
        }
        val full = ConstraintLayout(context).apply { id = R.id.exo_full_area }
        val parentId = ConstraintLayout.LayoutParams.PARENT_ID
        full.addView(fastCard(R.id.exo_fast_rewind), ConstraintLayout.LayoutParams(dp(1000), dp(1000)).apply {
            bottomToBottom = parentId
            topToTop = parentId
            endToStart = R.id.middle
        })
        full.addView(View(context).apply { id = R.id.middle }, ConstraintLayout.LayoutParams(dp(128), 0).apply {
            topToTop = parentId
            bottomToBottom = parentId
            startToStart = parentId
            endToEnd = parentId
        })
        full.addView(fastCard(R.id.exo_fast_forward), ConstraintLayout.LayoutParams(dp(1000), dp(1000)).apply {
            bottomToBottom = parentId
            topToTop = parentId
            startToEnd = R.id.middle
        })
        parent.addView(full, FrameLayout.LayoutParams(match, match))

        parent.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(View(context).apply { id = R.id.exo_rewind_area }, LinearLayout.LayoutParams(0, match, 1f))
                addView(spacer(128))
                addView(View(context).apply { id = R.id.exo_forward_area }, LinearLayout.LayoutParams(0, match, 1f))
            },
            FrameLayout.LayoutParams(match, match).apply {
                topMargin = dp(64)
                bottomMargin = dp(64)
            }
        )

        val animLabel = { labelId: Int, text: String, drawable: Int ->
            TextView(context).apply {
                id = labelId
                this.text = text
                alpha = 0f
                typeface = font(R.font.poppins_bold)
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setTextColor(Color.WHITE)
                textSize = 16f
                setCompoundDrawablesWithIntrinsicBounds(0, drawable, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, wrap, 1f).apply {
                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                    topMargin = dp(16)
                }
            }
        }
        parent.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(animLabel(R.id.exo_fast_rewind_anim, "-10", R.drawable.anim_rewind))
                addView(spacer(128))
                addView(animLabel(R.id.exo_fast_forward_anim, "10+", R.drawable.anim_skip))
            },
            FrameLayout.LayoutParams(match, match)
        )

        parent.addView(controller, FrameLayout.LayoutParams(match, match))

        parent.addView(
            TextView(context).apply {
                id = R.id.exo_fast_forward_text
                setBackgroundResource(R.drawable.rounded_top_nav)
                typeface = font(R.font.poppins_semi_bold)
                setPadding(dp(9), 0, dp(9), 0)
                setTextColor(context.getColor(R.color.bg_white))
                textSize = 18f
                visibility = View.GONE
                setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_round_fast_forward_24, 0)
                compoundDrawableTintList = ColorStateList.valueOf(context.getColor(R.color.bg_white))
            },
            FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(15)
            }
        )

        val secondary = themeColor(com.google.android.material.R.attr.colorSecondary)
        parent.addView(
            MaterialCardView(context).apply {
                id = R.id.exo_skip_timestamp
                isClickable = true
                isFocusable = true
                visibility = View.GONE
                setCardBackgroundColor(Color.parseColor("#54000000"))
                radius = 16 * density
                rippleColor = ColorStateList.valueOf(Color.parseColor("#54FFFFFF"))
                addView(
                    LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        addView(
                            label(
                                text = context.getString(R.string.skip), size = 14f, color = secondary,
                                fontRes = R.font.poppins_bold
                            ).apply {
                                layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply {
                                    setMargins(dp(4), dp(1), dp(4), 0)
                                }
                            }
                        )
                        addView(
                            label(
                                id = R.id.exo_skip_timestamp_text, text = context.getString(R.string.animations),
                                size = 14f, color = secondary, fontRes = R.font.poppins_bold
                            ).apply {
                                isSingleLine = true
                                // wrap, so the card grows when "Intro" becomes a longer label
                                layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply { topMargin = dp(1) }
                            }
                        )
                        addView(ImageView(context).apply {
                            setImageResource(R.drawable.ic_round_fast_forward_24)
                            imageTintList = ColorStateList.valueOf(secondary)
                            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                                setMargins(dp(4), dp(4), dp(4), dp(4))
                            }
                        })
                    }
                )
            },
            FrameLayout.LayoutParams(wrap, dp(48), Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(16)
                bottomMargin = dp(64)
            }
        )

        parent.addView(
            verticalSliderCard(
                R.id.exo_brightness_cont, R.id.exo_brightness,
                R.drawable.ic_round_brightness_medium_24, Gravity.CENTER_VERTICAL or Gravity.END
            )
        )
        parent.addView(
            verticalSliderCard(
                R.id.exo_volume_cont, R.id.exo_volume,
                R.drawable.ic_round_volume_up_24, Gravity.CENTER_VERTICAL
            )
        )

        parent.addView(
            CircularProgressIndicator(context).apply {
                id = R.id.exo_buffering
                isIndeterminate = true
                indicatorSize = dp(56)
                trackCornerRadius = dp(4)
                trackThickness = dp(4)
                setIndicatorColor(themeColor(com.google.android.material.R.attr.colorSecondary))
            },
            FrameLayout.LayoutParams(dp(72), dp(72), Gravity.CENTER)
        )
        parent.addView(View(context).apply { id = R.id.exo_touch_view }, FrameLayout.LayoutParams(match, match))
    }
}

/** Builds the mpv player's control overlay. */
internal fun buildPlayerControls(context: Context): View {
    with(PlayerLayoutScope(context)) {
        val white = Color.WHITE
        val bgWhite = context.getColor(R.color.bg_white)
        val secondary = themeColor(com.google.android.material.R.attr.colorSecondary)

        // --- bottom bar ---
        val skipCard = MaterialCardView(context).apply {
            id = R.id.exo_skip
            isClickable = true
            isFocusable = true
            setCardBackgroundColor(context.getColor(R.color.nav_bg_inv))
            radius = 16 * density
            rippleColor = ColorStateList.valueOf(Color.parseColor("#54FFFFFF"))
            layoutParams = LinearLayout.LayoutParams(wrap, dp(48))
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    addView(label(text = "+", size = 14f, color = secondary, fontRes = R.font.poppins_bold).apply {
                        layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply {
                            topMargin = dp(1)
                            marginEnd = -dp(2)
                        }
                    })
                    addView(
                        label(
                            id = R.id.exo_skip_time, text = "85", size = 14f, color = secondary,
                            fontRes = R.font.poppins_bold
                        ).apply {
                            setPadding(dp(4), dp(4), dp(4), dp(4))
                            layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply {
                                topMargin = dp(1)
                                marginEnd = -dp(6)
                            }
                        }
                    )
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_round_fast_forward_24)
                        imageTintList = ColorStateList.valueOf(secondary)
                        layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                            setMargins(dp(4), dp(4), dp(4), dp(4))
                        }
                    })
                }
            )
        }

        val chapters = LinearLayout(context).apply {
            id = R.id.exo_chapters
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_chapter_pill)
            isClickable = true
            isFocusable = true
            setPadding(dp(8), 0, dp(8), 0)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(wrap, dp(34)).apply {
                gravity = Gravity.BOTTOM
                marginStart = dp(4)
                bottomMargin = dp(7)
            }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_chapters_bookmarks_24)
                imageTintList = ColorStateList.valueOf(white)
                layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply { marginEnd = dp(5) }
            })
            addView(
                label(
                    id = R.id.exo_chapter_time, size = 12f, color = Color.parseColor("#FFD8BBDF"),
                    fontRes = R.font.poppins_bold
                ).apply { includeFontPadding = false; maxLines = 1 }
            )
            addView(
                label(
                    id = R.id.exo_chapter_bullet, text = " • ", size = 12f,
                    color = Color.parseColor("#CCFFFFFF"), fontRes = R.font.poppins_bold
                ).apply { includeFontPadding = false; maxLines = 1 }
            )
            addView(
                label(
                    id = R.id.exo_chapter_name, size = 12f, color = white,
                    fontRes = R.font.poppins_semi_bold
                ).apply {
                    includeFontPadding = false
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = dp(95)
                    isSingleLine = true
                    visibility = View.GONE
                }
            )
        }

        val cast = CustomCastButton(ContextThemeWrapper(context, R.style.ThemeOverlay_Dantotsu_Player)).apply {
            id = R.id.exo_cast
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(wrap, dp(48))
        }

        val toolRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(match, wrap).apply { marginStart = dp(8) }
            addView(iconButton(R.id.exo_settings, R.drawable.ic_round_video_settings_24))
            addView(iconButton(R.id.exo_source, R.drawable.ic_round_source_24))
            addView(iconButton(R.id.exo_sub, R.drawable.ic_round_subtitles_24, visible = false).apply { scaleX = -1f })
            addView(iconButton(R.id.exo_audio, R.drawable.ic_round_audiotrack_24, visible = false))
            addView(chapters)
            addView(View(context), LinearLayout.LayoutParams(0, match, 1f))
            addView(iconButton(R.id.exo_rotate, R.drawable.ic_round_screen_rotation_alt_24, visible = false))
            addView(cast)
            addView(iconButton(R.id.exo_screenshot, R.drawable.ic_round_screenshot_24))
            addView(iconButton(R.id.exo_pip, R.drawable.ic_round_picture_in_picture_alt_24))
            addView(iconButton(R.id.exo_skip_op_ed, R.drawable.ic_round_play_disabled_24, visible = false))
            addView(iconButton(R.id.exo_screen, R.drawable.ic_round_fullscreen_24))
        }

        val bottomCont = LinearLayout(context).apply {
            id = R.id.exo_bottom_cont
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM)
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(skipCard)
                },
                LinearLayout.LayoutParams(wrap, match).apply {
                    gravity = Gravity.END
                    setMargins(dp(16), dp(16), dp(16), dp(16))
                }
            )
            addView(toolRow)
        }

        // --- centre transport ---
        val rewindCont = transparentCard(
            mediaButton(R.id.exo_fast_rewind_button, R.drawable.ic_round_fast_rewind_24),
            id = R.id.exo_fast_rewind_button_cont
        ).apply {
            visibility = View.GONE
            (layoutParams as LinearLayout.LayoutParams).marginEnd = -dp(32)
        }
        val forwardCont = transparentCard(
            mediaButton(R.id.exo_fast_forward_button, R.drawable.ic_round_fast_forward_24),
            id = R.id.exo_fast_forward_button_cont
        ).apply {
            visibility = View.GONE
            (layoutParams as LinearLayout.LayoutParams).marginStart = -dp(32)
        }
        val playButton = ImageButton(context).apply {
            id = R.id.exo_play
            setImageResource(R.drawable.anim_play_to_pause)
            scaleType = ImageView.ScaleType.FIT_CENTER
            borderless(this)
            imageTintList = ColorStateList.valueOf(white)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = FrameLayout.LayoutParams(dp(72), dp(72))
        }
        val center = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER)
            addView(transparentCard(mediaButton(R.id.exo_prev_ep, R.drawable.ic_round_skip_previous_24)))
            addView(rewindCont)
            addView(transparentCard(playButton, margin = dp(32)))
            addView(forwardCont)
            addView(transparentCard(mediaButton(R.id.exo_next_ep, R.drawable.ic_round_skip_next_24)))
        }

        // --- top bar ---
        val episodeSelect = SpinnerNoSwipe(context).apply {
            id = R.id.exo_ep_sel
            setBackgroundResource(R.drawable.spinner_icon)
            backgroundTintList = ColorStateList.valueOf(white)
            backgroundTintMode = PorterDuff.Mode.SRC_ATOP
            setPopupBackgroundResource(R.drawable.round_corner)
            layoutParams = LinearLayout.LayoutParams(match, dp(48)).apply { bottomMargin = -dp(10) }
        }
        val animeTitle = label(id = R.id.exo_anime_title, size = 12f, color = bgWhite, fontRes = R.font.poppins)
            .apply {
                alpha = 0.75f
                isSingleLine = false
                layoutParams = LinearLayout.LayoutParams(match, wrap).apply { marginEnd = dp(48) }
            }
        val topButtons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply { bottomMargin = -dp(6) }
            addView(iconButton(R.id.exo_together, R.drawable.ic_round_groups_24))
            addView(iconButton(R.id.exo_playback_speed, R.drawable.ic_round_slow_motion_video_24))
            addView(iconButton(R.id.exo_lock, R.drawable.ic_round_lock_open_24, tint = bgWhite))
        }
        val videoInfo = label(id = R.id.exo_video_info, size = 12f, color = bgWhite).apply {
            alpha = 0.75f
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
            layoutParams = LinearLayout.LayoutParams(wrap, wrap).apply {
                gravity = Gravity.END
                marginEnd = dp(16)
            }
        }
        val topCont = LinearLayout(context).apply {
            id = R.id.exo_top_cont
            orientation = LinearLayout.HORIZONTAL
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = FrameLayout.LayoutParams(match, wrap)
            addView(iconButton(R.id.exo_back, R.drawable.ic_round_arrow_back_ios_new_24).apply {
                (layoutParams as LinearLayout.LayoutParams).gravity = Gravity.TOP
            })
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(episodeSelect)
                    addView(animeTitle)
                },
                LinearLayout.LayoutParams(0, wrap, 1f)
            )
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(topButtons)
                    addView(videoInfo)
                },
                LinearLayout.LayoutParams(wrap, wrap)
            )
        }

        val controllerCont = FrameLayout(context).apply {
            id = R.id.exo_controller_cont
            addView(bottomCont)
            addView(center)
            addView(topCont)
        }

        // --- timeline ---
        val position = label(
            id = R.id.exo_position, size = 14f, color = Color.parseColor("#F1F1F1"),
            fontRes = R.font.poppins
        ).apply { includeFontPadding = false }
        val duration = label(
            id = R.id.exo_duration, size = 14f, color = Color.parseColor("#80FFFFFF"),
            fontRes = R.font.poppins
        ).apply {
            includeFontPadding = false
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
        }
        val timelineCont = LinearLayout(context).apply {
            id = R.id.exo_timeline_cont
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
                bottomMargin = dp(36)
            }
            addView(
                LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(position)
                    addView(
                        label(text = " / ", size = 14f, color = Color.parseColor("#80FFFFFF"))
                            .apply { includeFontPadding = false }
                    )
                    addView(duration)
                    addView(
                        label(text = " • ", size = 14f, color = Color.parseColor("#80FFFFFF"))
                            .apply { includeFontPadding = false }
                    )
                    addView(
                        label(
                            id = R.id.exo_time_stamp_text, size = 14f, color = Color.parseColor("#F1F1F1"),
                            fontRes = R.font.poppins
                        ).apply { includeFontPadding = false }
                    )
                },
                LinearLayout.LayoutParams(match, wrap).apply {
                    marginStart = dp(8)
                    marginEnd = dp(8)
                    bottomMargin = -dp(8)
                }
            )
            addView(
                DantotsuTimeBar(context).apply { id = R.id.exo_progress },
                LinearLayout.LayoutParams(match, dp(24))
            )
        }

        val unlock = CardView(context).apply {
            setCardBackgroundColor(Color.parseColor("#A8000000"))
            radius = 16 * density
            cardElevation = 0f
            layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.END).apply {
                topMargin = dp(8)
                marginEnd = dp(8)
            }
            addView(
                iconButton(R.id.exo_unlock, R.drawable.ic_round_lock_24, tint = null, visible = false).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
                }
            )
        }

        return FrameLayout(context).apply {
            id = R.id.exo_controller
            layoutParams = FrameLayout.LayoutParams(match, match)
            addView(View(context).apply {
                id = R.id.exo_black_screen
                setBackgroundColor(Color.parseColor("#A8000000"))
            }, FrameLayout.LayoutParams(match, match))
            addView(View(context).apply {
                id = R.id.exo_timeline_gradient
                setBackgroundResource(R.drawable.linear_gradient_black)
            }, FrameLayout.LayoutParams(match, dp(64), Gravity.BOTTOM))
            addView(
                FrameLayout(context).apply {
                    id = R.id.exo_controller_margin
                    addView(controllerCont, FrameLayout.LayoutParams(match, match))
                    addView(timelineCont)
                    addView(unlock)
                },
                FrameLayout.LayoutParams(match, match)
            )
        }
    }
}
