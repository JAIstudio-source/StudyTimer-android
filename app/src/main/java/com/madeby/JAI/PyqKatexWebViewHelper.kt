package com.madeby.JAI

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Lightweight offline KaTeX WebView renderer using bundled assets in `assets/katex/`.
 * Also renders `[IMAGE]` placeholders inline using local cached `file://` WebP URIs.
 */
object PyqKatexWebViewHelper {

    /**
     * Converts raw LaTeX/Markdown question text into clean, readable Unicode for
     * lightweight 2-line TextView previews (e.g. inside PyqReportDialogHelper)
     * without spawning dozens of WebViews.
     */
    fun toReadablePreview(raw: String): String {
        if (raw.isBlank()) return ""
        var s = raw
            .replace("[IMAGE]", "[Diagram]")
            .replace("$$", "")
            .replace("$", "")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")
            .replace("\\left", "")
            .replace("\\right", "")

        // Unwrap formatting macros like \text{...}, \mathrm{...}, \mathbf{...}
        val unwrapRegex = Regex("""\\(?:text|mathrm|mathbf|mathit|operatorname)\{([^{}]*)\}""")
        repeat(3) {
            s = unwrapRegex.replace(s) { it.groupValues[1] }
        }

        // Convert \frac{a}{b} -> a/b or (a)/(b)
        val fracRegex = Regex("""\\d?frac\{([^{}]*)\}\{([^{}]*)\}""")
        repeat(3) {
            s = fracRegex.replace(s) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                val nStr = if (num.length <= 2 || !num.contains(' ')) num else "($num)"
                val dStr = if (den.length <= 2 || !den.contains(' ')) den else "($den)"
                "$nStr/$dStr"
            }
        }

        // Convert \sqrt{x} -> √(x)
        val sqrtRegex = Regex("""\\sqrt\{([^{}]*)\}""")
        s = sqrtRegex.replace(s) { "√(${it.groupValues[1].trim()})" }

        // Common LaTeX symbols -> Unicode
        val symbols = listOf(
            "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ",
            "\\Delta" to "Δ", "\\epsilon" to "ε", "\\varepsilon" to "ε",
            "\\theta" to "θ", "\\Theta" to "Θ", "\\lambda" to "λ", "\\Lambda" to "Λ",
            "\\mu" to "μ", "\\nu" to "ν", "\\pi" to "π", "\\rho" to "ρ",
            "\\sigma" to "σ", "\\Sigma" to "Σ", "\\tau" to "τ", "\\phi" to "φ",
            "\\Phi" to "Φ", "\\psi" to "ψ", "\\omega" to "ω", "\\Omega" to "Ω",
            "\\infty" to "∞", "\\times" to "×", "\\cdot" to "·", "\\div" to "÷",
            "\\pm" to "±", "\\mp" to "∓", "\\leq" to "≤", "\\le" to "≤",
            "\\geq" to "≥", "\\ge" to "≥", "\\neq" to "≠", "\\ne" to "≠",
            "\\approx" to "≈", "\\equiv" to "≡", "\\propto" to "∝",
            "\\rightarrow" to "→", "\\to" to "→", "\\leftarrow" to "←",
            "\\Rightarrow" to "⇒", "\\degree" to "°", "^\\circ" to "°", "\\circ" to "°",
            "\\%" to "%", "\\&" to "&", "\\," to " ", "\\;" to " ", "\\quad" to " "
        )
        for ((tex, uni) in symbols) {
            s = s.replace(tex, uni)
        }

        // Clean simple ^{...} and _{...}
        s = Regex("""\^\{([^{}]*)\}""").replace(s) { m ->
            when (m.groupValues[1].trim()) {
                "2" -> "²"
                "3" -> "³"
                "1" -> "¹"
                "0" -> "⁰"
                "-1" -> "⁻¹"
                else -> "^${m.groupValues[1]}"
            }
        }
        s = Regex("""_\{([^{}]*)\}""").replace(s) { m -> "_${m.groupValues[1]}" }

        // Strip remaining Markdown bold/italic/code markers and stray braces
        s = s.replace("**", "").replace("__", "").replace("`", "")
            .replace("{", "").replace("}", "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return s
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createView(
        context: Context,
        rawText: String,
        isDark: Boolean,
        fontSizePx: Int = 15,
        inlineImageUris: List<String> = emptyList()
    ): WebView {
        val webView = WebView(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = WebView.OVER_SCROLL_NEVER
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.loadsImagesAutomatically = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    view?.requestLayout()
                    view?.postInvalidate()
                    view?.postDelayed({
                        if (view.isAttachedToWindow) {
                            view.requestLayout()
                            view.invalidate()
                        }
                    }, 120L)
                }
            }
        }

        val textColor = if (isDark) "#F1F5F9" else "#0F172A"
        val mutedBorder = if (isDark) "rgba(148,163,184,0.22)" else "rgba(15,23,42,0.14)"
        val headerBg = if (isDark) "rgba(148,163,184,0.10)" else "rgba(15,23,42,0.05)"
        val codeBg = if (isDark) "rgba(148,163,184,0.16)" else "rgba(15,23,42,0.08)"
        var htmlBody = formatMarkdownPreservingMath(rawText)

        var imgIdx = 0
        while (htmlBody.contains("[IMAGE]")) {
            val uri = inlineImageUris.getOrNull(imgIdx)
            imgIdx++
            val replacement = if (uri != null) {
                "<img src=\"${escapeAttr(uri)}\" class=\"inline-eq\"/>"
            } else {
                "<span style=\"opacity:0.65;font-style:italic\">[Diagram]</span>"
            }
            htmlBody = htmlBody.replaceFirst("[IMAGE]", replacement)
        }

        if (imgIdx < inlineImageUris.size) {
            val extra = StringBuilder("<div class=\"extra-diagrams\">")
            for (i in imgIdx until inlineImageUris.size) {
                extra.append("<img src=\"${escapeAttr(inlineImageUris[i])}\" class=\"block-diag\"/>")
            }
            extra.append("</div>")
            htmlBody += extra.toString()
        }

        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
              <link rel="stylesheet" href="katex.min.css"/>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  padding: 2px 0;
                  background: transparent;
                  color: $textColor;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  font-size: ${fontSizePx}px;
                  line-height: 1.6;
                  word-wrap: break-word;
                  overflow-x: auto;
                }
                img.inline-eq {
                  vertical-align: middle;
                  max-width: 100%;
                  max-height: 44px;
                  width: auto;
                  height: auto;
                  background: #ffffff;
                  border-radius: 5px;
                  padding: 2px 4px;
                  margin: 2px 3px;
                }
                .extra-diagrams {
                  margin-top: 8px;
                  display: flex;
                  flex-direction: column;
                  align-items: center;
                  gap: 8px;
                }
                img.block-diag {
                  display: block;
                  max-width: 100%;
                  max-height: 185px;
                  width: auto;
                  height: auto;
                  background: #ffffff;
                  border-radius: 8px;
                  padding: 6px;
                  margin: 8px auto;
                }
                .katex-display {
                  overflow-x: auto;
                  overflow-y: hidden;
                  padding: 4px 0;
                  margin: 6px 0;
                }
                h3.md-h {
                  font-size: 1.05em;
                  font-weight: 700;
                  margin: 12px 0 6px 0;
                }
                h4.md-h {
                  font-size: 0.98em;
                  font-weight: 700;
                  margin: 10px 0 4px 0;
                }
                ul.md-list, ol.md-list {
                  margin: 4px 0 8px 0;
                  padding-left: 18px;
                }
                ul.md-list li, ol.md-list li {
                  margin: 3px 0;
                }
                .md-table-wrap {
                  overflow-x: auto;
                  margin: 8px 0;
                }
                table.md-table {
                  width: 100%;
                  border-collapse: collapse;
                  font-size: 0.92em;
                }
                table.md-table th, table.md-table td {
                  border: 1px solid $mutedBorder;
                  padding: 6px 8px;
                  text-align: left;
                  vertical-align: top;
                }
                table.md-table th {
                  background: $headerBg;
                  font-weight: 700;
                }
                code.md-code {
                  background: $codeBg;
                  padding: 1px 4px;
                  border-radius: 4px;
                  font-size: 0.92em;
                }
              </style>
            </head>
            <body>
              <div id="content">$htmlBody</div>
              <script src="katex.min.js"></script>
              <script src="auto-render.min.js"></script>
              <script>
                try {
                  renderMathInElement(document.getElementById('content'), {
                    delimiters: [
                      {left: '$$', right: '$$', display: true},
                      {left: '$', right: '$', display: false},
                      {left: '\\(', right: '\\)', display: false},
                      {left: '\\[', right: '\\]', display: true}
                    ],
                    throwOnError: false
                  });
                } catch (e) {}
                (function() {
                  var imgs = document.querySelectorAll('#content img');
                  function adjustImg(img) {
                    if (!img.naturalWidth || !img.naturalHeight) return;
                    if (img.naturalHeight >= 90) {
                      img.className = 'block-diag';
                      img.style.height = '';
                      img.style.maxHeight = '185px';
                    } else if (img.className === 'inline-eq') {
                      var scaledH = Math.min(Math.max(Math.round(img.naturalHeight * 0.65), 18), 38);
                      img.style.height = scaledH + 'px';
                      img.style.width = 'auto';
                    }
                  }
                  imgs.forEach(function(img) {
                    if (img.complete) adjustImg(img);
                    else img.addEventListener('load', function() { adjustImg(img); });
                  });
                })();
              </script>
            </body>
            </html>
        """.trimIndent()

        webView.loadDataWithBaseURL(
            "file:///android_asset/katex/",
            html,
            "text/html",
            "utf-8",
            null
        )
        return webView
    }

    private fun formatMarkdownPreservingMath(rawText: String): String {
        val mathBlocks = ArrayList<String>()
        val mathRegex = Regex("""\$\$[\s\S]*?\$\$|\\\[[\s\S]*?\\\]|\\\([\s\S]*?\\\)|\$(?!\s)([^$\n]*?)(?<!\s)\$""")
        val masked = mathRegex.replace(rawText) { match ->
            val idx = mathBlocks.size
            mathBlocks.add(escapeHtml(match.value))
            "@@MATH_${idx}@@"
        }

        val escaped = escapeHtml(masked)
        val lines = escaped.replace("\r\n", "\n").split('\n')
        val out = StringBuilder()
        var i = 0

        fun inlineMd(s: String): String {
            var res = s
            res = res.replace(Regex("""`([^`\n]+)`""")) { "<code class=\"md-code\">${it.groupValues[1]}</code>" }
            res = res.replace(Regex("""\*\*([^*\n]+)\*\*""")) { "<strong>${it.groupValues[1]}</strong>" }
            res = res.replace(Regex("""(?<!\*)\*([^*\n]+)\*(?!\*)""")) { "<em>${it.groupValues[1]}</em>" }
            return res
        }

        fun isTableRow(line: String): Boolean {
            val t = line.trim()
            return t.startsWith("|") && t.endsWith("|") && t.count { it == '|' } >= 2
        }

        fun isSeparatorRow(line: String): Boolean {
            val t = line.trim().removePrefix("|").removeSuffix("|")
            val cells = t.split("|")
            return cells.isNotEmpty() && cells.all { it.trim().matches(Regex("""^:?-{2,}:?$""")) }
        }

        fun splitCells(line: String): List<String> =
            line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // Markdown table block
            if (isTableRow(trimmed)) {
                val rows = ArrayList<List<String>>()
                var hasHeader = false
                while (i < lines.size && isTableRow(lines[i].trim())) {
                    val cur = lines[i].trim()
                    if (rows.size == 1 && isSeparatorRow(cur)) {
                        hasHeader = true
                    } else if (!isSeparatorRow(cur)) {
                        rows.add(splitCells(cur))
                    }
                    i++
                }
                out.append("<div class=\"md-table-wrap\"><table class=\"md-table\">")
                rows.forEachIndexed { rIdx, cells ->
                    if (rIdx == 0 && hasHeader) {
                        out.append("<thead><tr>")
                        cells.forEach { out.append("<th>").append(inlineMd(it)).append("</th>") }
                        out.append("</tr></thead><tbody>")
                    } else {
                        if (rIdx == 0) out.append("<tbody>")
                        out.append("<tr>")
                        cells.forEach { out.append("<td>").append(inlineMd(it)).append("</td>") }
                        out.append("</tr>")
                    }
                }
                if (rows.isNotEmpty()) out.append("</tbody>")
                out.append("</table></div>")
                continue
            }

            // Headings
            when {
                trimmed.startsWith("### ") -> {
                    out.append("<h4 class=\"md-h\">").append(inlineMd(trimmed.removePrefix("### "))).append("</h4>")
                    i++
                    continue
                }
                trimmed.startsWith("## ") || trimmed.startsWith("# ") -> {
                    val content = if (trimmed.startsWith("## ")) trimmed.removePrefix("## ") else trimmed.removePrefix("# ")
                    out.append("<h3 class=\"md-h\">").append(inlineMd(content)).append("</h3>")
                    i++
                    continue
                }
            }

            // Unordered list
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                out.append("<ul class=\"md-list\">")
                while (i < lines.size) {
                    val lt = lines[i].trim()
                    if (lt.startsWith("- ") || lt.startsWith("* ")) {
                        out.append("<li>").append(inlineMd(lt.substring(2))).append("</li>")
                        i++
                    } else break
                }
                out.append("</ul>")
                continue
            }

            // Ordered list
            if (trimmed.matches(Regex("""^\d+\.\s+.*"""))) {
                out.append("<ol class=\"md-list\">")
                while (i < lines.size) {
                    val lt = lines[i].trim()
                    val m = Regex("""^\d+\.\s+(.*)""").matchEntire(lt)
                    if (m != null) {
                        out.append("<li>").append(inlineMd(m.groupValues[1])).append("</li>")
                        i++
                    } else break
                }
                out.append("</ol>")
                continue
            }

            // Plain line
            if (trimmed.isEmpty()) {
                if (out.isNotEmpty() && !out.endsWith("<br/>") && !out.endsWith("</h3>") && !out.endsWith("</h4>") && !out.endsWith("</div>") && !out.endsWith("</ul>") && !out.endsWith("</ol>")) {
                    out.append("<br/>")
                }
            } else {
                out.append(inlineMd(line))
                if (i + 1 < lines.size) out.append("<br/>")
            }
            i++
        }

        var result = out.toString()
        for (idx in mathBlocks.indices) {
            result = result.replace("@@MATH_${idx}@@", mathBlocks[idx])
        }
        return result
    }

    private fun escapeAttr(text: String): String =
        text.replace("\"", "&quot;").replace("'", "&#39;")

    private fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&#39;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
