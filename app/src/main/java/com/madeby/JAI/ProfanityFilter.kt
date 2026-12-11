package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.regex.Pattern

object ProfanityFilter {
    private const val TAG = "ProfanityFilter"
    private const val PREFS_NAME = "StudyTimerPrefs"
    private const val KEY_REMOTE_BLOCKED_TERMS = "__remote_blocked_terms__"
    private const val KEY_LOCAL_BLOCKED_TERMS = "__local_blocked_terms__"
    private const val KEY_LAST_SYNC_MS = "__blocked_terms_last_sync_ms__"
    private const val SYNC_COOLDOWN_MS = 15 * 60 * 1000L

    @Volatile
    private var dynamicBlockedTerms: Set<String> = emptySet()

    private val VULGAR_HINDI_WORDS = listOf(
        "आंड़","आंड","आँड","बहनचोद","बेहेनचोद","भेनचोद","बकचोद","बकचोदी","बेवड़ा","बेवड़े",
        "बेवकूफ","भड़ुआ","भड़वा","भोसड़ा","भोसड़ीके","भोसड़ीकी","भोसड़ीवाला","भोसड़ीवाले",
        "भोसरचोदल","भोसदचोद","भोसड़ाचोदल","भोसड़ाचोद","बब्बे","बूबे","बुर","चरसी","चूचे",
        "चूची","चुची","चोद","चुदने","चुदवा","चुदवाने","चूत","चूतिया","चुटिया","चूतिये",
        "चुत्तड़","चूत्तड़","दलाल","दलले","फट्टू","गधा","गधे","गधालंड","गांड","गांडू",
        "गंडफट","गंडिया","गंडिये","गू","गोटे","हग","हग्गू","हगने","हरामी","हरामजादा",
        "हरामज़ादा","हरामजादे","हरामज़ादे","हरामखोर","झाट","झाटू","कुत्ता","कुत्ते","कुतिया",
        "कुत्ती","लेंडी","लोड़े","लौड़े","लौड़ा","लोड़ा","लौडा","लिंग","लोडा","लोडे","लंड",
        "लौंडा","लौंडे","लौंडी","लौंडिया","लुल्ली","मार","मारो","मारूंगा","मादरचोद","मादरचूत",
        "मादरचुत","मम्मे","मूत","मुत","मूतने","मुतने","मूठ","मुठ","नुननी","नुननु","पाजी",
        "पेसाब","पेशाब","पिल्ला","पिल्ले","पिसाब","पोरकिस्तान","रांड","रंडी","सुअर","सूअर",
        "टट्टे","टट्टी","उल्लू"
    )

    private val VULGAR_HINGLISH_WORDS = hashSetOf(
        "aad","aand","bahenchod","behenchod","bhenchod","bhenchodd","bc","bakchod","bakchodd",
        "bakchodi","bevda","bewda","bevdey","bewday","bevakoof","bevkoof","bevkuf","bewakoof",
        "bewkoof","bewkuf","bhadua","bhaduaa","bhadva","bhadvaa","bhadwa","bhadwaa","bhosada",
        "bhosda","bhosdaa","bhosdike","bhonsdike","bsdk","bhosdiki","bhosdiwala","bhosdiwale",
        "bhosadchodal","bhosadchod","babbe","babbey","bube","bubey","bur","burr","buurr","buur",
        "charsi","chooche","choochi","chuchi","chhod","chod","chodd","chudne","chudney","chudwa",
        "chudwaa","chudwane","chudwaane","choot","chut","chute","chutia","chutiya","chutiye",
        "chuttad","chutad","dalaal","dalal","dalle","dalley","fattu","gadha","gadhe","gadhalund",
        "gaand","gand","gandu","gaandu","gandfat","gandfut","gandiya","gandiye","goo","gu","gote","gotey",
        "gotte","hag","haggu","hagne","hagney","harami","haramjada","haraamjaada","haramzyada",
        "haraamzyaada","haraamjaade","haraamzaade","haraamkhor","haramkhor","jhat","jhaat","jhaatu",
        "jhatu","kutta","kutte","kuttey","kutia","kutiya","kuttiya","kutti","landi","landy",
        "laude","laudey","laura","lora","lauda","ling","loda","lode","lund","launda","lounde",
        "laundey","laundi","loundi","laundiya","loundiya","lulli","maar","maro","marunga","madarchod",
        "madarchodd","madarchood","madarchoot","madarchut","mc","mamme","mammey","moot","mut",
        "mootne","mutne","mooth","muth","nunni","nunnu","paaji","paji","pesaab","pesab","peshaab",
        "peshab","pilla","pillay","pille","pilley","pisaab","pisab","pkmkb","porkistan","raand",
        "rand","randi","randy","suar","tatte","tatti","tatty","ullu","tmkc","mkb","bkl","randwa",
        "saala","kamina","kaminey"
    )

    private val VULGAR_ENGLISH_WORDS = hashSetOf(
        "fuck", "fucking", "fucked", "fucker", "fuckers", "shit", "bitch", "bitches",
        "asshole", "bastard", "cunt", "dick", "pussy", "whore", "slut", "nigger", "nigga",
        "faggot", "cock", "penis", "vagina", "boobs", "boob", "tits", "tit", "dildo",
        "porn", "porno", "pornography", "sex", "sexy", "nude", "nudes", "hitler", "nazi",
        "terrorist", "suicide", "murder", "rape", "rapist"
    )

    private val VULGAR_ENGLISH_REGEX = Pattern.compile(
        "\\b(f+[u*@_.-]*c+k+|s+h+[i*@_.-]*t+|b+[i*@_.-]*t+c+h+|a+s+s+h+o+l+e+|d+[i*@_.-]*c+k+|p+u+s+s+y+|c+u+n+t+|w+h+o+r+e+|s+l+u+t+|n+[i*@_.-]*g+g+[a*e*r*]*|f+a+g+g*o*t*|r+e+t+a+r+d+|b+a+s+t+a+r+d+|p+o+r+n+|b+o+o+b+s+|t+i+t+s+|d+i+l+d+o+)\\b",
        Pattern.CASE_INSENSITIVE
    )

    private val LEET_REPLACEMENTS = mapOf(
        '0' to 'o',
        '1' to 'i',
        '3' to 'e',
        '4' to 'a',
        '@' to 'a',
        '$' to 's',
        '5' to 's',
        '7' to 't',
        '+' to 't',
        '!' to 'i'
    )

    data class CheckResult(
        val isClean: Boolean,
        val sanitizedText: String,
        val reason: String? = null
    )

    /**
     * General profanity scanner returns true if rawText contains vulgar / inappropriate words
     */
    fun hasProfanity(rawText: String?): Boolean {
        if (rawText.isNullOrBlank()) return false
        val trimmed = rawText.trim()

        // 1. Direct Devanagari check
        for (w in VULGAR_HINDI_WORDS) {
            if (trimmed.contains(w)) return true
        }

        // 2. English Regex Pattern Check
        if (VULGAR_ENGLISH_REGEX.matcher(trimmed).find()) return true

        // 3. Normalized Text & Leet Translation
        val normalized = normalizeText(trimmed)
        if (VULGAR_ENGLISH_REGEX.matcher(normalized).find()) return true

        // 4. Token & Compact checks
        val tokens = normalized.split(Regex("[^a-zA-Z0-9]+")).filter { it.isNotBlank() }
        for (token in tokens) {
            if (VULGAR_HINGLISH_WORDS.contains(token) || VULGAR_ENGLISH_WORDS.contains(token)) {
                return true
            }
        }

        // 5. Acronym / Substring checks
        val compact = normalized.filter { it.isLetterOrDigit() }
        for (word in VULGAR_HINGLISH_WORDS) {
            if (word.length >= 4 && compact.contains(word)) return true
        }
        for (word in VULGAR_ENGLISH_WORDS) {
            if (word.length >= 4 && compact.contains(word)) return true
        }

        // 6. Admin-blocked terms (synced from Supabase blocked_terms + per-user overrides)
        val blocked = dynamicBlockedTerms
        if (blocked.isNotEmpty()) {
            val lowerTrimmed = trimmed.lowercase(Locale.ROOT)
            for (term in blocked) {
                if (term.isBlank()) continue
                if (lowerTrimmed == term || tokens.contains(term)) return true
                val normTerm = normalizeText(term).filter { it.isLetterOrDigit() }
                if (normTerm.length >= 4 && compact.contains(normTerm)) return true
            }
        }

        return false
    }

    fun loadLocalBlockedTerms(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val remote = prefs.getStringSet(KEY_REMOTE_BLOCKED_TERMS, emptySet()) ?: emptySet()
            val local = prefs.getStringSet(KEY_LOCAL_BLOCKED_TERMS, emptySet()) ?: emptySet()
            dynamicBlockedTerms = (remote + local).map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load local blocked terms", e)
        }
    }

    fun addLocalBlockedTerm(context: Context, term: String) {
        val clean = term.trim().lowercase(Locale.ROOT)
        if (clean.isBlank()) return
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val current = HashSet(prefs.getStringSet(KEY_LOCAL_BLOCKED_TERMS, emptySet()) ?: emptySet())
            if (current.add(clean)) {
                prefs.edit().putStringSet(KEY_LOCAL_BLOCKED_TERMS, current).apply()
            }
            loadLocalBlockedTerms(context)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to add local blocked term", e)
        }
    }

    suspend fun syncBlockedTerms(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        loadLocalBlockedTerms(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastSync = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        if (!force && (now - lastSync) < SYNC_COOLDOWN_MS) return@withContext

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return@withContext

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$supabaseUrl/rest/v1/blocked_terms?select=term")
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 5000
            conn.readTimeout = 5000

            if (conn.responseCode in 200..299) {
                val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(resp)
                val remoteSet = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val term = arr.optJSONObject(i)?.optString("term", "")?.trim()?.lowercase(Locale.ROOT)
                    if (!term.isNullOrBlank()) remoteSet.add(term)
                }
                prefs.edit()
                    .putStringSet(KEY_REMOTE_BLOCKED_TERMS, remoteSet)
                    .putLong(KEY_LAST_SYNC_MS, now)
                    .apply()
                loadLocalBlockedTerms(context)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: failed to sync blocked_terms", e)
        } finally {
            conn?.disconnect()
        }
    }

    fun checkName(rawText: String?): CheckResult {
        if (rawText.isNullOrBlank()) {
            return CheckResult(isClean = false, sanitizedText = "", reason = "Display name cannot be empty.")
        }
        val trimmed = rawText.trim()
        if (trimmed.length < 2) {
            return CheckResult(isClean = false, sanitizedText = trimmed, reason = "Display name must be at least 2 characters.")
        }
        if (trimmed.length > 30) {
            return CheckResult(isClean = false, sanitizedText = trimmed.take(30), reason = "Display name cannot exceed 30 characters.")
        }
        if (hasProfanity(trimmed)) {
            return CheckResult(
                isClean = false,
                sanitizedText = trimmed,
                reason = "Display name contains inappropriate or prohibited words 🛡️"
            )
        }
        return CheckResult(isClean = true, sanitizedText = trimmed)
    }

    fun checkSubjectName(rawText: String?): CheckResult {
        if (rawText.isNullOrBlank()) {
            return CheckResult(isClean = false, sanitizedText = "", reason = "Subject name cannot be empty.")
        }
        val trimmed = rawText.trim()
        if (trimmed.length > 25) {
            return CheckResult(isClean = false, sanitizedText = trimmed.take(25), reason = "Subject name cannot exceed 25 characters.")
        }
        if (hasProfanity(trimmed)) {
            return CheckResult(
                isClean = false,
                sanitizedText = trimmed,
                reason = "Subject name contains inappropriate or prohibited words 🛡️"
            )
        }
        return CheckResult(isClean = true, sanitizedText = trimmed)
    }

    private fun normalizeText(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        val sb = StringBuilder()
        for (ch in lower) {
            val rep = LEET_REPLACEMENTS[ch]
            if (rep != null) {
                sb.append(rep)
            } else if (ch.isLetterOrDigit() || ch == ' ') {
                sb.append(ch)
            }
        }
        return sb.toString()
    }
}
