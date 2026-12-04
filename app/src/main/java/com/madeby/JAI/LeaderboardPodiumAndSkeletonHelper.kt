package com.madeby.JAI

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView

/**
 * Loading skeleton shimmer & top-3 podium builder extracted from [LeaderboardPanelBuilder].
 */
internal class LeaderboardPodiumAndSkeletonHelper(
    private val host: MainActivity,
    private val createAvatarView: (LeaderboardEntry?, Int, Int) -> View,
    private val formatStatusLabel: (LeaderboardEntry) -> String,
    private val onEntryClick: (LeaderboardEntry) -> Unit
) {

    private var skeletonShimmerAnimator: ValueAnimator? = null
    private val shimmerViews = mutableListOf<View>()

    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun tintedColor(color: Int, alpha: Int): Int = UiStyleUtils.tintedColor(color, alpha)

    fun cancelSkeletonAnimation() {
        skeletonShimmerAnimator?.cancel()
        skeletonShimmerAnimator = null
        shimmerViews.clear()
    }

    fun buildLeaderboardSkeleton(target: ViewGroup) {
        cancelSkeletonAnimation()

        val contentScroll = NestedScrollView(host).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val scrollContent = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(48))
        }

        val podiumSkeleton = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(14), 0, dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        fun createShimmerBlock(widthDp: Int, heightDp: Int, cornerDp: Float): View {
            return View(host).apply {
                layoutParams = LinearLayout.LayoutParams(
                    if (widthDp > 0) dp(widthDp) else LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(heightDp)
                )
                background = GradientDrawable().apply {
                    cornerRadius = dp(cornerDp.toInt()).toFloat()
                    setColor(tintedColor(host.themeCoordinator.textColor, 25))
                }
                shimmerViews.add(this)
            }
        }

        fun buildPodiumCardSkeleton(rank: Int, minHeightDp: Int, avatarSizeDp: Int): View {
            val isCenter = (rank == 1)
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = GradientDrawable().apply {
                    cornerRadii = floatArrayOf(
                        dp(24).toFloat(), dp(24).toFloat(),
                        dp(24).toFloat(), dp(24).toFloat(),
                        0f, 0f, 0f, 0f
                    )
                    if (isCenter) {
                        setColor(if (host.themeCoordinator.isDarkMode()) Color.argb(40, 245, 158, 11) else Color.argb(25, 245, 158, 11))
                        setStroke(dp(1), Color.argb(80, 245, 158, 11))
                    } else {
                        setColor(if (host.themeCoordinator.isDarkMode()) Color.argb(20, 255, 255, 255) else Color.argb(30, 203, 213, 225))
                        setStroke(dp(1), if (host.themeCoordinator.isDarkMode()) Color.argb(35, 255, 255, 255) else Color.argb(60, 203, 213, 225))
                    }
                }
                setPadding(dp(8), dp(14), dp(8), dp(16))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (isCenter) {
                        setMargins(dp(6), 0, dp(6), 0)
                    }
                }
                minimumHeight = dp(minHeightDp)
            }

            if (isCenter) {
                val crownPlaceholder = ImageView(host).apply {
                    setImageResource(R.drawable.ic_crown)
                    setColorFilter(Color.parseColor("#F59E0B"))
                    alpha = 0.45f
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        setMargins(0, 0, 0, dp(4))
                    }
                }
                card.addView(crownPlaceholder)
            }

            val avatarSkeleton = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(avatarSizeDp), dp(avatarSizeDp)).apply {
                    setMargins(0, 0, 0, dp(8))
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(tintedColor(host.themeCoordinator.textColor, 30))
                }
                shimmerViews.add(this)
            }
            card.addView(avatarSkeleton)

            val nameBar = createShimmerBlock(if (isCenter) 64 else 50, 11, 6f).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 0, dp(6))
            }
            card.addView(nameBar)

            val timeBar = createShimmerBlock(if (isCenter) 48 else 38, 14, 7f)
            card.addView(timeBar)

            return card
        }

        podiumSkeleton.addView(buildPodiumCardSkeleton(2, 165, 48))
        podiumSkeleton.addView(buildPodiumCardSkeleton(1, 205, 56))
        podiumSkeleton.addView(buildPodiumCardSkeleton(3, 155, 48))
        scrollContent.addView(podiumSkeleton)

        val listHeader = TextView(host).apply {
            text = "TOP RANKS"
            textSize = 11f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            alpha = 0.6f
            setPadding(dp(4), dp(14), 0, dp(8))
        }
        scrollContent.addView(listHeader)

        for (i in 4..6) {
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = host.themeCoordinator.createCardBackground(14f)
                setPadding(dp(12), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(8))
                }
            }

            val rankText = TextView(host).apply {
                text = "#$i"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(host.themeCoordinator.textColor)
                alpha = 0.35f
                layoutParams = LinearLayout.LayoutParams(dp(28), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            row.addView(rankText)

            val rowAvatar = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    setMargins(0, 0, dp(10), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(tintedColor(host.themeCoordinator.textColor, 30))
                }
                shimmerViews.add(this)
            }
            row.addView(rowAvatar)

            val textCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val rowNameBar = createShimmerBlock(95, 12, 6f).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 0, dp(4))
            }
            val rowSubBar = createShimmerBlock(60, 10, 5f)
            textCol.addView(rowNameBar)
            textCol.addView(rowSubBar)
            row.addView(textCol)

            val rowTimeBar = createShimmerBlock(44, 16, 8f)
            row.addView(rowTimeBar)

            scrollContent.addView(row)
        }

        contentScroll.addView(scrollContent)
        target.addView(contentScroll)

        skeletonShimmerAnimator = ValueAnimator.ofFloat(0.35f, 0.95f).apply {
            duration = 900
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val alphaVal = anim.animatedValue as Float
                for (v in shimmerViews) {
                    v.alpha = alphaVal
                }
            }
            start()
        }
    }

    fun buildPodiumView(entries: List<LeaderboardEntry>, shouldAnimate: Boolean): LinearLayout {
        val podiumContainer = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(8), 0, dp(12))
            }
        }

        val top1 = entries.find { it.rank == 1 }
        val top2 = entries.find { it.rank == 2 }
        val top3 = entries.find { it.rank == 3 }

        val p2 = buildPodiumPedestal(top2, 2, Color.parseColor("#94A3B8"), dp(152)).apply {
            if (shouldAnimate) {
                translationY = dp(45).toFloat()
                alpha = 0f
                animate().translationY(0f).alpha(1f).setDuration(360).setInterpolator(DecelerateInterpolator()).start()
            }
        }
        podiumContainer.addView(p2)

        val p1 = buildPodiumPedestal(top1, 1, Color.parseColor("#F59E0B"), dp(174)).apply {
            if (shouldAnimate) {
                translationY = -dp(45).toFloat()
                scaleX = 0.88f
                scaleY = 0.88f
                alpha = 0f
                animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(460).setStartDelay(80).setInterpolator(OvershootInterpolator(1.6f)).start()
            }
        }
        podiumContainer.addView(p1)

        val p3 = buildPodiumPedestal(top3, 3, Color.parseColor("#D97706"), dp(140)).apply {
            if (shouldAnimate) {
                translationY = dp(45).toFloat()
                alpha = 0f
                animate().translationY(0f).alpha(1f).setDuration(360).setStartDelay(45).setInterpolator(DecelerateInterpolator()).start()
            }
        }
        podiumContainer.addView(p3)

        return podiumContainer
    }

    private fun buildPodiumPedestal(entry: LeaderboardEntry?, rank: Int, accentColor: Int, minHeightPx: Int): View {
        val isCurrent = entry != null && LeaderboardManager.isCurrentUser(entry, host)
        val displaySecs = entry?.totalSeconds ?: 0

        val pedestal = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                val bgCol = if (host.themeCoordinator.isDarkMode()) {
                    Color.parseColor("#14161F")
                } else {
                    Color.parseColor("#FFFFFF")
                }
                setColor(bgCol)
                setStroke(
                    dp(if (rank == 1 || isCurrent) 2 else 1),
                    if (isCurrent) host.themeCoordinator.primaryColor else Color.argb(120, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                )
            }
            setPadding(dp(6), dp(10), dp(6), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, minHeightPx, 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
            if (entry != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onEntryClick(entry) }
            }
        }

        if (rank == 1) {
            val crown = ImageView(host).apply {
                setImageResource(R.drawable.ic_crown)
                setColorFilter(Color.parseColor("#F59E0B"))
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = dp(2)
                }
                post {
                    animate()
                        .scaleX(1.12f)
                        .scaleY(1.12f)
                        .setDuration(1200)
                        .setInterpolator(AccelerateDecelerateInterpolator())
                        .withEndAction {
                            animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(1200)
                                .setInterpolator(AccelerateDecelerateInterpolator())
                                .start()
                        }
                        .start()
                }
            }
            pedestal.addView(crown)
        } else {
            val topSpacer = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(10))
            }
            pedestal.addView(topSpacer)
        }

        val avatarSize = if (rank == 1) dp(54) else dp(48)
        val avatarFrame = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize).apply {
                setMargins(0, dp(1), 0, dp(3))
            }
        }

        val avatarView = createAvatarView(entry, avatarSize, if (entry != null) accentColor else Color.DKGRAY)
        avatarFrame.addView(avatarView)

        val rankPill = TextView(host).apply {
            text = "#$rank"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(accentColor)
            }
            setPadding(dp(6), dp(1), dp(6), dp(1))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        }
        avatarFrame.addView(rankPill)
        pedestal.addView(avatarFrame)

        val nameText = TextView(host).apply {
            text = if (entry != null) {
                if (isCurrent) "You" else entry.userName
            } else "Open Spot"
            textSize = 11.5f
            isSingleLine = true
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (isCurrent) host.themeCoordinator.primaryColor else host.themeCoordinator.textColor)
            alpha = if (entry != null) 1f else 0.5f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, dp(2), 0, dp(1))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        pedestal.addView(nameText)

        val timeText = TextView(host).apply {
            text = if (entry != null) LeaderboardManager.formatDuration(displaySecs) else "--"
            textSize = 13.5f
            isSingleLine = true
            maxLines = 1
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(if (entry != null) accentColor else host.themeCoordinator.textColor)
            alpha = if (entry != null) 1f else 0.4f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(2))
            }
        }
        pedestal.addView(timeText)

        if (entry != null) {
            val statusChip = TextView(host).apply {
                text = formatStatusLabel(entry)
                textSize = 9.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (entry.isStudying) Color.parseColor("#10B981") else host.themeCoordinator.textColor)
                alpha = if (entry.isStudying) 1.0f else 0.65f
                background = host.themeCoordinator.createGlassChip(
                    if (entry.isStudying) Color.argb(30, 16, 185, 129)
                    else tintedColor(host.themeCoordinator.textColor, 20),
                    8f
                )
                setPadding(dp(6), dp(2), dp(6), dp(2))
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            pedestal.addView(statusChip)
        }

        return pedestal
    }
}
