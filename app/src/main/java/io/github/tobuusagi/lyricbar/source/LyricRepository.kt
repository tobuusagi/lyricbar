package io.github.tobuusagi.lyricbar.source

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.tobuusagi.lyricbar.SongIdentity
import io.github.tobuusagi.lyricbar.model.LyricSource
import io.github.tobuusagi.lyricbar.model.ParsedLyrics
import io.github.tobuusagi.lyricbar.parse.LrcParser
import io.github.tobuusagi.lyricbar.parse.TagReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Priority resolution (§4.2): embedded tags → sibling .lrc → NetEase online →
 * notification current line (last resort, static). Everything blocking runs on
 * a single background thread; callbacks arrive on the main thread.
 * Track change clears the previous generation (stale results are dropped).
 */
class LyricRepository(
    private val context: Context,
    private val netease: NeteaseClient = NeteaseClient(),
    private val executor: ExecutorService = Executors.newSingleThreadExecutor(),
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) {
    interface Callback {
        fun onResolved(lyrics: ParsedLyrics?)
    }

    private val generation = AtomicLong(0)
    @Volatile private var eapi: NeteaseClient.EapiSession? = null

    /** Drop in-flight work for the previous track. */
    fun newTrack(): Long = generation.incrementAndGet()

    fun resolve(
        identity: SongIdentity,
        mediaUri: String?,
        notificationLine: String?,
        callback: Callback,
    ) {
        val gen = generation.get()
        executor.execute {
            val result = resolveSync(identity, mediaUri, notificationLine)
            if (generation.get() != gen) return@execute
            mainHandler.post {
                if (generation.get() == gen) callback.onResolved(result)
            }
        }
    }

    fun shutdown() {
        generation.incrementAndGet()
        executor.shutdownNow()
    }

    private fun resolveSync(identity: SongIdentity, mediaUri: String?, notificationLine: String?): ParsedLyrics? {
        // ① Embedded tags from a directly openable file.
        if (!mediaUri.isNullOrBlank() && MediaProbe.isSupported(mediaUri)) {
            val (head, tail) = MediaProbe.readHeadAndTail(context.applicationContext, mediaUri)
            val embedded = readEmbedded(head, tail, mediaUri)
            if (embedded != null) return embedded
            // ② Sibling .lrc.
            try {
                MediaProbe.readSiblingLrc(context.applicationContext, mediaUri)?.let { bytes ->
                    val text = bytes.toString(Charsets.UTF_8)
                    val parsed = LrcParser.parse(text, LyricSource.FILE_LRC)
                    if (parsed.lines.isNotEmpty()) return parsed
                }
            } catch (_: Exception) {
            }
        }
        // ③ NetEase online.
        queryOnline(identity)?.let { return it }
        // ④ Notification current line: static, no timings.
        val line = notificationLine?.trim()
        if (!line.isNullOrEmpty()) {
            return ParsedLyrics(
                listOf(io.github.tobuusagi.lyricbar.model.LyricLine(line, 0L, null, emptyList())),
                LyricSource.NOTIFICATION,
            )
        }
        return null
    }

    private fun readEmbedded(head: ByteArray, tail: ByteArray, uri: String): ParsedLyrics? {
        if (head.isEmpty() && tail.isEmpty()) return null
        val lower = uri.lowercase()
        val raw: String? = when {
            lower.contains(".flac") -> TagReader.readFlacLyrics(head)
            lower.contains(".mp3") -> TagReader.readMp3Lyrics(head, tail)
            else -> TagReader.readFlacLyrics(head) ?: TagReader.readMp3Lyrics(head, tail)
        }
        if (raw.isNullOrBlank()) return null
        val parsed = LrcParser.parse(raw, LyricSource.EMBEDDED)
        return parsed.takeIf { it.lines.isNotEmpty() }
    }

    private fun queryOnline(identity: SongIdentity): ParsedLyrics? {
        return try {
            if (eapi == null) {
                eapi = try {
                    NeteaseClient.EapiSession()
                } catch (_: Exception) {
                    null
                }
            }
            val songs = netease.search("${identity.title} ${identity.artist}".trim())
            val best = NeteasePicker.pick(identity.title, identity.artist, songs) ?: return null
            val lyric = netease.lyrics(best.id, eapi)
            val yrc = lyric.yrc
            if (!yrc.isNullOrBlank()) {
                val parsed = LrcParser.parse(yrc, LyricSource.ONLINE)
                if (parsed.lines.isNotEmpty() && parsed.lines.any { it.words.size > 1 }) return parsed
            }
            val lrc = lyric.lrc
            if (!lrc.isNullOrBlank()) {
                val parsed = LrcParser.parse(lrc, LyricSource.ONLINE)
                if (parsed.lines.isNotEmpty()) return parsed
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
