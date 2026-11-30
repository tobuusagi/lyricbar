package io.github.tobuusagi.lyricbar.source

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minimal NetEase client written for LyricBar (no plugin files bundled).
 *
 * - Search: cloudsearch/pc (no crypto). EAPI search is the fallback path.
 * - Lyrics: plain /api/song/lyric (LRC, line-level). With [eapi] the client
 *   also tries /eapi/song/lyric/v1 for yrc (word-level) first.
 * All network runs on the caller's thread; callers must use a background
 * executor ([LyricRepository] does).
 */
class NeteaseClient(
    private val userAgent: String = "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.3.203419",
) {
    companion object {
        const val EAPI_KEY = "e82ckenh8dichen8"
        private const val SEARCH_URL = "https://music.163.com/api/cloudsearch/pc"
        private const val EAPI_SEARCH_PATH = "/eapi/search/song/list/page"
        private const val LYRIC_URL = "https://music.163.com/api/song/lyric"
        private const val EAPI_HOST = "https://interface.music.163.com"
    }

    data class LyricResult(val yrc: String?, val lrc: String?)

    /** Last HTTP codes for diagnostics (no URLs/keys are logged anywhere). */
    @Volatile var lastSearchHttp: Int = -1
        private set
    @Volatile var lastLyricHttp: Int = -1
        private set

    /**
     * Search order mirrors the F3-verified plugin stack: EAPI first
     * (/eapi/search/song/list/page), cloudsearch/pc only as fallback.
     */
    fun search(keyword: String, limit: Int = 20, eapi: EapiSession? = null): List<SongCandidate> {
        if (eapi != null) {
            try {
                val found = searchEapi(keyword, limit, eapi)
                if (found.isNotEmpty()) return found
            } catch (_: Exception) {
            }
        }
        return searchCloud(keyword, limit)
    }

    private fun searchEapi(keyword: String, limit: Int, eapi: EapiSession): List<SongCandidate> {
        return try {
            val root = eapi.post(
                EAPI_SEARCH_PATH,
                mapOf(
                    "keyword" to keyword,
                    "scene" to "NORMAL",
                    "needCorrect" to "true",
                    "limit" to limit.toString(),
                    "offset" to "0",
                ),
            )
            lastSearchHttp = 200
            val resources = root.optJSONObject("data")?.optJSONArray("resources") ?: JSONArray()
            (0 until resources.length()).mapNotNull { i ->
                val song = resources.optJSONObject(i)
                    ?.optJSONObject("baseInfo")?.optJSONObject("simpleSongData")
                    ?: return@mapNotNull null
                fromSongJson(song)
            }.filter { it.id.isNotEmpty() && it.title.isNotEmpty() }
        } catch (_: Exception) {
            lastSearchHttp = -1
            emptyList()
        }
    }

    private fun searchCloud(keyword: String, limit: Int): List<SongCandidate> {
        val body = mapOf("s" to keyword, "type" to "1", "offset" to "0", "limit" to limit.toString())
        val root = postForm(SEARCH_URL, body)
        if (root == null) {
            lastSearchHttp = -1
            return emptyList()
        }
        lastSearchHttp = 200
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: JSONArray()
        return (0 until songs.length()).mapNotNull { i ->
            songs.optJSONObject(i)?.let { fromSongJson(it) }
        }.filter { it.id.isNotEmpty() && it.title.isNotEmpty() }
    }

    private fun fromSongJson(s: JSONObject): SongCandidate? {
        val ar = s.optJSONArray("ar") ?: s.optJSONArray("artists")
        val artist = (0 until (ar?.length() ?: 0)).joinToString("/") {
            ar!!.optJSONObject(it)?.optString("name").orEmpty()
        }
        val album = s.optJSONObject("al")?.optString("name")
            ?: s.optJSONObject("album")?.optString("name").orEmpty()
        return SongCandidate(
            id = s.opt("id")?.toString().orEmpty(),
            title = s.optString("name"),
            artist = artist,
            album = album,
        )
    }

    fun lyrics(songId: String, eapi: EapiSession? = null): LyricResult {
        eapi?.let {
            try {
                val root = it.post("/eapi/song/lyric/v1", mapOf("id" to songId, "lv" to "-1", "tv" to "-1", "e_r" to "true"))
                lastLyricHttp = 200
                val yrc = root.optJSONObject("yrc")?.optString("lyric")?.takeIf { s -> s.isNotBlank() }
                val lrc = root.optJSONObject("lrc")?.optString("lyric")?.takeIf { s -> s.isNotBlank() }
                if (yrc != null || lrc != null) return LyricResult(yrc, lrc)
            } catch (_: Exception) {
            }
        }
        return try {
            val url = "$LYRIC_URL?id=${URLEncoder.encode(songId, "UTF-8")}&lv=-1&tv=-1"
            val root = JSONObject(get(url))
            lastLyricHttp = 200
            val lrc = root.optJSONObject("lrc")?.optString("lyric")?.takeIf { it.isNotBlank() }
            LyricResult(null, lrc)
        } catch (_: Exception) {
            lastLyricHttp = -1
            LyricResult(null, null)
        }
    }

    /** Anonymous EAPI session (own implementation, javax.crypto only). */
    class EapiSession {
        private val deviceId: String = (1..32).map { "0123456789abcdef".random() }.joinToString("")
        private var cookies = mutableMapOf<String, String>()

        init {
            try {
                val username = anonymousUsername(deviceId)
                val root = post("/eapi/register/anonimous", mapOf("username" to username, "e_r" to "true"), emptyMap())
                if (root.optString("code") == "200") {
                    root.optString("cookie").takeIf { it.isNotBlank() }?.let { parseCookies(it) }
                }
            } catch (_: Exception) {
            }
        }

        fun post(path: String, params: Map<String, String>, extraCookies: Map<String, String> = emptyMap()): JSONObject {
            val apiPath = path.replace("/eapi/", "/api/")
            val all = params.toMutableMap()
            val header = mapOf(
                "osver" to "Microsoft-Windows-10-build-19045-64bit",
                "deviceId" to deviceId,
                "os" to "pc",
                "appver" to "3.1.3.203419",
                "requestId" to System.currentTimeMillis().toString(),
            )
            all["header"] = JSONObject(header as Map<*, *>).toString()
            all.putIfAbsent("e_r", "true")
            val paramsText = JSONObject(all as Map<*, *>).toString()
            val digest = md5Hex("nobody${apiPath}use${paramsText}md5forencrypt".toByteArray(StandardCharsets.UTF_8))
            val data = "$apiPath-36cd479b6b5-$paramsText-36cd479b6b5-$digest"
            val hex = aesEcbEncryptHex(data.toByteArray(StandardCharsets.UTF_8))
            val (code, body) = netPostForm(
                EAPI_HOST + path, "params=$hex",
                mapOf(
                    "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.3.203419",
                    "Referer" to "https://music.163.com/",
                    "Accept" to "*/*",
                    "Cookie" to (cookies + extraCookies).entries.joinToString("; ") { "${it.key}=${it.value}" },
                ),
            )
            if (code != 200 || body.isBlank()) throw IllegalStateException("eapi $path -> $code")
            val json = JSONObject(aesEcbDecryptBase64(body))
            json.optString("cookie").takeIf { it.isNotBlank() }?.let { parseCookies(it) }
            return json
        }

        private fun parseCookies(setCookie: String) {
            // "k=v; k2=v2" possibly with attributes; keep simple pairs.
            setCookie.split(";").forEach {
                val kv = it.trim().split("=", limit = 2)
                if (kv.size == 2 && kv[0].isNotBlank() && !kv[0].contains(" ")) {
                    cookies[kv[0]] = kv[1]
                }
            }
        }

        companion object {
            private const val XOR_KEY = "3go8&$8*3*3h0k(2)2"

            fun anonymousUsername(deviceId: String): String {
                val xored = deviceId.mapIndexed { i, c ->
                    (c.code xor XOR_KEY[i % XOR_KEY.length].code).toChar()
                }.joinToString("")
                val md5 = md5Hex(xored.toByteArray(StandardCharsets.UTF_8))
                val combined = "$deviceId $md5"
                return java.util.Base64.getEncoder().encodeToString(combined.toByteArray(StandardCharsets.UTF_8))
            }

            fun md5Hex(data: ByteArray): String {
                val md = java.security.MessageDigest.getInstance("MD5")
                return md.digest(data).joinToString("") { "%02x".format(it) }
            }

            fun aesEcbEncryptHex(data: ByteArray): String {
                val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(EAPI_KEY.toByteArray(StandardCharsets.US_ASCII), "AES"))
                return cipher.doFinal(data).joinToString("") { "%02X".format(it) }
            }

            fun aesEcbDecryptBase64(base64: String): String {
                val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(EAPI_KEY.toByteArray(StandardCharsets.US_ASCII), "AES"))
                val raw = java.util.Base64.getMimeDecoder().decode(base64.trim())
                return String(cipher.doFinal(raw), StandardCharsets.UTF_8)
            }
        }
    }

    private fun postForm(url: String, params: Map<String, String>): JSONObject? {
        return try {
            val (_, body) = netPostForm(
                url,
                params.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" },
                mapOf(
                    "User-Agent" to userAgent,
                    "Referer" to "https://music.163.com/",
                    "Accept" to "*/*",
                ),
            )
            JSONObject(body)
        } catch (_: Exception) {
            null
        }
    }

    private fun get(url: String): String = netGet(url, userAgent)

    /** Per-query stats for diagnostics: HTTP code + candidate count. */
    data class QueryStat(val http: Int, val count: Int)

    /**
     * Multi-query merged search (0.2.4): runs each query (EAPI first, cloud
     * fallback each) and merges candidates deduped by song id, keeping the
     * first-seen order.
     */
    fun searchMerged(queries: List<String>, limit: Int = 20, eapi: EapiSession? = null): Pair<List<SongCandidate>, List<QueryStat>> {
        val parts = mutableListOf<List<SongCandidate>>()
        val stats = mutableListOf<QueryStat>()
        for (q in queries) {
            val found = try {
                if (eapi != null) {
                    val viaEapi = searchEapi(q, limit, eapi)
                    if (viaEapi.isNotEmpty()) viaEapi else searchCloud(q, limit)
                } else {
                    searchCloud(q, limit)
                }
            } catch (_: Exception) {
                lastSearchHttp = -1
                emptyList()
            }
            stats += QueryStat(lastSearchHttp, found.size)
            parts += found
        }
        return mergeDedup(parts) to stats
    }
}

/** Merge candidate lists deduped by song id, keeping first-seen order. */
fun mergeDedup(lists: List<List<SongCandidate>>): List<SongCandidate> {
    val seen = LinkedHashSet<String>()
    val out = mutableListOf<SongCandidate>()
    for (list in lists) {
        for (c in list) {
            if (c.id.isNotEmpty() && seen.add(c.id)) out += c
        }
    }
    return out
}

private fun netGet(url: String, userAgent: String): String {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Referer", "https://music.163.com/")
        setRequestProperty("Accept", "*/*")
        connectTimeout = 8000
        readTimeout = 12000
    }
    conn.inputStream.use { return it.readBytes().toString(StandardCharsets.UTF_8) }
}

private fun netPostForm(url: String, body: String, headers: Map<String, String>): Pair<Int, String> {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        connectTimeout = 8000
        readTimeout = 12000
        setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        headers.forEach { (k, v) -> if (v.isNotBlank()) setRequestProperty(k, v) }
    }
    conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val text = stream?.use { it.readBytes().toString(StandardCharsets.UTF_8) } ?: ""
    return code to text
}
