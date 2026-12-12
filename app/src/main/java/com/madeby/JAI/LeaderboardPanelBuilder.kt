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
    private val podiumAndSkeletonHelper by lazy {
        LeaderboardPodiumAndSkeletonHelper(
            host = host,
            createAvatarView = { entry, sizePx, accent -> createAvatarView(entry, sizePx, accent) },
            formatStatusLabel = { entry -> formatStatusLabel(entry) },
            onEntryClick = { entry -> showStudentProfileDialog(entry) }
        )
    }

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

        if (RemoteConfigManager.isLeaderboardDisabled(host)) {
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
                    setOnClickListener { host.navigateToPanel(AppPanel.FOCUS) }
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                }
                standaloneHeader.addView(backBtn)
                root.addView(standaloneHeader)
            }
            val notice = TextView(host).apply {
                text = "Leaderboard is temporarily paused for maintenance."
                textSize = 14f
                gravity = Gravity.CENTER
                alpha = 0.75f
                setTextColor(host.themeCoordinator.textColor)
                setPadding(dp(24), dp(64), dp(24), dp(24))
            }
            root.addView(notice)
            target.addView(root)
            return
        }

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
                podiumAndSkeletonHelper.cancelSkeletonAnimation()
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
                        val remote = LeaderboardManager.fetchRemoteDailyTotal(host, currentUserId, todayStr)
                        val updatedSecs = LeaderboardManager.reconcileRemoteLeaderboardState(host, todayStr, remote, todayRealSecs)
                        if (remote != null && !remote.isAdminAdjusted && updatedSecs < remote.totalSeconds) {
                            val sp = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            val isStudying = (sp.getString("timerState", "IDLE") == "STUDYING")
                            val curSub = SubjectTagManager.getSelectedSubject(host)
                            LeaderboardManager.overrideLeaderboardDailyTotal(
                                host,
                                totalSeconds = updatedSecs,
                                isStudying = isStudying,
                                subject = curSub.name,
                                color = curSub.colorHex,
                                forceOverride = true,
                                studyDate = todayStr
                            )
                        }
                        todayRealSecs = updatedSecs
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

            podiumAndSkeletonHelper.cancelSkeletonAnimation()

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
        podiumAndSkeletonHelper.buildLeaderboardSkeleton(target)
    }

    private fun buildPodiumView(entries: List<LeaderboardEntry>): LinearLayout {
        val hasTopData = entries.any { it.rank in 1..3 }
        val shouldAnimate = !hasPlayedPodiumEntrance && hasTopData
        if (shouldAnimate) hasPlayedPodiumEntrance = true
        return podiumAndSkeletonHelper.buildPodiumView(entries, shouldAnimate)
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
            val cachedBitmap = LocalAvatarManager.getCachedCircularBitmap(rawAvatar, sizePx)
            val imageView = ImageView(host).apply {
                layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1), accentColor)
                }
                if (cachedBitmap != null) {
                    setImageBitmap(cachedBitmap)
                    visibility = View.VISIBLE
                } else {
                    visibility = View.GONE
                }
            }
            if (cachedBitmap != null) {
                baseTextView.visibility = View.GONE
            }
            container.addView(imageView)

            if (cachedBitmap == null) {
                CoroutineScope(Dispatchers.IO).launch {
                    val bitmap = LocalAvatarManager.getCircularBitmapFromUrl(host, rawAvatar, sizePx)
                    if (bitmap != null) {
                        withContext(Dispatchers.Main) {
                            imageView.setImageBitmap(bitmap)
                            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                                imageView.alpha = 0f
                                imageView.visibility = View.VISIBLE
                                imageView.animate()
                                    .alpha(1f)
                                    .setDuration(180L)
                                    .setInterpolator(android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f))
                                    .withEndAction { baseTextView.visibility = View.GONE }
                                    .start()
                            } else {
                                imageView.visibility = View.VISIBLE
                                baseTextView.visibility = View.GONE
                            }
                        }
                    }
                }
            }
        }

        return container
    }

    private val dialogsHelper by lazy {
        LeaderboardDialogsHelper(
            host = host,
            createAvatarView = { entry, sizePx, accent -> createAvatarView(entry, sizePx, accent) },
            formatStatusLabel = { entry -> formatStatusLabel(entry) }
        )
    }

    private fun showStudentProfileDialog(entry: LeaderboardEntry) {
        dialogsHelper.showStudentProfileDialog(entry, currentEntries, selectedPeriod)
    }

    private fun showComparisonDialog(entry: LeaderboardEntry) {
        dialogsHelper.showComparisonDialog(entry, currentEntries, selectedPeriod)
    }


    private fun buildRankRow(entry: LeaderboardEntry): View {
        val isCurrent = LeaderboardManager.isParticipating(host) && LeaderboardManager.isCurrentUser(entry, host)

        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                val isDark = host.themeCoordinator.isDarkMode()
                val bgCol = if (isDark) {
                    Color.parseColor("#12141C")
                } else {
                    Color.parseColor("#FFFFFF")
                }
                setColor(bgCol)
                setStroke(
                    dp(if (isCurrent) 2 else 1),
                    when {
                        isCurrent -> host.themeCoordinator.primaryColor
                        isDark -> Color.argb(40, 255, 255, 255)
                        else -> 0xFFCBD5E1.toInt()
                    }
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
