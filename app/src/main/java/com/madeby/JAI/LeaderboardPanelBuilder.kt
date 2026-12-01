package com.madeby.JAI

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.widget.NestedScrollView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LeaderboardPanelBuilder(private val host: MainActivity) {

    private val density = host.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private var selectedPeriod: LeaderboardPeriod = LeaderboardPeriod.DAILY
    private var isLoading = false
    private var hasLoadedOnce = false
    private var hasPlayedPodiumEntrance = false
    private var currentEntries: List<LeaderboardEntry> = emptyList()
    private var pollJob: kotlinx.coroutines.Job? = null
    private var skeletonShimmerAnimator: android.animation.ValueAnimator? = null
    private val shimmerViews = mutableListOf<View>()

    companion object {
        private var lastManualRefreshTimestamp = 0L
        private const val MANUAL_REFRESH_COOLDOWN_MS = 20_000L
        private var lastPresenceSyncTimestamp = 0L
    }

    private fun formatStatusLabel(entry: LeaderboardEntry): String {
        if (!entry.isStudying) return "Resting"
        val subjectName = entry.currentSubject.trim()
        if (subjectName.isBlank() || subjectName.equals("General", ignoreCase = true)) {
            return "Studying"
        }
        return subjectName
    }

    private var showBackButton: Boolean = true

    fun build(target: android.view.ViewGroup = host.panelContainer, showBackButton: Boolean = true) {
        this.showBackButton = showBackButton
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(16), dp(12), dp(16), 0)
        }

        hasPlayedPodiumEntrance = false
        host.recalculateStreak()
        val cached = LeaderboardManager.getCachedEntries(selectedPeriod)
        if (cached != null && cached.isNotEmpty()) {
            currentEntries = cached
            isLoading = false
        } else {
            currentEntries = emptyList()
            isLoading = true
        }

        renderLeaderboardUI(root)
        target.addView(root)

        root.alpha = 0f
        root.animate()
            .alpha(1f)
            .setDuration(180)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()

        loadLeaderboardData(root, forceRefresh = false, isSilent = (cached != null && cached.isNotEmpty()))
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                pollJob?.cancel()
                pollJob = null
                skeletonShimmerAnimator?.cancel()
                skeletonShimmerAnimator = null
                shimmerViews.clear()
            }
        })
        startLivePolling(root)
    }

    private fun startLivePolling(root: LinearLayout) {
        pollJob?.cancel()
        pollJob = CoroutineScope(Dispatchers.Main).launch {
            while (true) {
                kotlinx.coroutines.delay(90_000L)
                if (!root.isAttachedToWindow) break
                if (!isLoading) {
                    loadLeaderboardData(root, forceRefresh = true, isSilent = true)
                }
            }
        }
    }

    private fun renderLeaderboardUI(root: LinearLayout) {
        val prevScrollY = root.findViewWithTag<NestedScrollView>("leaderboard_scroll_view")?.scrollY ?: 0
        root.removeAllViews()

        // 1. Optional Compact Header (ONLY when opened standalone, not inside Community tab)
        if (showBackButton) {
            val standaloneHeader = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(10))
            }
            val backBtn = ImageView(host).apply {
                setImageResource(android.R.drawable.ic_menu_revert)
                setColorFilter(host.themeCoordinator.textColor)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = host.themeCoordinator.createGlassIconBackground(
                    host.tintedColor(host.themeCoordinator.textColor, 25)
                )
                contentDescription = "Back"
                setOnClickListener {
                    host.navigateToPanel(AppPanel.FOCUS)
                }
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            }
            standaloneHeader.addView(backBtn)
            standaloneHeader.addView(TextView(host).apply {
                text = "Leaderboard"
                textSize = 19f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(host.themeCoordinator.textColor)
                setPadding(dp(12), 0, 0, 0)
            })
            root.addView(standaloneHeader)
        }

        // 2. PERIOD SELECTOR TABS (Today | This Week | This Month)
        val periodContainer = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = host.themeCoordinator.createCardBackground(24f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply {
                setMargins(0, 0, 0, dp(14))
            }
        }

        val periods = listOf(
            LeaderboardPeriod.DAILY to "Today",
            LeaderboardPeriod.WEEKLY to "This Week",
            LeaderboardPeriod.MONTHLY to "This Month"
        )

        periods.forEach { (p, label) ->
            val isSelected = (p == selectedPeriod)
            val tabView = TextView(host).apply {
                text = label
                textSize = 12.5f
                gravity = Gravity.CENTER
                contentDescription = "$label period, Tab"
                typeface = Typeface.create("sans-serif-medium", if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (isSelected) Color.WHITE else host.themeCoordinator.textColor)
                alpha = if (isSelected) 1f else 0.7f
                background = if (isSelected) {
                    GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(host.themeCoordinator.primaryColor)
                    }
                } else null

                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener {
                    if (selectedPeriod != p) {
                        selectedPeriod = p
                        hasPlayedPodiumEntrance = false
                        val tabCached = LeaderboardManager.getCachedEntries(p)
                        if (tabCached != null && tabCached.isNotEmpty()) {
                            currentEntries = tabCached
                            isLoading = false
                            renderLeaderboardUI(root)
                            loadLeaderboardData(root, forceRefresh = false, isSilent = true)
                        } else {
                            currentEntries = emptyList()
                            loadLeaderboardData(root, forceRefresh = false, isSilent = false)
                        }
                    }
                }
            }
            periodContainer.addView(tabView)
        }
        root.addView(periodContainer)

        // 3. SCROLLABLE CONTENT (Wrapped in SwipeRefreshLayout with 10s cooldown guard)
        val scrollWrapper = FrameLayout(host).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        if (isLoading) {
            buildLeaderboardSkeleton(scrollWrapper)
        } else {
            val contentScroll = NestedScrollView(host).apply {
                tag = "leaderboard_scroll_view"
                isFillViewport = true
                isVerticalScrollBarEnabled = true
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }

            val isWallpaperActive = WallpaperManager.getWallpaperType(host) != "NONE"
            val isBrightUnder = WallpaperManager.isBackgroundUnderTimerBright(host)
            val isBrightSurface = (isWallpaperActive && isBrightUnder) || !host.themeCoordinator.isDarkMode()

            val scrollContent = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(48))
            }

            // Optional: Show paused participation banner if user has opted out
            if (!LeaderboardManager.isParticipating(host)) {
                val pausedCard = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(16).toFloat()
                        setColor(Color.argb(30, 239, 68, 68))
                        setStroke(dp(1), Color.argb(90, 239, 68, 68))
                    }
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, dp(12)) }
                }
                val pauseIcon = ImageView(host).apply {
                    setImageResource(R.drawable.ic_pause)
                    setColorFilter(Color.parseColor("#EF4444"))
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                        setMargins(0, 0, dp(10), 0)
                    }
                }
                val pauseTextCol = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                pauseTextCol.addView(TextView(host).apply {
                    text = "Leaderboard Participation Paused"
                    setTextColor(Color.parseColor("#EF4444"))
                    textSize = 13.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                })
                pauseTextCol.addView(TextView(host).apply {
                    text = "Your study hours are not being shared to global rankings."
                    setTextColor(host.themeCoordinator.textColor)
                    alpha = 0.7f
                    textSize = 11.5f
                    setPadding(0, 2, 0, 0)
                })
                val resumeBtn = TextView(host).apply {
                    text = "Resume"
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(Color.parseColor("#10B981"))
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        LeaderboardManager.setParticipating(host, true)
                        AppToast.show(host, "Leaderboard participation enabled")
                        CoroutineScope(Dispatchers.IO).launch {
                            val todayKeyFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                            val realSecs = LeaderboardManager.getRealTimerFocusSecondsForDate(host, todayKeyFmt).toInt()
                            val sp = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            val isStudying = (sp.getString("timerState", "IDLE") == "STUDYING")
                            val curSub = SubjectTagManager.getSelectedSubject(host)
                            LeaderboardManager.overrideLeaderboardDailyTotal(
                                host,
                                realSecs,
                                isStudying = isStudying,
                                subject = curSub.name,
                                color = curSub.colorHex
                            )
                            withContext(Dispatchers.Main) {
                                loadLeaderboardData(root, forceRefresh = true)
                            }
                        }
                    }
                }
                pausedCard.addView(pauseIcon)
                pausedCard.addView(pauseTextCol)
                pausedCard.addView(resumeBtn)
                scrollContent.addView(pausedCard)
            }

            // A. Top 3 Podium
            val podiumView = buildPodiumView(currentEntries)
            scrollContent.addView(podiumView)

            // B. Rankings List (Ranks 4-50)
            val listHeader = TextView(host).apply {
                text = "TOP RANKS"
                textSize = 11f
                letterSpacing = 0.08f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isBrightSurface) 0xFF334155.toInt() else host.themeCoordinator.primaryColor)
                setPadding(dp(4), dp(16), 0, dp(8))
            }
            scrollContent.addView(listHeader)

            val remainingRanks = currentEntries.filter { it.rank > 3 }
            if (remainingRanks.isEmpty() && currentEntries.size <= 3) {
                if (currentEntries.isEmpty()) {
                    val emptyBox = LinearLayout(host).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        background = host.themeCoordinator.createCardBackground(18f)
                        setPadding(dp(20), dp(24), dp(20), dp(24))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, dp(8), 0, dp(8)) }
                    }
                    val emptyIcon = ImageView(host).apply {
                        setImageResource(R.drawable.ic_trophy_placeholder)
                        setColorFilter(host.tintedColor(host.themeCoordinator.textColor, 120))
                        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                            setMargins(0, 0, 0, dp(10))
                        }
                    }
                    emptyBox.addView(emptyIcon)

                    val emptyTitle = TextView(host).apply {
                        text = "No Sessions Yet"
                        gravity = Gravity.CENTER
                        textSize = 16f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(host.themeCoordinator.textColor)
                    }
                    val emptySubtitle = TextView(host).apply {
                        text = "Start a focus timer to claim the #1 spot on the leaderboard!"
                        textSize = 12f
                        alpha = 0.7f
                        gravity = Gravity.CENTER
                        setTextColor(host.themeCoordinator.textColor)
                        setPadding(0, dp(6), 0, 0)
                    }
                    emptyBox.addView(emptyTitle)
                    emptyBox.addView(emptySubtitle)
                    scrollContent.addView(emptyBox)
                }
            } else {
                remainingRanks.forEach { entry ->
                    scrollContent.addView(buildRankRow(entry))
                }
            }

            contentScroll.addView(scrollContent)
            scrollWrapper.addView(contentScroll)
            if (prevScrollY > 0) {
                contentScroll.post {
                    contentScroll.scrollTo(0, prevScrollY)
                }
            }
        }

        val swipeRefreshLayout = SwipeRefreshLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setColorSchemeColors(host.themeCoordinator.primaryColor)
            setProgressBackgroundColorSchemeColor(if (host.themeCoordinator.isDarkMode()) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt())
            setOnChildScrollUpCallback { _, _ ->
                val activeScroll = (scrollWrapper.getChildAt(0) as? View)
                activeScroll?.canScrollVertically(-1) == true
            }
            setOnRefreshListener {
                val now = System.currentTimeMillis()
                val elapsed = now - lastManualRefreshTimestamp
                if (elapsed < MANUAL_REFRESH_COOLDOWN_MS) {
                    // Dummy refreshing: spin for 700ms so user gets tactile visual feedback, zero server hit
                    CoroutineScope(Dispatchers.Main).launch {
                        kotlinx.coroutines.delay(700L)
                        isRefreshing = false
                    }
                } else {
                    lastManualRefreshTimestamp = now
                    loadLeaderboardData(root, forceRefresh = true, isSilent = true) {
                        isRefreshing = false
                    }
                }
            }
        }
        swipeRefreshLayout.addView(scrollWrapper)
        root.addView(swipeRefreshLayout)

        // 4. STICKY BOTTOM BAR (Personal User Card or Guest CTA)
        val bottomBar = buildBottomBar()
        root.addView(bottomBar)
        FontStyleManager.applyRecursively(root)
    }

    private fun loadLeaderboardData(
        root: LinearLayout,
        forceRefresh: Boolean,
        isSilent: Boolean = false,
        onComplete: (() -> Unit)? = null
    ) {
        if (!isSilent && currentEntries.isEmpty()) {
            isLoading = true
            renderLeaderboardUI(root)
        }

        CoroutineScope(Dispatchers.Main).launch {
            val result = withContext(Dispatchers.IO) {
                val nowMs = System.currentTimeMillis()
                val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                val fetchResult = LeaderboardManager.fetchLeaderboard(host, selectedPeriod, forceRefresh)
                val currentUserId = AuthManager.getUserId(host)?.trim()

                var todayRealSecs = LeaderboardManager.getRealTimerFocusSecondsForDate(host, todayStr).toInt()
                if (selectedPeriod == LeaderboardPeriod.DAILY && fetchResult.isSuccess && !currentUserId.isNullOrBlank()) {
                    val remoteSelf = fetchResult.getOrNull()?.firstOrNull { it.userId == currentUserId }
                    if (remoteSelf != null && remoteSelf.totalSeconds > todayRealSecs) {
                        LeaderboardManager.reconcileRemoteAdminBonus(host, todayStr, remoteSelf.totalSeconds)
                        todayRealSecs = LeaderboardManager.getRealTimerFocusSecondsForDate(host, todayStr).toInt()
                    }
                }

                if (todayRealSecs > 0 && AuthManager.isLoggedIn(host) && LeaderboardManager.isParticipating(host) && (nowMs - lastPresenceSyncTimestamp >= 60_000L)) {
                    lastPresenceSyncTimestamp = nowMs
                    val sp = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                    val tState = sp.getString("timerState", "IDLE") ?: "IDLE"
                    val isStudying = (tState == "STUDYING")
                    val curSub = SubjectTagManager.getSelectedSubject(host)
                    LeaderboardManager.updateStudyPresence(
                        host,
                        isStudying = isStudying,
                        subject = curSub.name,
                        color = curSub.colorHex
                    )
                }
                fetchResult
            }
            if (host.isFinishing || host.isDestroyed || !root.isAttachedToWindow) {
                onComplete?.invoke()
                return@launch
            }

            skeletonShimmerAnimator?.cancel()
            skeletonShimmerAnimator = null
            shimmerViews.clear()

            val wasLoading = isLoading
            isLoading = false
            hasLoadedOnce = true
            if (result.isSuccess) {
                val newEntries = result.getOrDefault(emptyList())
                if (newEntries != currentEntries || wasLoading) {
                    currentEntries = newEntries
                    renderLeaderboardUI(root)
                }
            } else if (!isSilent) {
                AppToast.show(host, "Could not refresh leaderboard. Check internet connection.")
                if (wasLoading) {
                    renderLeaderboardUI(root)
                }
            }
            onComplete?.invoke()
        }
    }

    private fun buildLeaderboardSkeleton(target: android.view.ViewGroup) {
        skeletonShimmerAnimator?.cancel()
        shimmerViews.clear()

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

        // 1. Top 3 Podium Skeleton Cards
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
                    setColor(host.tintedColor(host.themeCoordinator.textColor, 25))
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

            // Avatar skeleton circle
            val avatarSkeleton = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(avatarSizeDp), dp(avatarSizeDp)).apply {
                    setMargins(0, 0, 0, dp(8))
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(host.tintedColor(host.themeCoordinator.textColor, 30))
                }
                shimmerViews.add(this)
            }
            card.addView(avatarSkeleton)

            // Name bar placeholder
            val nameBar = createShimmerBlock(if (isCenter) 64 else 50, 11, 6f).apply {
                (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 0, dp(6))
            }
            card.addView(nameBar)

            // Time bar placeholder
            val timeBar = createShimmerBlock(if (isCenter) 48 else 38, 14, 7f)
            card.addView(timeBar)

            return card
        }

        podiumSkeleton.addView(buildPodiumCardSkeleton(2, 165, 48))
        podiumSkeleton.addView(buildPodiumCardSkeleton(1, 205, 56))
        podiumSkeleton.addView(buildPodiumCardSkeleton(3, 155, 48))
        scrollContent.addView(podiumSkeleton)

        // 2. List Header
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

        // 3. List Row Skeletons (3 rows)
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

            // Rank text placeholder
            val rankText = TextView(host).apply {
                text = "#$i"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(host.themeCoordinator.textColor)
                alpha = 0.35f
                layoutParams = LinearLayout.LayoutParams(dp(28), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            row.addView(rankText)

            // Avatar skeleton
            val rowAvatar = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    setMargins(0, 0, dp(10), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(host.tintedColor(host.themeCoordinator.textColor, 30))
                }
                shimmerViews.add(this)
            }
            row.addView(rowAvatar)

            // User Info Column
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

            // Duration Pill
            val rowTimeBar = createShimmerBlock(44, 16, 8f)
            row.addView(rowTimeBar)

            scrollContent.addView(row)
        }

        contentScroll.addView(scrollContent)
        target.addView(contentScroll)

        // 4. Smooth Breathing Shimmer Animation
        skeletonShimmerAnimator = android.animation.ValueAnimator.ofFloat(0.35f, 0.95f).apply {
            duration = 900
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val alphaVal = anim.animatedValue as Float
                for (v in shimmerViews) {
                    v.alpha = alphaVal
                }
            }
            start()
        }
    }

    private fun buildPodiumView(entries: List<LeaderboardEntry>): LinearLayout {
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

        val hasTopData = top1 != null || top2 != null || top3 != null
        val shouldAnimate = !hasPlayedPodiumEntrance && hasTopData
        if (shouldAnimate) {
            hasPlayedPodiumEntrance = true
        }

        // Rank 2 (Left, Silver)
        val p2 = buildPodiumPedestal(top2, 2, Color.parseColor("#94A3B8"), dp(152)).apply {
            if (shouldAnimate) {
                translationY = dp(45).toFloat()
                alpha = 0f
                animate().translationY(0f).alpha(1f).setDuration(360).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        }
        podiumContainer.addView(p2)

        // Rank 1 (Center, Gold - Tallest)
        val p1 = buildPodiumPedestal(top1, 1, Color.parseColor("#F59E0B"), dp(174)).apply {
            if (shouldAnimate) {
                translationY = -dp(45).toFloat()
                scaleX = 0.88f
                scaleY = 0.88f
                alpha = 0f
                animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(460).setStartDelay(80).setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).start()
            }
        }
        podiumContainer.addView(p1)

        // Rank 3 (Right, Bronze)
        val p3 = buildPodiumPedestal(top3, 3, Color.parseColor("#D97706"), dp(140)).apply {
            if (shouldAnimate) {
                translationY = dp(45).toFloat()
                alpha = 0f
                animate().translationY(0f).alpha(1f).setDuration(360).setStartDelay(45).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        }
        podiumContainer.addView(p3)

        return podiumContainer
    }

    private fun createAvatarView(entry: LeaderboardEntry?, sizePx: Int, accentColor: Int = host.themeCoordinator.primaryColor): View {
        val isCurrent = entry != null && LeaderboardManager.isCurrentUser(entry, host)
        if (isCurrent && LocalAvatarManager.hasCustomAvatar(host)) {
            val customBitmap = LocalAvatarManager.getCircularAvatarBitmap(host, sizePx)
            if (customBitmap != null) {
                return ImageView(host).apply {
                    setImageBitmap(customBitmap)
                    layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setStroke(dp(1), accentColor)
                    }
                }
            }
        }

        val rawAvatar = entry?.avatarUrl?.trim() ?: ""
        val initial = entry?.userName?.trim()?.take(1)?.uppercase()?.ifBlank { "S" } ?: "S"

        val container = FrameLayout(host).apply {
            layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
        }

        val baseTextView = TextView(host).apply {
            text = initial
            textSize = (sizePx / density * 0.40f).coerceAtLeast(11f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(accentColor)
            }
            layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
        }
        container.addView(baseTextView)

        if (rawAvatar.startsWith("http://") || rawAvatar.startsWith("https://")) {
            val imageView = ImageView(host).apply {
                layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), accentColor)
                }
                visibility = View.GONE
            }
            container.addView(imageView)

            CoroutineScope(Dispatchers.IO).launch {
                val bitmap = LocalAvatarManager.getCircularBitmapFromUrl(host, rawAvatar, sizePx)
                if (bitmap != null) {
                    withContext(Dispatchers.Main) {
                        imageView.setImageBitmap(bitmap)
                        imageView.visibility = View.VISIBLE
                        baseTextView.visibility = View.GONE
                    }
                }
            }
        }

        return container
    }

    private fun showStudentProfileDialog(entry: LeaderboardEntry) {
        val dialog = android.app.Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val isCurrent = LeaderboardManager.isCurrentUser(entry, host)
        val dialogRoot = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = host.themeCoordinator.createDialogBackground(26f)
            setPadding(dp(22), dp(22), dp(22), dp(20))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Centered Avatar Frame
        val avatarBox = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        val avatarView = createAvatarView(entry, dp(72), host.themeCoordinator.primaryColor)
        avatarBox.addView(avatarView)
        dialogRoot.addView(avatarBox)

        // Student Display Name
        val nameView = TextView(host).apply {
            text = if (isCurrent) "${entry.userName} (You)" else entry.userName
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(4))
        }
        dialogRoot.addView(nameView)

        // Target Exam / Focus Track Badge
        val targetExam = if (isCurrent) {
            ProfileManager.getProfile(host).targetExam.ifBlank { "Self-Study" }
        } else {
            entry.examTarget.ifBlank { "Self-Study" }
        }

        val trackPill = TextView(host).apply {
            text = targetExam
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.primaryColor, 35), 12f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        dialogRoot.addView(trackPill)

        // Student Bio / Motto (if present)
        val bioText = if (isCurrent) {
            ProfileManager.getProfile(host).bio
        } else {
            entry.bio
        }
        val mottoView = TextView(host).apply {
            text = if (bioText.isNotBlank()) "\"$bioText\"" else ""
            textSize = 12.5f
            alpha = 0.8f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
            visibility = if (bioText.isNotBlank()) View.VISIBLE else View.GONE
        }
        dialogRoot.addView(mottoView)

        // If not current user, ensure latest motto, target exam & streak are fetched from server
        if (!isCurrent && entry.userId.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                val pubProfile = LeaderboardManager.fetchUserProfile(host, entry.userId)
                if (pubProfile != null) {
                    withContext(Dispatchers.Main) {
                        if (pubProfile.targetExam.isNotBlank()) {
                            trackPill.text = pubProfile.targetExam
                        }
                        if (pubProfile.bio.isNotBlank()) {
                            mottoView.text = "\"${pubProfile.bio}\""
                            mottoView.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }

        // Stats Summary Grid
        val statsCard = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 4f
            background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.textColor, 20), 14f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(16))
            }
        }

        val colRank = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colRank.addView(TextView(host).apply {
            text = "RANK"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        colRank.addView(TextView(host).apply {
            text = "#${entry.rank}"
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        statsCard.addView(colRank)

        val colTime = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colTime.addView(TextView(host).apply {
            text = "STUDY TIME"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        colTime.addView(TextView(host).apply {
            text = LeaderboardManager.formatDuration(entry.totalSeconds)
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        statsCard.addView(colTime)

        var effectiveStreak = if (isCurrent) {
            host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).safeInt("current_streak", 0)
        } else {
            entry.streakDays
        }

        val colStreak = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colStreak.addView(TextView(host).apply {
            text = "STREAK"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        val streakRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val streakFlameIcon = ImageView(host).apply {
            setImageResource(R.drawable.ic_flame)
            setColorFilter(Color.parseColor("#F59E0B"))
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                marginEnd = dp(3)
            }
            visibility = if (effectiveStreak > 0) View.VISIBLE else View.GONE
        }
        streakRow.addView(streakFlameIcon)
        val streakValText = TextView(host).apply {
            text = if (effectiveStreak > 0) "${effectiveStreak}d" else "--"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (effectiveStreak > 0) Color.parseColor("#F59E0B") else host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            isSingleLine = true
            maxLines = 1
        }
        streakRow.addView(streakValText)
        colStreak.addView(streakRow)
        statsCard.addView(colStreak)

        val colStatus = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colStatus.addView(TextView(host).apply {
            text = "STATUS"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        colStatus.addView(TextView(host).apply {
            text = formatStatusLabel(entry)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (entry.isStudying) Color.parseColor("#10B981") else host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        })
        statsCard.addView(colStatus)
        dialogRoot.addView(statsCard)

        if (!isCurrent && entry.userId.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                val pubProfile = LeaderboardManager.fetchUserProfile(host, entry.userId)
                if (pubProfile != null && pubProfile.streakDays > 0) {
                    withContext(Dispatchers.Main) {
                        effectiveStreak = pubProfile.streakDays
                        streakFlameIcon.visibility = if (effectiveStreak > 0) View.VISIBLE else View.GONE
                        streakValText.text = if (effectiveStreak > 0) "${effectiveStreak}d" else "--"
                        streakValText.setTextColor(if (effectiveStreak > 0) Color.parseColor("#F59E0B") else host.themeCoordinator.textColor)
                    }
                }
            }
        }

        // Interactive Action Button (Compare) for other students
        if (!isCurrent) {
            val compareBtn = Button(host).apply {
                text = "Compare Head-to-Head"
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = host.themeCoordinator.createButtonBackground(host.themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply {
                    setMargins(0, 0, 0, dp(12))
                }
                setOnClickListener {
                    dialog.dismiss()
                    showComparisonDialog(entry)
                }
            }
            dialogRoot.addView(compareBtn)
        }

        // Dismiss Button
        val closeBtn = Button(host).apply {
            text = "Close"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = host.themeCoordinator.createButtonBackground(if (isCurrent) host.themeCoordinator.primaryColor else Color.parseColor("#334155"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
            setOnClickListener { dialog.dismiss() }
        }
        dialogRoot.addView(closeBtn)

        dialog.setContentView(dialogRoot)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout((host.resources.displayMetrics.widthPixels * 0.88f).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun showComparisonDialog(entry: LeaderboardEntry) {
        val dialog = android.app.Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        // Ensure user's time is accurately calculated for the currently selected period (Day/Week/Month)
        val isParticipating = LeaderboardManager.isParticipating(host)
        val myEntry = if (isParticipating) currentEntries.find { LeaderboardManager.isCurrentUser(it, host) } else null
        val periodRealSecs = LeaderboardManager.getRealTimerFocusSecondsForPeriod(host, selectedPeriod).toInt()
        val myTime: Int = myEntry?.totalSeconds ?: periodRealSecs
        val myRankText: String = if (!isParticipating) "Unranked" else if (myEntry != null && myEntry.rank > 0) "#${myEntry.rank}" else "--"

        val targetTime: Int = entry.totalSeconds
        val targetRankText: String = if (entry.rank > 0) "#${entry.rank}" else "--"

        val diffSeconds: Int = myTime - targetTime
        val diffFormatted = LeaderboardManager.formatDuration(kotlin.math.abs(diffSeconds))
        val isAhead = diffSeconds >= 0

        val periodTag = when (selectedPeriod) {
            LeaderboardPeriod.DAILY -> "TODAY"
            LeaderboardPeriod.WEEKLY -> "THIS WEEK"
            LeaderboardPeriod.MONTHLY -> "THIS MONTH"
        }

        val periodTitle = when (selectedPeriod) {
            LeaderboardPeriod.DAILY -> "Today's Head-to-Head"
            LeaderboardPeriod.WEEKLY -> "Weekly Head-to-Head"
            LeaderboardPeriod.MONTHLY -> "Monthly Head-to-Head"
        }

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = host.themeCoordinator.createDialogBackground(24f)
            setPadding(dp(18), dp(20), dp(18), dp(18))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Header with Tag (no emojis)
        val tagChip = TextView(host).apply {
            text = periodTag
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(host.themeCoordinator.primaryColor)
            background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.primaryColor, 35), 10f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(6))
            }
        }
        root.addView(tagChip)

        val title = TextView(host).apply {
            text = periodTitle
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(16))
        }
        root.addView(title)

        // Perfectly Symmetrical Side-by-Side Card Layout
        val cardsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(16))
            }
        }

        // Left Card: YOU
        val youCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.primaryColor, 30), 16f)
            setPadding(dp(12), dp(16), dp(12), dp(16))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val youAvatar = createAvatarView(myEntry, dp(48), host.themeCoordinator.primaryColor)
        youCard.addView(youAvatar)

        youCard.addView(TextView(host).apply {
            text = "You"
            textSize = 14f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(2))
        })

        youCard.addView(TextView(host).apply {
            text = myRankText
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
        })

        youCard.addView(TextView(host).apply {
            text = LeaderboardManager.formatDuration(myTime)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            alpha = 0.95f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })

        cardsRow.addView(youCard)

        // VS Divider Badge
        val vsBadge = TextView(host).apply {
            text = "VS"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(host.themeCoordinator.primaryColor)
            }
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                setMargins(dp(6), 0, dp(6), 0)
            }
        }
        cardsRow.addView(vsBadge)

        // Right Card: Target Student
        val targetCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.textColor, 18), 16f)
            setPadding(dp(12), dp(16), dp(12), dp(16))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val targetAvatar = createAvatarView(entry, dp(48), Color.parseColor("#F59E0B"))
        targetCard.addView(targetAvatar)

        targetCard.addView(TextView(host).apply {
            text = entry.userName
            textSize = 14f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(2))
        })

        targetCard.addView(TextView(host).apply {
            text = targetRankText
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor("#F59E0B"))
            gravity = Gravity.CENTER
        })

        targetCard.addView(TextView(host).apply {
            text = LeaderboardManager.formatDuration(targetTime)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            alpha = 0.95f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })

        cardsRow.addView(targetCard)
        root.addView(cardsRow)

        // Difference Summary Chip Banner (Clean, bold, readable text without excess emojis)
        val diffChipText = when {
            diffSeconds == 0 -> "You and ${entry.userName} are tied"
            isAhead -> "You are +$diffFormatted ahead"
            else -> "You are -$diffFormatted behind"
        }

        val diffChip = TextView(host).apply {
            text = diffChipText
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (diffSeconds == 0) host.themeCoordinator.primaryColor else if (isAhead) Color.parseColor("#10B981") else Color.parseColor("#EF4444"))
            background = host.themeCoordinator.createGlassChip(
                if (diffSeconds == 0) host.tintedColor(host.themeCoordinator.primaryColor, 30)
                else if (isAhead) Color.argb(35, 16, 185, 129)
                else Color.argb(35, 239, 68, 68),
                14f
            )
            setPadding(dp(14), dp(12), dp(14), dp(12))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(16))
            }
        }
        root.addView(diffChip)

        // Dismiss Button
        val closeBtn = Button(host).apply {
            text = "Close"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = host.themeCoordinator.createButtonBackground(host.themeCoordinator.primaryColor)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
            setOnClickListener { dialog.dismiss() }
        }
        root.addView(closeBtn)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout((host.resources.displayMetrics.widthPixels * 0.88f).toInt(), android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        root.scaleX = 0.85f
        root.scaleY = 0.85f
        root.alpha = 0f
        dialog.show()
        root.animate()
            .scaleX(1.0f)
            .scaleY(1.0f)
            .alpha(1.0f)
            .setDuration(220)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.4f))
            .start()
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
                setOnClickListener { showStudentProfileDialog(entry) }
            }
        }

        // Crown on Rank 1, clean spacer on Rank 2 & 3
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
                        .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                        .withEndAction {
                            animate()
                                .scaleX(1.0f)
                                .scaleY(1.0f)
                                .setDuration(1200)
                                .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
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

        // Avatar Frame
        val avatarSize = if (rank == 1) dp(54) else dp(48)
        val avatarFrame = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize).apply {
                setMargins(0, dp(1), 0, dp(3))
            }
        }

        val avatarView = createAvatarView(entry, avatarSize, if (entry != null) accentColor else Color.DKGRAY)
        avatarFrame.addView(avatarView)

        // Rank Pill Badge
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

        // Name (Clean, readable 11.5f)
        val nameText = TextView(host).apply {
            text = if (entry != null) {
                if (isCurrent) "You" else entry.userName
            } else "Open Spot"
            textSize = 11.5f
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (isCurrent) host.themeCoordinator.primaryColor else host.themeCoordinator.textColor)
            alpha = if (entry != null) 1f else 0.5f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setPadding(0, dp(2), 0, dp(1))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        pedestal.addView(nameText)

        // Time Duration (Hero Stat: 13.5f Bold)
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

        // Live Subject / State Chip (Pill shape, clean, NO green dot)
        if (entry != null) {
            val statusChip = TextView(host).apply {
                text = formatStatusLabel(entry)
                textSize = 9.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(if (entry.isStudying) Color.parseColor("#10B981") else host.themeCoordinator.textColor)
                alpha = if (entry.isStudying) 1.0f else 0.65f
                background = host.themeCoordinator.createGlassChip(
                    if (entry.isStudying) Color.argb(30, 16, 185, 129)
                    else host.tintedColor(host.themeCoordinator.textColor, 20),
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

    private fun buildRankRow(entry: LeaderboardEntry): View {
        val isCurrent = LeaderboardManager.isParticipating(host) && LeaderboardManager.isCurrentUser(entry, host)

        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                val bgCol = if (host.themeCoordinator.isDarkMode()) {
                    Color.parseColor("#12141C")
                } else {
                    Color.parseColor("#FFFFFF")
                }
                setColor(bgCol)
                setStroke(
                    dp(if (isCurrent) 2 else 1),
                    if (isCurrent) host.themeCoordinator.primaryColor else Color.argb(40, 255, 255, 255)
                )
            }
            setPadding(dp(12), dp(10), dp(14), dp(10))
            minimumHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(8))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { showStudentProfileDialog(entry) }
        }

        // Rank Number
        val rankView = TextView(host).apply {
            text = "#${entry.rank}"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (isCurrent) host.themeCoordinator.primaryColor else host.themeCoordinator.textColor)
            alpha = if (isCurrent) 1f else 0.7f
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(dp(36), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        row.addView(rankView)

        // Avatar Frame
        val avatarSize = dp(36)
        val avatarFrame = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize).apply {
                setMargins(0, 0, dp(10), 0)
            }
        }
        val avatarView = createAvatarView(entry, avatarSize, host.themeCoordinator.primaryColor)
        avatarFrame.addView(avatarView)
        row.addView(avatarFrame)

        // User Info Column (Line 1: Name + Streak + YOU, Line 2: Status + Target)
        val userCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val nameRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val nameView = TextView(host).apply {
            text = entry.userName
            textSize = 13.5f
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(host.themeCoordinator.textColor)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
            }
        }
        nameRow.addView(nameView)

        // Streak Tag placed consistently next to student name
        val rowStreak = if (isCurrent) {
            host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).safeInt("current_streak", 0)
        } else {
            entry.streakDays
        }

        if (rowStreak > 0) {
            val streakTag = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = host.themeCoordinator.createGlassChip(Color.argb(35, 245, 158, 11), 6f)
                setPadding(dp(5), dp(1), dp(5), dp(1))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(6), 0, 0, 0) }
            }
            streakTag.addView(ImageView(host).apply {
                setImageResource(R.drawable.ic_flame)
                setColorFilter(Color.parseColor("#F59E0B"))
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                    setMargins(0, 0, dp(3), 0)
                }
            })
            streakTag.addView(TextView(host).apply {
                text = "${rowStreak}d"
                textSize = 9f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F59E0B"))
            })
            nameRow.addView(streakTag)
        }

        if (isCurrent) {
            val youTag = TextView(host).apply {
                text = "YOU"
                textSize = 9f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(host.themeCoordinator.primaryColor)
                }
                setPadding(dp(5), dp(1), dp(5), dp(1))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(6), 0, 0, 0) }
            }
            nameRow.addView(youTag)
        }
        userCol.addView(nameRow)

        // Meta Row: Status + Target Exam (Strictly consistent, no jumping)
        val metaRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(2), 0, 0)
            }
        }

        val statusView = TextView(host).apply {
            text = formatStatusLabel(entry)
            textSize = 10.5f
            setTextColor(if (entry.isStudying) Color.parseColor("#10B981") else host.themeCoordinator.textColor)
            alpha = if (entry.isStudying) 1.0f else 0.55f
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                weight = 1f
            }
        }
        metaRow.addView(statusView)

        if (entry.examTarget.isNotBlank() && entry.examTarget != "Self-Study") {
            val examTag = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.primaryColor, 25), 6f)
                setPadding(dp(5), dp(1), dp(5), dp(1))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(6), 0, 0, 0) }
            }
            examTag.addView(ImageView(host).apply {
                setImageResource(R.drawable.ic_target)
                setColorFilter(host.themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                    setMargins(0, 0, dp(3), 0)
                }
            })
            examTag.addView(TextView(host).apply {
                text = entry.examTarget
                textSize = 9f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(host.themeCoordinator.primaryColor)
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                maxWidth = dp(85)
            })
            metaRow.addView(examTag)
        }

        userCol.addView(metaRow)
        row.addView(userCol)

        // Study Duration (Unified verified timer time)
        val displaySecs = entry.totalSeconds
        val durationView = TextView(host).apply {
            text = LeaderboardManager.formatDuration(displaySecs)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (isCurrent) host.themeCoordinator.primaryColor else host.themeCoordinator.textColor)
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            textAlignment = View.TEXT_ALIGNMENT_VIEW_END
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            }
        }
        row.addView(durationView)

        return row
    }

    private fun buildBottomBar(): View {
        val isGuest = AuthManager.isGuest(host)

        if (isGuest) {
            // GUEST CTA: Log in to join the leaderboard
            val ctaCard = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(
                        Color.argb(220, 79, 70, 229),
                        Color.argb(220, 147, 51, 234)
                    )
                ).apply {
                    cornerRadius = dp(18).toFloat()
                }
                setPadding(dp(16), dp(12), dp(14), dp(12))
                minimumHeight = dp(56)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(8), 0, dp(12))
                }
            }

            val iconView = ImageView(host).apply {
                setImageResource(R.drawable.ic_medal)
                setColorFilter(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    setMargins(0, 0, dp(12), 0)
                }
            }
            ctaCard.addView(iconView)

            val textCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val ctaTitle = TextView(host).apply {
                text = "Join the Leaderboard"
                textSize = 13.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
            }
            textCol.addView(ctaTitle)

            val ctaDesc = TextView(host).apply {
                text = "Log in to compete & track your rank"
                textSize = 11f
                setTextColor(Color.WHITE)
                alpha = 0.85f
            }
            textCol.addView(ctaDesc)
            ctaCard.addView(textCol)

            val loginBtn = Button(host).apply {
                text = "LOG IN"
                textSize = 11.5f
                gravity = Gravity.CENTER
                minHeight = dp(40)
                minWidth = dp(80)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.parseColor("#4F46E5"))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.WHITE)
                }
                setPadding(dp(14), dp(4), dp(14), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(40)
                )
                setOnClickListener {
                    val intent = Intent(host, LoginActivity::class.java).apply {
                        putExtra("auto_google", true)
                    }
                    host.startActivity(intent)
                }
            }
            ctaCard.isClickable = true
            ctaCard.setOnClickListener { loginBtn.performClick() }
            ctaCard.addView(loginBtn)

            return ctaCard
        } else {
            // LOGGED-IN: Sticky Personal Ranking Card
            val isParticipating = LeaderboardManager.isParticipating(host)
            val myEntry = if (isParticipating) currentEntries.find { LeaderboardManager.isCurrentUser(it, host) } else null

            // If user's entry is already visible in top podium or list, hide duplicate bottom card
            val isAlreadyVisible = myEntry != null && (myEntry.rank in 1..3 || myEntry.rank <= 8 || currentEntries.size <= 8)
            if (isAlreadyVisible) {
                return View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 0)
                    visibility = View.GONE
                }
            }

            val currentProfile = ProfileManager.getProfile(host)
            val effectiveName = ProfileManager.getEffectiveDisplayName(host)

            val periodRealSecs = LeaderboardManager.getRealTimerFocusSecondsForPeriod(host, selectedPeriod).toInt()
            val finalDurationSecs = myEntry?.totalSeconds ?: if (periodRealSecs > 0) periodRealSecs else 0
            val currentTimerState = host.currentTimerState
            val isCurrentlyStudying = (currentTimerState == TimerState.STUDYING)
            val curSub = SubjectTagManager.getSelectedSubject(host)

            val effectiveEntry = myEntry?.copy(
                totalSeconds = finalDurationSecs,
                isStudying = isCurrentlyStudying,
                currentSubject = if (isCurrentlyStudying) curSub.name else myEntry.currentSubject,
                subjectColor = if (isCurrentlyStudying) curSub.colorHex else myEntry.subjectColor
            ) ?: LeaderboardEntry(
                rank = 0,
                userId = AuthManager.getUserId(host) ?: "",
                userName = effectiveName,
                avatarUrl = ProfileManager.getEffectiveAvatarUrl(host),
                totalSeconds = finalDurationSecs,
                isStudying = isCurrentlyStudying,
                currentSubject = if (isCurrentlyStudying) curSub.name else "",
                subjectColor = if (isCurrentlyStudying) curSub.colorHex else "#3b82f6",
                examTarget = currentProfile.targetExam,
                bio = currentProfile.bio
            )

            val myCard = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = host.themeCoordinator.createCardBackground(18f)
                setPadding(dp(12), dp(10), dp(14), dp(10))
                minimumHeight = dp(56)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(8), 0, dp(12))
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    showStudentProfileDialog(effectiveEntry)
                }
            }

            // Avatar Frame
            val avatarSize = dp(38)
            val avatarFrame = FrameLayout(host).apply {
                layoutParams = LinearLayout.LayoutParams(avatarSize, avatarSize).apply {
                    setMargins(0, 0, dp(10), 0)
                }
            }
            val avatarView = createAvatarView(effectiveEntry, avatarSize, host.themeCoordinator.primaryColor)
            avatarFrame.addView(avatarView)
            myCard.addView(avatarFrame)

            val myInfoCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val nameRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val myName = TextView(host).apply {
                text = effectiveName
                textSize = 13.5f
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(host.themeCoordinator.textColor)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            nameRow.addView(myName)

            if (currentProfile.targetExam.isNotBlank() && currentProfile.targetExam != "Self-Study") {
                val targetBadge = TextView(host).apply {
                    text = currentProfile.targetExam
                    textSize = 9f
                    isSingleLine = true
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    maxWidth = dp(85)
                    setTextColor(host.themeCoordinator.primaryColor)
                    background = host.themeCoordinator.createGlassChip(host.tintedColor(host.themeCoordinator.primaryColor, 25), 6f)
                    setPadding(dp(5), dp(1), dp(5), dp(1))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(6), 0, 0, 0) }
                }
                nameRow.addView(targetBadge)
            }
            myInfoCol.addView(nameRow)

            val myStatus = TextView(host).apply {
                val periodLabel = when (selectedPeriod) {
                    LeaderboardPeriod.DAILY -> "today"
                    LeaderboardPeriod.WEEKLY -> "this week"
                    LeaderboardPeriod.MONTHLY -> "this month"
                }
                text = when {
                    !isParticipating -> "Participation paused • Offline stats only"
                    myEntry != null -> "Ranked #${myEntry.rank} • Tap to view profile"
                    else -> "Active $periodLabel • Tap to view profile"
                }
                textSize = 11f
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(host.themeCoordinator.textColor)
                alpha = 0.65f
            }
            myInfoCol.addView(myStatus)
            myCard.addView(myInfoCol)

            val myTime = TextView(host).apply {
                text = LeaderboardManager.formatDuration(finalDurationSecs)
                textSize = 14f
                isSingleLine = true
                maxLines = 1
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(host.themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(12), 0, 0, 0)
                }
            }
            myCard.addView(myTime)

            return myCard
        }
    }
}