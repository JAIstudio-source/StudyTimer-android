package com.madeby.JAI

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView

/**
 * Lightweight offline KaTeX WebView renderer using bundled assets in `assets/katex/`.
 * Also renders `[IMAGE]` placeholders inline using local cached `file://` WebP URIs.
 */
object PyqKatexWebViewHelper {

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
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.loadsImagesAutomatically = true
        }

        val textColor = if (isDark) "#F1F5F9" else "#0F172A"
        var htmlBody = escapeHtml(rawText).replace("\n", "<br/>")

        var imgIdx = 0
        while (htmlBody.contains("[IMAGE]")) {
            val uri = inlineImageUris.getOrNull(imgIdx)
            imgIdx++
            val replacement = if (uri != null) {
                "<img src=\"${escapeAttr(uri)}\" class=\"inline-eq\"/>"
            } else {
                ""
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
