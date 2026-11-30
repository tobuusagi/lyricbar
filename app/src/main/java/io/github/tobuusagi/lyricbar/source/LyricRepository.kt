package io.github.tobuusagi.lyricbar.source

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.tobuusagi.lyricbar.LyricDiag
import io.github.tobuusagi.lyricbar.SongIdentity
import io.github.tobuusagi.lyricbar.model.LyricLine
import io.github.tobuusagi.lyricbar.model.LyricSource
import io.github.tobuusagi.lyricbar.model.ParsedLyrics
import io.github.tobuusagi.lyricbar.parse.LrcParser
import io.github.tobuusagi.lyricbar.parse.TagReader
import io.github.tobuusagi.lyricbar.source.NeteasePicker
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Priority resolution (§4.2): embedded tags → sibling .lrc → NetEase online →
 * notification current line (last resort, static). Everything blocking runs on
 * a single background thread; callbacks arrive on the main thread.
 * Track change clears the previous generation (stale results are dropped).
 *
 * Every attempt emits one [LyricDiag] status line with per-stage result codes
 * (no URLs or secrets): pkg=… emb=… file=… net=….
 */
class LyricRepository(
    private val context: Context,
    private val netease: NeteaseClient = NeteaseClient(),
    private val executor: ExecutorService = Executors.newSingleThreadExecutor(),
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) {
    interface Callback {
        fun onResolved(lyrics: ParsedLyrics?, status: String)
    }

    private val generation = AtomicLong(0)
    @Volatile private var eapi: NeteaseClient.EapiSession? = null

    /** Drop in-flight work for the previous track. */
    fun newTrack(): Long = generation.incrementAndGet()

    fun resolve(
        identity: SongIdentity,
        mediaUri: String?,
        notificationLine: String?,
        packageName: String,
        callback: Callback,
    ) {
        val gen = generation.get()
        executor.execute {
            val (result, status) = resolveSync(identity, mediaUri, notificationLine, packageName)
            if (generation.get() != gen) return@execute
            mainHandler.post {
                if (generation.get() == gen) callback.onResolved(result, status)
            }
        }
    }

    fun shutdown() {
        generation.incrementAndGet()
        executor.shutdownNow()
    }

    private fun resolveSync(
        identity: SongIdentity,
        mediaUri: String?,
        notificationLine: String?,
        packageName: String,
    ): Pair<ParsedLyrics?, String> {
        val codes = mutableListOf("pkg=$packageName")
        // ① Embedded tags from a directly openable file.
        if (!mediaUri.isNullOrBlank() && MediaProbe.isSupported(mediaUri)) {
            val (head, tail) = MediaProbe.readHeadAndTail(context.applicationContext, mediaUri)
            val embedded = readEmbedded(head, tail, mediaUri)
            if (embedded != null) {
                codes += "emb=hit"
                return embedded to finish(codes, identity)
            }
            codes += if (head.isEmpty() && tail.isEmpty()) "emb=nodata" else "emb=miss"
            // ② Sibling .lrc.
            try {
                MediaProbe.readSiblingLrc(context.applicationContext, mediaUri)?.let { bytes ->
                    val text = bytes.toString(Charsets.UTF_8)
                    val parsed = LrcParser.parse(text, LyricSource.FILE_LRC)
                    if (parsed.lines.isNotEmpty()) {
                        codes += "file=hit"
                        return parsed to finish(codes, identity)
                    }
                    codes += "file=empty"
                } ?: run { codes += "file=nolrc" }
            } catch (_: Exception) {
                codes += "file=err"
            }
        } else {
            codes += if (mediaUri.isNullOrBlank()) "emb=nouri" else "emb=unsupported"
            codes += "file=skip"
        }
        // ③ NetEase online.
        queryOnline(identity, codes)?.let { return it to finish(codes, identity) }
        // ④ Notification current line: static, no timings.
        val line = notificationLine?.trim()
        if (!line.isNullOrEmpty()) {
            codes += "notify=used"
            return ParsedLyrics(
                listOf(io.github.tobuusagi.lyricbar.model.LyricLine(line, 0L, null, emptyList())),
                LyricSource.NOTIFICATION,
            ) to finish(codes, identity)
        }
        codes += "notify=none"
        return null to finish(codes, identity)
    }

    private fun finish(codes: List<String>, identity: SongIdentity): String {
        val line = "resolve title=${identity.title} artist=${identity.artist} " + codes.joinToString(" ")
        LyricDiag.report(line)
        return line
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

    private fun queryOnline(identity: SongIdentity, codes: MutableList<String>): ParsedLyrics? {
        return try {
            if (eapi == null) {
                eapi = try {
                    NeteaseClient.EapiSession()
                } catch (_: Exception) {
                    null
                }
                codes += if (eapi == null) "eapi=fail" else "eapi=ok"
            }
            val queries = NeteasePicker.buildQueries(identity.title, identity.artist)
            if (queries.isEmpty()) {
                codes += "net=skip"
                return null
            }
            val (songs, stats) = netease.searchMerged(queries, 20, eapi)
            codes += "q=" + stats.joinToString(" ") { "${it.http}/${it.count}" } + ",cand=${songs.size}"
            if (songs.isEmpty()) {
                codes += "net=nocand"
                return null
            }
            val picked = NeteasePicker.rankAll(identity.title, identity.artist, songs)
            // Candidate dump: public title/artist metadata only, never URLs or keys.
            songs.take(8).forEachIndexed { i, c ->
                android.util.Log.i(LyricDiag.TAG, "cand$i title=${c.title} artist=${c.artist}")
            }
            picked.firstOrNull()?.let {
                codes += "pick=" + when {
                    !it.titleHit -> "fallback-low"
                    it.lowConfidence -> "official-low"
                    else -> "hit"
                }
            }
            val (found, tried) = firstPlayableLyrics(picked) { id ->
                netease.lyrics(id, eapi)
            }
            tried.forEachIndexed { i, t ->
                android.util.Log.i(LyricDiag.TAG, "try${i + 1} title=${t.title} artist=${t.artist} ${t.result} eff=${t.effective}")
                codes += "try${i + 1} ${t.result}"
            }
            if (found != null) {
                codes += if (found.lines.any { it.words.size > 1 }) "net=yrc" else "net=lrc"
                codes += "tried=${tried.size}/${picked.size}"
                return found
            }
            codes += "net=empty tried=${tried.size}/${picked.size}"
            null
        } catch (_: Exception) {
            codes += "net=err"
            null
        }
    }
}

/** One lyric-fetch attempt outcome (public metadata only, no URLs or keys). */
internal data class TriedOutcome(
    val title: String,
    val artist: String,
    val result: String,
    val effective: Int = 0,
)

/** Placeholder lyrics that never count as sung content (0.2.5). */
private val PLACEHOLDER_TOKENS = listOf("纯音乐请欣赏", "纯音乐", "请欣赏")

internal fun isPlaceholderLine(text: String): Boolean {
    val n = NeteasePicker.normalize(text)
    return n.isNotEmpty() && PLACEHOLDER_TOKENS.any { n.contains(it) }
}

/**
 * Effective sung lines: drops blanks, pure-punctuation lines and placeholder
 * lines. Credits headers (作词/作曲/…) are normal content and stay.
 */
internal fun effectiveLyricLines(lines: List<LyricLine>): List<LyricLine> =
    lines.filter { l ->
        val t = l.text.trim()
        t.isNotEmpty() &&
            NeteasePicker.normalize(t).isNotEmpty() &&
            !isPlaceholderLine(t)
    }

/**
 * Walks ranked candidates in order and returns the first one with real sung
 * content (0.2.5): an empty/blank lyric body, a placeholder-only body, or a
 * single effective line never counts — the pool moves on to the next
 * candidate at once. Credits headers are normal content; only a
 * wholly-placeholder or single-line piece is skipped. Pure and unit-testable.
 *
 * @param fetch lyric payload by song id; throwing counts as a failed attempt.
 * @return the parsed lyrics (or null) plus one outcome per attempted candidate.
 */
internal fun firstPlayableLyrics(
    ranked: List<PickResult>,
    fetch: (String) -> NeteaseClient.LyricResult,
): Pair<ParsedLyrics?, List<TriedOutcome>> {
    val tried = mutableListOf<TriedOutcome>()
    for (pick in ranked) {
        val lyric = try {
            fetch(pick.candidate.id)
        } catch (_: Exception) {
            null
        }
        if (lyric == null) {
            tried += TriedOutcome(pick.candidate.title, pick.candidate.artist, "fetch=fail")
            continue
        }
        var parsed: ParsedLyrics? = null
        var kind = ""
        val yrc = lyric.yrc
        if (!yrc.isNullOrBlank()) {
            val p = LrcParser.parse(yrc, LyricSource.ONLINE)
            if (p.lines.isNotEmpty() && p.lines.any { it.words.size > 1 }) {
                parsed = p
                kind = "yrc"
            }
        }
        if (parsed == null) {
            val lrc = lyric.lrc
            if (!lrc.isNullOrBlank()) {
                val p = LrcParser.parse(lrc, LyricSource.ONLINE)
                if (p.lines.isNotEmpty()) {
                    parsed = p
                    kind = "lrc"
                }
            }
        }
        if (parsed == null) {
            tried += TriedOutcome(pick.candidate.title, pick.candidate.artist, "empty")
            continue
        }
        val eff = effectiveLyricLines(parsed.lines)
        if (eff.size < 2) {
            val reason = if (eff.isEmpty()) "placeholder" else "one-line"
            tried += TriedOutcome(pick.candidate.title, pick.candidate.artist, reason, eff.size)
            continue
        }
        tried += TriedOutcome(pick.candidate.title, pick.candidate.artist, "$kind:${parsed.lines.size}", eff.size)
        return parsed to tried
    }
    return null to tried
}
