package com.madeby.JAI

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches and caches chapter-wise PYQ JSON files and WebP diagrams from Supabase Storage
 * (`pyq-bank` public bucket) to keep server load minimal and enable offline practice.
 */
object PyqBankRepository {
    private const val BUCKET_BASE_PATH = "storage/v1/object/public/pyq-bank/jee_main"
    private const val CACHE_DIR_NAME = "pyq_cache/jee_main"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    private fun baseUrl(): String {
        val supa = BuildConfig.SUPABASE_URL.trimEnd('/')
        return "$supa/$BUCKET_BASE_PATH"
    }

    private fun cacheRoot(context: Context): File =
        File(context.filesDir, CACHE_DIR_NAME).apply { mkdirs() }

    fun isChapterCached(context: Context, chapterFile: String): Boolean {
        val f = File(cacheRoot(context), chapterFile)
        return f.exists() && f.length() > 10L
    }

    suspend fun fetchIndex(context: Context, forceRefresh: Boolean = false): Result<PyqBankIndex> =
        withContext(Dispatchers.IO) {
            try {
                val cached = File(cacheRoot(context), "index.json")
                if (!forceRefresh && cached.exists() && cached.length() > 10L) {
                    return@withContext Result.success(parseIndex(cached.readText()))
                }
                val oldVersion = if (cached.exists()) {
                    try { parseIndex(cached.readText()).version } catch (_: Exception) { 0 }
                } else 0
                val raw = downloadText("${baseUrl()}/index.json")
                val parsed = parseIndex(raw)
                if (oldVersion > 0 && parsed.version > oldVersion) {
                    cacheRoot(context).deleteRecursively()
                }
                cached.parentFile?.mkdirs()
                cached.writeText(raw)
                Result.success(parsed)
            } catch (e: Exception) {
                val cached = File(cacheRoot(context), "index.json")
                if (cached.exists() && cached.length() > 10L) {
                    try {
                        return@withContext Result.success(parseIndex(cached.readText()))
                    } catch (_: Exception) {
                    }
                }
                Result.failure(e)
            }
        }

    suspend fun fetchChapterQuestions(
        context: Context,
        chapterFile: String,
        forceRefresh: Boolean = false
    ): Result<List<PyqBankQuestion>> = withContext(Dispatchers.IO) {
        try {
            val cached = File(cacheRoot(context), chapterFile)
            if (!forceRefresh && cached.exists() && cached.length() > 10L) {
                return@withContext Result.success(parseChapterQuestions(cached.readText()))
            }
            val raw = downloadText("${baseUrl()}/$chapterFile")
            val parsed = parseChapterQuestions(raw)
            cached.parentFile?.mkdirs()
            cached.writeText(raw)
            Result.success(parsed)
        } catch (e: Exception) {
            val cached = File(cacheRoot(context), chapterFile)
            if (cached.exists() && cached.length() > 10L) {
                try {
                    return@withContext Result.success(parseChapterQuestions(cached.readText()))
                } catch (_: Exception) {
                }
            }
            Result.failure(e)
        }
    }

    suspend fun ensureDiagramFiles(context: Context, relativeImagePaths: List<String>): List<String> =
        withContext(Dispatchers.IO) {
            if (relativeImagePaths.isEmpty()) return@withContext emptyList()
            coroutineScope {
                relativeImagePaths.map { rel ->
                    async {
                        try {
                            val cached = File(cacheRoot(context), "images/$rel")
                            if (!cached.exists() || cached.length() == 0L) {
                                val bytes = downloadBytes("${baseUrl()}/images/$rel")
                                cached.parentFile?.mkdirs()
                                cached.writeBytes(bytes)
                            }
                            if (cached.exists() && cached.length() > 0L) cached.toURI().toString() else null
                        } catch (_: Exception) {
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        }

    suspend fun prefetchQuestions(context: Context, questions: List<PyqBankQuestion>) {
        val allPaths = questions
            .flatMap { it.qImgs + it.solImgs }
            .distinct()
        if (allPaths.isNotEmpty()) {
            ensureDiagramFiles(context, allPaths)
        }
    }

    suspend fun loadDiagramBitmap(context: Context, relativeImagePath: String): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                val cached = File(cacheRoot(context), "images/$relativeImagePath")
                if (cached.exists() && cached.length() > 0L) {
                    BitmapFactory.decodeFile(cached.absolutePath)?.let { return@withContext it }
                }
                val bytes = downloadBytes("${baseUrl()}/images/$relativeImagePath")
                cached.parentFile?.mkdirs()
                cached.writeBytes(bytes)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) {
                null
            }
        }

    private fun downloadText(urlStr: String): String {
        val bytes = downloadBytes(urlStr)
        return bytes.toString(Charsets.UTF_8)
    }

    private fun downloadBytes(urlStr: String): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code for $urlStr")
            }
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseIndex(raw: String): PyqBankIndex {
        val obj = JSONObject(raw)
        val subjectsArr = obj.optJSONArray("subjects")
        val subjects = mutableListOf<PyqBankSubject>()
        if (subjectsArr != null) {
            for (i in 0 until subjectsArr.length()) {
                val sObj = subjectsArr.optJSONObject(i) ?: continue
                val chArr = sObj.optJSONArray("chapters")
                val chapters = mutableListOf<PyqBankChapter>()
                if (chArr != null) {
                    for (j in 0 until chArr.length()) {
                        val cObj = chArr.optJSONObject(j) ?: continue
                        chapters.add(
                            PyqBankChapter(
                                id = cObj.optString("id"),
                                name = cObj.optString("name"),
                                file = cObj.optString("file"),
                                total = cObj.optInt("total", 0),
                                easy = cObj.optInt("easy", 0),
                                medium = cObj.optInt("medium", 0),
                                hard = cObj.optInt("hard", 0)
                            )
                        )
                    }
                }
                subjects.add(
                    PyqBankSubject(
                        id = sObj.optString("id"),
                        name = sObj.optString("name"),
                        total = sObj.optInt("total", 0),
                        chapters = chapters
                    )
                )
            }
        }
        return PyqBankIndex(
            version = obj.optInt("version", 1),
            exam = obj.optString("exam", "jee_main"),
            examTitle = obj.optString("examTitle", "JEE Main"),
            totalQuestions = obj.optInt("totalQuestions", 0),
            subjects = subjects
        )
    }

    internal fun parseChapterQuestions(raw: String): List<PyqBankQuestion> {
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("questions") ?: return emptyList()
        val out = mutableListOf<PyqBankQuestion>()
        for (i in 0 until arr.length()) {
            val qObj = arr.optJSONObject(i) ?: continue
            val qImgs = mutableListOf<String>()
            qObj.optJSONArray("q_imgs")?.let { a ->
                for (k in 0 until a.length()) qImgs.add(a.optString(k))
            }
            val opts = mutableListOf<String>()
            qObj.optJSONArray("opts")?.let { a ->
                for (k in 0 until a.length()) opts.add(a.optString(k))
            }
            val solImgs = mutableListOf<String>()
            qObj.optJSONArray("sol_imgs")?.let { a ->
                for (k in 0 until a.length()) solImgs.add(a.optString(k))
            }
            val ansVal = if (qObj.isNull("ans")) null else qObj.optInt("ans")
            val numVal = if (qObj.isNull("num_ans")) null else qObj.optString("num_ans")
            out.add(
                PyqBankQuestion(
                    id = qObj.optString("id"),
                    type = qObj.optString("type", "single_correct"),
                    difficulty = qObj.optString("diff", "medium"),
                    topic = qObj.optString("topic", ""),
                    subtopic = qObj.optString("subtopic", ""),
                    q = qObj.optString("q", ""),
                    qImgs = qImgs.filter { it.isNotBlank() },
                    opts = opts,
                    ans = ansVal,
                    numAns = numVal?.takeIf { it.isNotBlank() },
                    sol = qObj.optString("sol", ""),
                    solImgs = solImgs.filter { it.isNotBlank() }
                )
            )
        }
        return out
    }
}
