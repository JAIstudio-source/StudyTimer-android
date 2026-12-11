package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lets students report a broken/incorrect PYQ question to Supabase `pyq_question_reports`.
 */
object PyqQuestionReportHelper {
    private const val TAG = "PyqQuestionReportHelper"

    private val reasons = listOf(
        "Missing / Broken Options",
        "Wrong Answer",
        "Diagram / Formatting Issue",
        "Wrong Chapter / Topic",
        "Other"
    )

    fun showReportDialog(
        host: MainActivity,
        examId: String,
        subjectName: String,
        chapterName: String,
        question: PyqBankQuestion
    ) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val sheetBg = if (isDark) 0xFF0F111A.toInt() else 0xFFFFFFFF.toInt()
        val cardBg = if (isDark) 0xFF171A24.toInt() else 0xFFF8FAFC.toInt()
        val elevatedBg = if (isDark) 0xFF1E2230.toInt() else 0xFFF1F5F9.toInt()
        val strokeColor = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()

        fun dp(v: Int): Int = host.dp(v)

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(sheetBg)
                setStroke(dp(1), if (isDark) 0x33FFFFFF.toInt() else 0x40CBD5E1.toInt())
            }
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }

        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val titleCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(host).apply {
            text = "REPORT QUESTION"
            textSize = 11f
            letterSpacing = 0.14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
        })
        titleCol.addView(TextView(host).apply {
            text = "${question.id} • $chapterName"
            textSize = 15.5f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
            setPadding(0, dp(2), 0, 0)
        })
        headerRow.addView(titleCol)
        headerRow.addView(
            PyqUiPolish.makeCircleIconButton(
                host = host,
                symbol = "✕",
                tint = subColor,
                bgColor = elevatedBg,
                strokeColor = strokeColor,
                contentDesc = "Close"
            ) { dialog.dismiss() }
        )
        root.addView(headerRow)

        var selectedReason = reasons.first()
        val chipsContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }
        fun renderReasons() {
            chipsContainer.removeAllViews()
            for (reason in reasons) {
                val active = reason == selectedReason
                chipsContainer.addView(TextView(host).apply {
                    text = reason
                    textSize = 13f
                    typeface = theme.getAppTypeface(isBold = active)
                    setTextColor(if (active) ThemeCoordinator.getContrastColor(primary) else textColor)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (active) primary else cardBg)
                        if (!active) setStroke(dp(1), strokeColor)
                    }
                    setPaddingRelative(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(8)
                    }
                    PyqUiPolish.attachPressScale(this)
                    setOnClickListener {
                        selectedReason = reason
                        renderReasons()
                    }
                })
            }
        }
        renderReasons()
        root.addView(chipsContainer)

        val noteInput = EditText(host).apply {
            hint = "Optional details (e.g. option C is missing)"
            setHintTextColor(subColor)
            setTextColor(textColor)
            textSize = 13f
            maxLines = 3
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(cardBg)
                setStroke(dp(1), strokeColor)
            }
            setPaddingRelative(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(16)
            }
        }
        root.addView(noteInput)

        val submitBtn = Button(host).apply {
            text = "Submit Report"
            textSize = 14f
            isAllCaps = false
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(primary)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
            PyqUiPolish.attachPressScale(this)
            setOnClickListener {
                isEnabled = false
                text = "Submitting..."
                val note = noteInput.text?.toString()?.trim().orEmpty()
                host.lifecycleScope.launch {
                    val ok = submitReport(
                        context = host,
                        examId = examId,
                        subjectName = subjectName,
                        chapterName = chapterName,
                        questionId = question.id,
                        reason = selectedReason,
                        note = note
                    )
                    if (ok) {
                        AppToast.show(host, "Thanks! Question reported.")
                        dialog.dismiss()
                    } else {
                        isEnabled = true
                        text = "Submit Report"
                        AppToast.show(host, "Could not send report. Check your connection.")
                    }
                }
            }
        }
        root.addView(submitBtn)

        FontStyleManager.applyRecursively(root)
        dialog.setContentView(root)
        dialog.window?.let { win ->
            win.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (host.resources.displayMetrics.widthPixels * 0.90f).toInt()
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    suspend fun submitReport(
        context: Context,
        examId: String,
        subjectName: String,
        chapterName: String,
        questionId: String,
        reason: String,
        note: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return@withContext false

        val reporterId = AuthManager.getUserId(context)?.trim()?.takeIf { it.isNotBlank() } ?: "guest"
        val cleanQid = questionId.trim()
        val cleanReason = reason.trim().take(120)
        if (cleanQid.isBlank() || cleanReason.isBlank()) return@withContext false

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$supabaseUrl/rest/v1/pyq_question_reports")
            val authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
            val body = JSONObject().apply {
                put("reporter_id", reporterId)
                put("exam_id", examId.trim())
                put("subject_name", subjectName.trim().take(80))
                put("chapter_name", chapterName.trim().take(120))
                put("question_id", cleanQid)
                put("reason", cleanReason)
                put("note", note.trim().take(300))
            }.toString()

            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Prefer", "return=minimal")
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            return@withContext code in 200..299
        } catch (e: Exception) {
            Log.w(TAG, "Failed to submit PYQ question report", e)
            return@withContext false
        } finally {
            conn?.disconnect()
        }
    }
}
