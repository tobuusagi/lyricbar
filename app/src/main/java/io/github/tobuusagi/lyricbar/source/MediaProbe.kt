package io.github.tobuusagi.lyricbar.source

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Read-only local file probing (§5.1 a/b). Accepted schemes:
 * content://, file://, http(s):// with an audio suffix
 * (.mp3/.flac/.ogg/.m4a/.wav/.ape). webdav:// is explicitly refused
 * (never opened here).
 *
 * Only the file head (~1MB, tags live there) plus the tail (~256KB, for
 * trailing APE tags) are read; cover art is never fetched.
 */
object MediaProbe {
    private val AUDIO_SUFFIX = Regex("""\.(mp3|flac|ogg|m4a|wav|ape)(\?.*)?$""", RegexOption.IGNORE_CASE)

    const val HEAD_BYTES = 1024 * 1024L
    const val TAIL_BYTES = 256 * 1024L

    fun isSupported(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val lower = uriString.lowercase()
        if (lower.startsWith("webdav://")) return false
        if (!(lower.startsWith("content://") || lower.startsWith("file://") ||
                lower.startsWith("http://") || lower.startsWith("https://"))
        ) return false
        return AUDIO_SUFFIX.containsMatchIn(uriString.substringBefore('?'))
    }

    /** Returns Pair(head, tail); either side may be empty on partial failure. No exceptions escape. */
    fun readHeadAndTail(context: Context, uriString: String): Pair<ByteArray, ByteArray> {
        return try {
            val uri = Uri.parse(uriString)
            when (uri.scheme?.lowercase()) {
                "content" -> readContent(context, uri)
                "file" -> readFile(uri.path)
                "http", "https" -> readHttp(uriString)
                else -> Pair(ByteArray(0), ByteArray(0))
            }
        } catch (_: Exception) {
            Pair(ByteArray(0), ByteArray(0))
        }
    }

    private fun readContent(context: Context, uri: Uri): Pair<ByteArray, ByteArray> {
        // Content providers rarely support random access: read the head only.
        // ID3v2 lives at the head; APE-at-tail is covered via file/http paths.
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val head = stream.readNBytes(HEAD_BYTES.toInt())
                Pair(head, ByteArray(0))
            } ?: Pair(ByteArray(0), ByteArray(0))
        } catch (_: Exception) {
            Pair(ByteArray(0), ByteArray(0))
        }
    }

    private fun readFile(path: String?): Pair<ByteArray, ByteArray> {
        if (path.isNullOrEmpty()) return Pair(ByteArray(0), ByteArray(0))
        return try {
            java.io.RandomAccessFile(File(path), "r").use { raf ->
                val headLen = minOf(HEAD_BYTES, raf.length()).toInt()
                val head = ByteArray(headLen)
                raf.readFully(head)
                var tail = ByteArray(0)
                if (raf.length() > headLen) {
                    val tailLen = minOf(TAIL_BYTES, raf.length() - headLen).toInt()
                    tail = ByteArray(tailLen)
                    raf.seek(raf.length() - tailLen)
                    raf.readFully(tail)
                }
                Pair(head, tail)
            }
        } catch (_: Exception) {
            Pair(ByteArray(0), ByteArray(0))
        }
    }

    private fun readHttp(url: String): Pair<ByteArray, ByteArray> {
        var head = ByteArray(0)
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=0-${HEAD_BYTES - 1}")
                connectTimeout = 8000
                readTimeout = 12000
            }
            if (conn.responseCode in 200..299 || conn.responseCode == 206) {
                conn.inputStream.use { head = it.readNBytes(HEAD_BYTES.toInt()) }
            }
            conn.disconnect()
        } catch (_: Exception) {
        }
        // Tail via suffix range; servers without Range support are tolerated (empty tail).
        var tail = ByteArray(0)
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=-$TAIL_BYTES")
                connectTimeout = 8000
                readTimeout = 12000
            }
            if (conn.responseCode == 206) {
                conn.inputStream.use { tail = it.readNBytes(TAIL_BYTES.toInt()) }
            }
            conn.disconnect()
        } catch (_: Exception) {
        }
        return Pair(head, tail)
    }

    /** Returns the sibling .lrc file bytes if it exists, else null. */
    fun readSiblingLrc(context: Context, uriString: String): ByteArray? {
        return try {
            val uri = Uri.parse(uriString)
            val path = uri.path ?: return null
            if (!path.lowercase().endsWith(".mp3") && !path.lowercase().endsWith(".flac")) return null
            val lrcPath = path.substringBeforeLast('.') + ".lrc"
            when (uri.scheme?.lowercase()) {
                "file" -> {
                    val f = File(lrcPath)
                    if (f.isFile && f.length() in 1..(4 * 1024 * 1024)) f.readBytes() else null
                }
                else -> null // content:// siblings need a directory handle; F1 scope is file/http only.
            }
        } catch (_: Exception) {
            null
        }
    }
}
