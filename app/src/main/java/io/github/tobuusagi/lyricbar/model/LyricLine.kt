package io.github.tobuusagi.lyricbar.model

/** A single timed word. Empty text after a timestamp is dropped at parse time. */
data class LyricWord(
    val text: String,
    val beginMs: Long,
    val endMs: Long,
)

/** One lyric line. endMs == null means "open until pause / track change", with a +10s display fallback. */
data class LyricLine(
    val text: String,
    val beginMs: Long,
    val endMs: Long?,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
)

enum class LyricSource { EMBEDDED, FILE_LRC, ONLINE, NOTIFICATION }

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val source: LyricSource,
)
