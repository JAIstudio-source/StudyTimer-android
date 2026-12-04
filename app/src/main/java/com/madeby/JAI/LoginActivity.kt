package com.madeby.JAI

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.widget.TextView
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class LoginActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration)
        config.fontScale = config.fontScale.coerceIn(0.85f, 1.05f)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun applyOverrideConfiguration(overrideConfiguration: Configuration?) {
        if (overrideConfiguration != null) {
            overrideConfiguration.fontScale = overrideConfiguration.fontScale.coerceIn(0.85f, 1.05f)
        }
        super.applyOverrideConfiguration(overrideConfiguration)
    }

    private lateinit var btnGoogleSignIn: MaterialButton
    private lateinit var btnGuest: MaterialButton

    private val googleSignInLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (data != null) {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(data)
            try {
                val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
                val idToken = account?.idToken
                val displayName = account?.displayName ?: account?.email?.substringBefore("@") ?: "Student"
                val email = account?.email ?: ""
                val avatarUrl = account?.photoUrl?.toString()

                if (!idToken.isNullOrBlank()) {
                    exchangeTokenWithSupabase(idToken, displayName, email, avatarUrl)
                } else {
                    AppToast.show(this, "Connecting with Google via browser...")
                    launchBrowserOAuth()
                }
            } catch (e: com.google.android.gms.common.api.ApiException) {
                Log.e("LoginActivity", "Google Sign-In failed: code=${e.statusCode}", e)
                when (e.statusCode) {
                    com.google.android.gms.common.api.CommonStatusCodes.CANCELED -> {
                        // User explicitly pressed back on account chooser
                        if (intent?.getBooleanExtra("from_onboarding", false) == true) {
                            setResult(RESULT_CANCELED)
                            finish()
                        }
                    }
                    10 -> {
                        AppToast.show(this, "Google Sign-In (Code 10). Connecting via browser...", Toast.LENGTH_LONG)
                        launchBrowserOAuth()
                    }
                    12501, 12500, 12502 -> {
                        // Play services abort or failed: fallback seamlessly to web OAuth
                        AppToast.show(this, "Completing Google Sign-In...")
                        launchBrowserOAuth()
                    }
                    com.google.android.gms.common.api.CommonStatusCodes.NETWORK_ERROR, 7 -> {
                        AppToast.show(this, "Network error. Opening browser sign-in...", Toast.LENGTH_LONG)
                        launchBrowserOAuth()
                    }
                    else -> {
                        AppToast.show(this, "Opening browser sign-in...")
                        launchBrowserOAuth()
                    }
                }
            } catch (e: Exception) {
                Log.e("LoginActivity", "Unexpected error processing Google Sign-In", e)
                launchBrowserOAuth()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        setContentView(R.layout.activity_login)

        btnGoogleSignIn = findViewById(R.id.btnGoogleSignIn)
        btnGuest = findViewById(R.id.btnGuest)
        val btnBrowserSignIn = findViewById<TextView?>(R.id.btnBrowserSignIn)

        attachPressScale(btnGoogleSignIn, 0.97f)
        attachPressScale(btnGuest, 0.97f)
        btnBrowserSignIn?.let { attachPressScale(it, 0.97f) }

        btnGoogleSignIn.setOnClickListener {
            val epoch = System.currentTimeMillis()
            AuthManager.recordTermsConsent(this, epochMillis = epoch)
            performGoogleSignIn()
        }

        btnBrowserSignIn?.setOnClickListener {
            val epoch = System.currentTimeMillis()
            AuthManager.recordTermsConsent(this, epochMillis = epoch)
            launchBrowserOAuth()
        }

        btnGuest.setOnClickListener {
            AuthManager.setGuestMode(this)
            proceedToMain()
        }

        val contentRoot = findViewById<View>(R.id.loginContentRoot)
        ViewCompat.setOnApplyWindowInsetsListener(contentRoot) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(
                v.paddingLeft,
                v.paddingTop,
                v.paddingRight,
                navBars.bottom + 16
            )
            insets
        }

        val tvLegalNotice = findViewById<TextView>(R.id.tvLegalNotice)
        setupLegalNotice(tvLegalNotice)

        // Handle OAuth Deep-Link return if applicable
        intent?.data?.let { handleDeepLink(it) }

        if (intent?.getBooleanExtra("auto_google", false) == true) {
            val epoch = System.currentTimeMillis()
            AuthManager.recordTermsConsent(this, epochMillis = epoch)
            performGoogleSignIn()
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun attachPressScale(view: View, targetScale: Float = 0.97f) {
        view.setOnTouchListener { v, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(targetScale).scaleY(targetScale).setDuration(90).start()
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(120).start()
                }
            }
            false
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent?.data?.let { handleDeepLink(it) }
    }

    private fun performGoogleSignIn() {
        val googleClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (googleClientId.isBlank()) {
            AppToast.show(this, "Google Web Client ID missing in config.", Toast.LENGTH_LONG)
            return
        }

        try {
            val gso = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
                com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
            )
                .requestIdToken(googleClientId)
                .requestEmail()
                .requestProfile()
                .build()

            val client = com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this, gso)
            var hasLaunched = false
            fun doLaunch() {
                if (!hasLaunched) {
                    hasLaunched = true
                    try {
                        googleSignInLauncher.launch(client.signInIntent)
                    } catch (ex: Exception) {
                        Log.e("LoginActivity", "Failed to launch Google Sign-In intent", ex)
                        launchBrowserOAuth()
                    }
                }
            }
            val timeoutHandler = android.os.Handler(android.os.Looper.getMainLooper())
            val timeoutRunnable = Runnable { doLaunch() }
            timeoutHandler.postDelayed(timeoutRunnable, 1000L)
            client.signOut().addOnCompleteListener {
                timeoutHandler.removeCallbacks(timeoutRunnable)
                doLaunch()
            }
        } catch (e: Exception) {
            Log.e("LoginActivity", "Error launching Google Sign-In popup", e)
            launchBrowserOAuth()
        }
    }

    private fun launchBrowserOAuth() {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        if (supabaseUrl.isBlank()) {
            AppToast.show(this, "Supabase URL is missing.", Toast.LENGTH_LONG)
            return
        }
        val redirectUri = "studytimer://login-callback"
        val authUrl = "$supabaseUrl/auth/v1/authorize?provider=google&redirect_to=$redirectUri"
        try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setDefaultColorSchemeParams(
                    androidx.browser.customtabs.CustomTabColorSchemeParams.Builder()
                        .setToolbarColor(Color.BLACK)
                        .build()
                )
                .build()
            customTabsIntent.launchUrl(this, Uri.parse(authUrl))
        } catch (_: Exception) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl))
                startActivity(intent)
            } catch (ex: Exception) {
                AppToast.show(this, "Could not open browser for sign-in: ${ex.message}")
            }
        }
    }

    private fun completeLoginAndSync(
        email: String,
        name: String,
        accessToken: String?,
        userId: String,
        avatarUrl: String? = null,
        refreshToken: String? = null
    ) {
        val backupMgr = BackupManager(this)
        val wasGuest = AuthManager.isGuest(this)
        val isSameUser = AuthManager.isSameUser(this, userId, email)

        // Always create a pre-auth safety checkpoint before modifying any state
        backupMgr.createPreAuthSafetySnapshot("pre_login_${userId.take(8)}")

        if (!isSameUser && !wasGuest) {
            // Switched from a different signed-in user: reset current memory to avoid leaking previous user profile
            AuthManager.resetLocalUserData(this)
        }

        // Compute after any user-switch reset so a wiped device restores instead of merging stale state
        val hasLocalData = backupMgr.hasLocalStudyData()

        AuthManager.saveUserSession(this, email, name, accessToken, userId, refreshToken)
        if (!avatarUrl.isNullOrBlank()) {
            AuthManager.saveProfileImageUri(this, avatarUrl)
        }

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                // Record consent to Supabase with exact immutable timestamp
                TermsConsentManager.syncConsentToServer(
                    this@LoginActivity,
                    userId = userId,
                    email = email,
                    name = name,
                    termsVersion = AuthManager.getTermsVersion(this@LoginActivity)
                )

                if (!avatarUrl.isNullOrBlank()) {
                    LocalAvatarManager.downloadAndSaveRemoteAvatar(this@LoginActivity, avatarUrl)
                }
                val (remoteMeta, rawRecord) = CloudSyncManager.fetchRemoteMetadata(this@LoginActivity)
                if (remoteMeta != null && remoteMeta.updatedAt > 0L && rawRecord != null) {
                    if (hasLocalData) {
                        // Smart non-destructive merge: protects all local days while pulling down cloud days
                        CloudSyncManager.mergeCloudAndLocalData(this@LoginActivity, rawRecord)
                    } else {
                        // Fresh install or clean device with no local data: restore from cloud
                        CloudSyncManager.restoreDataFromCloud(this@LoginActivity)
                    }
                } else {
                    // Fresh cloud account with no existing backup: upload local study data to the account
                    CloudSyncManager.syncDataToCloud(this@LoginActivity, force = true)
                }

                // If user configured goal & timer during onboarding, preserve those settings (while skipping name to avoid mismatch)
                if (intent?.getBooleanExtra("from_onboarding", false) == true &&
                    intent?.getBooleanExtra("onboarding_keep_config", false) == true
                ) {
                    val obFocus = intent.getStringExtra("onboarding_focus")
                    val obHours = intent.getIntExtra("onboarding_daily_hours", 0)
                    val obMode = intent.getStringExtra("onboarding_timer_mode")
                    val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                    val spEdit = sp.edit()
                    if (!obFocus.isNullOrBlank()) {
                        spEdit.putString("user_target_focus", obFocus)
                            .putString("target_exam", obFocus)
                        SubjectTagManager.seedDefaultSubjectsForExam(this@LoginActivity, obFocus)
                    }
                    if (obHours > 0) {
                        val goalSecs = (obHours * 3600L).coerceAtLeast(1800L)
                        GoalHistoryManager.setDailyGoal(this@LoginActivity, goalSecs)
                    }
                    if (!obMode.isNullOrBlank()) {
                        spEdit.putString("timer_mode", obMode)
                            .putString("timerMode", obMode)
                        if (obMode == "COUNTDOWN") {
                            val secs = sp.safeLong("study_interval_minutes", 25L) * 60L
                            spEdit.putLong("focus_countdown_secs", secs)
                                .putLong("focus_remaining_secs", secs)
                        }
                    }
                    spEdit.apply()
                    CloudSyncManager.syncDataToCloud(this@LoginActivity, force = true)
                }
            } catch (e: Exception) {
                Log.e("LoginActivity", "Post-login sync error", e)
            } finally {
                withContext(Dispatchers.Main) {
                    AppToast.show(this@LoginActivity, "Welcome, $name!")
                    proceedToMain()
                }
            }
        }
    }

    private fun exchangeTokenWithSupabase(idToken: String, displayName: String, googleEmail: String, googleAvatarUrl: String? = null) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY

        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            AppToast.show(this, "Cloud sign-in is not configured in this build.", Toast.LENGTH_LONG)
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$supabaseUrl/auth/v1/token?grant_type=id_token")
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Content-Type", "application/json")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.doOutput = true

                val payload = JSONObject().apply {
                    put("provider", "google")
                    put("id_token", idToken)
                }

                conn.outputStream.use { os ->
                    os.write(payload.toString().toByteArray(Charsets.UTF_8))
                }

                val responseCode = conn.responseCode
                if (responseCode in 200..299) {
                    val responseStr = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(responseStr)
                    val accessToken = json.optString("access_token")
                    val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
                    val userObj = json.optJSONObject("user")
                    val metaObj = userObj?.optJSONObject("user_metadata") ?: userObj?.optJSONObject("raw_user_meta_data")
                    val fetchedName = metaObj?.optString("full_name")?.takeIf { it.isNotBlank() }
                        ?: metaObj?.optString("name")?.takeIf { it.isNotBlank() }
                        ?: displayName.takeIf { it.isNotBlank() }
                        ?: googleEmail.substringBefore("@")
                    val email = userObj?.optString("email")?.takeIf { it.isNotBlank() } ?: googleEmail
                    val userId = userObj?.optString("id")?.takeIf { it.isNotBlank() } ?: ""
                    val avatarUrl = metaObj?.optString("avatar_url")?.takeIf { it.isNotBlank() }
                        ?: metaObj?.optString("picture")?.takeIf { it.isNotBlank() }
                        ?: metaObj?.optString("avatar")?.takeIf { it.isNotBlank() }
                        ?: googleAvatarUrl

                    if (accessToken.isNotBlank() && userId.isNotBlank()) {
                        withContext(Dispatchers.Main) {
                            completeLoginAndSync(email, fetchedName, accessToken, userId, avatarUrl, refreshToken)
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            AppToast.show(this@LoginActivity, "Sign-in verification incomplete. Please try again.")
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        AppToast.show(this@LoginActivity, "Sign-in failed (HTTP $responseCode). Please try again.")
                    }
                }
            } catch (e: Exception) {
                Log.e("LoginActivity", "Supabase token exchange error", e)
                withContext(Dispatchers.Main) {
                    AppToast.show(this@LoginActivity, "Network error during sign-in. Please try again.")
                }
            } finally {
                conn?.disconnect()
            }
        }
    }

    private fun handleDeepLink(uri: Uri) {
        if (uri.scheme == "studytimer" && uri.host == "login-callback") {
            val fragment = uri.fragment ?: ""
            val query = uri.query ?: ""
            var accessToken: String? = null
            var refreshToken: String? = null

            // Check fragment (e.g. #access_token=...&refresh_token=...)
            if (fragment.contains("access_token=")) {
                val params = fragment.split("&")
                for (p in params) {
                    if (p.startsWith("access_token=")) {
                        accessToken = try {
                            java.net.URLDecoder.decode(p.substringAfter("access_token="), "UTF-8")
                        } catch (_: Exception) {
                            p.substringAfter("access_token=")
                        }
                    } else if (p.startsWith("refresh_token=")) {
                        refreshToken = try {
                            java.net.URLDecoder.decode(p.substringAfter("refresh_token="), "UTF-8")
                        } catch (_: Exception) {
                            p.substringAfter("refresh_token=")
                        }
                    }
                }
            }

            // Check query parameters (e.g. ?access_token=...)
            if (accessToken.isNullOrBlank() && query.contains("access_token=")) {
                accessToken = uri.getQueryParameter("access_token")
            }
            if (refreshToken.isNullOrBlank() && query.contains("refresh_token=")) {
                refreshToken = uri.getQueryParameter("refresh_token")
            }

            if (!accessToken.isNullOrBlank()) {
                fetchSupabaseProfileAndCompleteLogin(accessToken, refreshToken)
            } else {
                val errorDesc = uri.getQueryParameter("error_description")
                    ?: if (fragment.contains("error_description=")) fragment.substringAfter("error_description=").substringBefore("&") else null
                if (!errorDesc.isNullOrBlank()) {
                    val cleanError = try { java.net.URLDecoder.decode(errorDesc, "UTF-8") } catch (_: Exception) { errorDesc }
                    AppToast.show(this, "Sign-In notice: $cleanError")
                }
            }
        }
    }

    private fun fetchSupabaseProfileAndCompleteLogin(accessToken: String, refreshToken: String? = null) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY

        lifecycleScope.launch(Dispatchers.IO) {
            var userId = ""
            var email = ""
            var name = ""
            var avatarUrl: String? = null

            if (supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
                var conn: HttpURLConnection? = null
                try {
                    val url = URL("$supabaseUrl/auth/v1/user")
                    conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.setRequestProperty("apikey", anonKey)
                    conn.setRequestProperty("Authorization", "Bearer $accessToken")
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000

                    if (conn.responseCode in 200..299) {
                        val responseStr = conn.inputStream.bufferedReader().use { it.readText() }
                        val userObj = JSONObject(responseStr)
                        userId = userObj.optString("id")
                        email = userObj.optString("email")
                        val meta = userObj.optJSONObject("user_metadata") ?: userObj.optJSONObject("raw_user_meta_data")
                        name = meta?.optString("full_name")?.takeIf { it.isNotBlank() }
                            ?: meta?.optString("name")?.takeIf { it.isNotBlank() }
                            ?: email.substringBefore("@")
                        avatarUrl = meta?.optString("avatar_url")?.takeIf { it.isNotBlank() }
                            ?: meta?.optString("picture")?.takeIf { it.isNotBlank() }
                    }
                } catch (e: Exception) {
                    Log.w("LoginActivity", "Failed to fetch user from Supabase auth endpoint", e)
                } finally {
                    conn?.disconnect()
                }
            }

            if (userId.isBlank() || email.isBlank()) {
                withContext(Dispatchers.Main) {
                    AppToast.show(this@LoginActivity, "Sign-in verification failed. Please try again.")
                }
                return@launch
            }
            if (name.isBlank()) name = email.substringBefore("@")

            withContext(Dispatchers.Main) {
                completeLoginAndSync(email, name, accessToken, userId, avatarUrl, refreshToken)
            }
        }
    }

    private fun setupLegalNotice(textView: TextView) {
        val fullText = "By continuing, you agree to our Terms of Service and Privacy Policy."
        val spannable = SpannableStringBuilder(fullText)

        val termsText = "Terms of Service"
        val termsStart = fullText.indexOf(termsText)
        if (termsStart != -1) {
            val termsEnd = termsStart + termsText.length
            spannable.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    openWebUrl("https://studytimer.site/terms.html")
                }
                override fun updateDrawState(ds: TextPaint) {
                    super.updateDrawState(ds)
                    ds.color = Color.parseColor("#818CF8")
                    ds.isUnderlineText = true
                }
            }, termsStart, termsEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        val privacyText = "Privacy Policy"
        val privacyStart = fullText.indexOf(privacyText)
        if (privacyStart != -1) {
            val privacyEnd = privacyStart + privacyText.length
            spannable.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    openWebUrl("https://studytimer.site/privacy.html")
                }
                override fun updateDrawState(ds: TextPaint) {
                    super.updateDrawState(ds)
                    ds.color = Color.parseColor("#818CF8")
                    ds.isUnderlineText = true
                }
            }, privacyStart, privacyEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        textView.text = spannable
        textView.movementMethod = LinkMovementMethod.getInstance()
        textView.highlightColor = Color.TRANSPARENT
    }

    private fun openWebUrl(url: String) {
        try {
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
            customTabsIntent.launchUrl(this, Uri.parse(url))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: Exception) {
                AppToast.show(this, "Could not open browser")
            }
        }
    }

    private fun proceedToMain() {
        AuthManager.setOnboardingCompleted(this)
        if (intent?.getBooleanExtra("from_onboarding", false) == true) {
            setResult(RESULT_OK)
            finish()
            return
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }
}
