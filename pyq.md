# PYQ System Audit & Fix Plan

## 1. Tapping an Option Multiple Times Fails to Mark the Answer (Critical)
- **Root Cause:** In `app/src/main/java/com/madeby/JAI/PyqPracticeSessionHelper.kt` (`L554–596`), `optCard` (`LinearLayout`) has `isClickable = true` and `setOnClickListener`, but its child `optTextHolder` contains a `WebView` whenever the option has LaTeX (`$` or `\`) or `[IMAGE]` (`makeRichTextView` at `L266–278`). Android's `WebView` consumes touch events (`onTouchEvent` returns `true`), so taps on the option text/formula never reach `optCard`'s `OnClickListener`—only taps on the `28dp` letter badge or outer `12dp` padding register.
- **Fix:**
  - Subclass `LinearLayout` for `optCard` (or `optTextHolder`) and override `onInterceptTouchEvent(ev: MotionEvent): Boolean = true` so `optCard` intercepts all touch events before they reach the child `WebView`.

## 2. Question Showing Only 1 Option or Blank Options
- **Root Cause A (Image-only options stripped to blank):** In `PyqPracticeSessionHelper.kt` (`L595`), `makeRichTextView(q.opts[i], 14)` (`L266–278`) calls `PyqKatexWebViewHelper.createView(host, raw, isDark, fontSize)` **without** passing `inlineImageUris`. When an option contains `[IMAGE]`, `PyqKatexWebViewHelper.kt` (`L44–51`) replaces `[IMAGE]` with `""`, leaving the option blank.
- **Root Cause B (WebView height collapse):** `PyqKatexWebViewHelper.kt` (`L29–32`) creates `WebView` with `LayoutParams(MATCH_PARENT, WRAP_CONTENT)` inside a `ScrollView` → `LinearLayout`, which can collapse or mismeasure height before KaTeX/images finish rendering.
- **Root Cause C (Source JSON):** `PyqBankRepository.parseChapterQuestions` (`PyqBankRepository.kt:241–244`) reads all elements of `qObj.optJSONArray("opts")` without filtering; if a question in `dist/` only has 1 option, it comes from the dataset itself.
- **Fix:**
  - Pass `inlineImageUris` into `makeRichTextView` (or use `appendRichBlock` for options) so `[IMAGE]` placeholders in options render properly.
  - Ensure `WebView` height updates cleanly after KaTeX/image load (e.g., `postInvalidate()` / `requestLayout()` on `onPageFinished`).
  - Audit `dist/jee_main/` and `dist/neet/` for any questions with `< 4` options (non-numerical).

## 3. No Result Screen / Summary for Test Mode PYQ
- **Root Cause:** In `PyqPracticeSessionHelper.kt` (`L326–375`, `L462–516`):
  - In Test mode (`instantFeedback == false`), `showSolutionCard()` returns early, so no feedback is shown during the test.
  - On finish, `finalizeAndExit()` only builds a `PyqSessionRecord` with **timing/lap data** (`PyqQuestionLap`) and passes it to `PyqReportDialogHelper.show(host, savedRecord)`.
  - `PyqReportDialogHelper.kt` (`L28–419`) only renders a **time & pace report** (total time, avg/question, fastest/slowest lap)—it has **no score, accuracy %, correct/incorrect/unattempted breakdown, or question-by-question answer/solution review**.
  - If `recordedLaps.isEmpty()`, `savedRecord` is `null` (`L367–374`) and `finalizeAndExit()` exits with no summary at all.
- **Fix:**
  - Pass `questions`, `selectedAnswers`, `enteredNumericalAnswers`, and `instantFeedback` into `PyqReportDialogHelper.show` (or a dedicated Test Result dialog).
  - Display: **Score**, **Accuracy %**, **Correct / Incorrect / Unattempted** counts, and a **Question-by-Question Review** list showing user's answer, correct answer, and solution.

## 4. Performance & State Polish
- **KaTeX WebView Lag (`PyqKatexWebViewHelper.kt:35`):** `settings.cacheMode = WebSettings.LOAD_NO_CACHE` combined with creating a brand-new `WebView` for every question and option reloads `katex.min.css`, `katex.min.js`, and `auto-render.min.js` on every question switch. Switch to `LOAD_DEFAULT` / `LOAD_CACHE_ELSE_NETWORK` for local assets.
- **Async Image Attach After Navigation (`PyqPracticeSessionHelper.kt:259–263`):** `appendRichBlock` mutates `holder` inside `lifecycleScope.launch` without checking `holder.isAttachedToWindow` (fast Next/Prev taps can attach a `WebView` to a detached view).
- **Dead Code (`PyqPracticeSessionHelper.kt:67`):** Remove unused `var currentQuestionSecs = 0L`.
