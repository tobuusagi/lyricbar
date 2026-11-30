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
    private val userAgent: String = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
) {
    companion object {
        const val EAPI_KEY = "e82ckenh8dichen8"
        private const val SEARCH_URL = "https://music.163.com/api/cloudsearch/pc"
        private const val LYRIC_URL = "https://music.163.com/api/song/lyric"
        private const val EAPI_HOST = "https://interface.music.163.com"
    }

    data class LyricResult(val yrc: String?, val lrc: String?)

    fun search(keyword: String, limit: Int = 20): List<SongCandidate> {
        val body = mapOf("s" to keyword, "type" to "1", "offset" to "0", "limit" to limit.toString())
        val root = postForm(SEARCH_URL, body) ?: return emptyList()
        val songs = root.optJSONObject("result")?.optJSONArray("songs") ?: JSONArray()
        return (0 until songs.length()).mapNotNull { i ->
            val s = songs.optJSONObject(i) ?: return@mapNotNull null
            val ar = s.optJSONArray("ar")
            val artist = (0 until (ar?.length() ?: 0)).joinToString("/") { ar!!.optJSONObject(it)?.optString("name").orEmpty() }
            SongCandidate(
                id = s.opt("id")?.toString().orEmpty(),
                title = s.optString("name"),
                artist = artist,
                album = s.optJSONObject("al")?.optString("name").orEmpty(),
            )
        }.filter { it.id.isNotEmpty() && it.title.isNotEmpty() }
    }

    fun lyrics(songId: String, eapi: EapiSession? = null): LyricResult {
        eapi?.let {
            try {
                val root = it.post("/eapi/song/lyric/v1", mapOf("id" to songId, "lv" to "-1", "tv" to "-1", "e_r" to "true"))
                val yrc = root.optJSONObject("yrc")?.optString("lyric")?.takeIf { s -> s.isNotBlank() }
                val lrc = root.optJSONObject("lrc")?.optString("lyric")?.takeIf { s -> s.isNotBlank() }
                if (yrc != null || lrc != null) return LyricResult(yrc, lrc)
            } catch (_: Exception) {
            }
        }
        return try {
            val url = "$LYRIC_URL?id=${URLEncoder.encode(songId, "UTF-8")}&lv=-1&tv=-1"
            val root = JSONObject(get(url))
            val lrc = root.optJSONObject("lrc")?.optString("lyric")?.takeIf { it.isNotBlank() }
            LyricResult(null, lrc)
        } catch (_: Exception) {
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
                    "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64)",
                    "Referer" to "https://music.163.com/",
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
                ),
            )
            JSONObject(body)
        } catch (_: Exception) {
            null
        }
    }

    private fun get(url: String): String = netGet(url, userAgent)
}

private fun netGet(url: String, userAgent: String): String {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("User-Agent", userAgent)
        setRequestProperty("Referer", "https://music.163.com/")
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
