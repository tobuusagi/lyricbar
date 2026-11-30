package io.github.tobuusagi.lyricbar.parse

import io.github.tobuusagi.lyricbar.model.LyricLine
import io.github.tobuusagi.lyricbar.model.LyricSource
import io.github.tobuusagi.lyricbar.model.LyricWord
import io.github.tobuusagi.lyricbar.model.ParsedLyrics

/**
 * Plain + enhanced (word-timed) LRC parser, plus YRC word lines.
 *
 * Locked semantics (unit tests pin these):
 * - [offset:+/-ms] shifts every timestamp by that amount (displayed = stamp + offset).
 * - A line with no text yields no lyric line.
 * - Line end = next line begin; the last line stays open (endMs = null).
 * - Repeated timestamps on one line expand into one line per timestamp.
 * - Word timings are absolute; the last word of a line ends at the line end.
 */
object LrcParser {

    private val OFFSET = Regex("""^\s*\[offset:\s*([+-]?\d+)\s*]\s*$""")
    private val STAMP = Regex("""\[(\d{1,}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val WORD_STAMP = Regex("""\((\d+),(\d+)(?:,\d+)?\)""")
    private val YRC_LINE = Regex("""^\[(\d+),(\d+)](.*)$""")

    private data class Raw(val begin: Long, val text: String, val words: MutableList<LyricWord>)

    fun parse(text: String, source: LyricSource = LyricSource.FILE_LRC): ParsedLyrics {
        var offsetMs = 0L
        val raws = mutableListOf<Raw>()
        for (rawLine in text.split('\n')) {
            val line = rawLine.trimEnd('\r')
            val off = OFFSET.matchEntire(line.trim())
            if (off != null) {
                offsetMs = off.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            val yrc = YRC_LINE.matchEntire(line.trim())
            if (yrc != null) {
                val begin = yrc.groupValues[1].toLong()
                val words = parseYrcWords(yrc.groupValues[3], begin)
                if (words.isEmpty()) continue
                raws.add(Raw(begin, words.joinToString("") { it.text }, words))
                continue
            }
            val stamps = STAMP.findAll(line).toList()
            if (stamps.isEmpty()) continue
            // Leading run: timestamps back-to-back (whitespace only between).
            // These are repeat starts; the remainder is the line content.
            var pos = 0
            var run = 0
            while (run < stamps.size && line.substring(pos, stamps[run].range.first).isBlank()) {
                pos = stamps[run].range.last + 1
                run++
            }
            if (run == 0) continue
            val content = line.substring(pos).trim()
            if (content.isEmpty()) continue
            val innerParen = WORD_STAMP.containsMatchIn(content)
            val innerBracket = STAMP.containsMatchIn(content)
            if (!innerParen && !innerBracket) {
                // Plain line (possibly repeated): same text, one line per stamp.
                for (m in stamps.take(run)) {
                    raws.add(Raw(toMs(m), content, mutableListOf()))
                }
                continue
            }
            // Enhanced single line: inner timestamps are absolute word starts.
            // Bracket form: [mm:ss.xx] between syllables. Paren form: (ms,dur).
            if (innerBracket) {
                val words = parseEnhancedBracketWords(content, toMs(stamps.first()))
                if (words.isEmpty()) continue
                val clean = STAMP.replace(content, "").trim()
                if (clean.isEmpty()) continue
                raws.add(Raw(toMs(stamps.first()), clean, words))
                continue
            }
            val words = parseEnhancedWords(content, toMs(stamps.first()))
            if (words.isEmpty()) continue
            raws.add(Raw(toMs(stamps.first()), content, words))
        }
        raws.sortBy { it.begin }
        val lines = raws.mapIndexed { i, r ->
            val end = raws.getOrNull(i + 1)?.begin
            if (r.words.isNotEmpty() && r.words.last().endMs < 0) {
                r.words[r.words.lastIndex] = r.words.last().copy(endMs = end ?: r.words.last().beginMs)
            }
            // Shift the whole line (and its words) by the file offset.
            LyricLine(
                text = r.text,
                beginMs = r.begin + offsetMs,
                endMs = end?.plus(offsetMs),
                words = r.words.map { it.copy(beginMs = it.beginMs + offsetMs, endMs = if (it.endMs < 0) it.endMs else it.endMs + offsetMs) },
            )
        }
        return ParsedLyrics(lines, source)
    }

    private fun toMs(m: MatchResult): Long {
        val min = m.groupValues[1].toLong()
        val sec = m.groupValues[2].toLong()
        val frac = m.groupValues[3].let { if (it.isEmpty()) 0L else it.padEnd(3, '0').take(3).toLong() }
        return (min * 60 + sec) * 1000 + frac
    }

    /**
     * Enhanced-LRC words with bracket stamps: inner [mm:ss.xx] are absolute
     * word starts. Text between stamps belongs to the preceding timestamp;
     * empty segments yield no word.
     */
    private fun parseEnhancedBracketWords(content: String, lineBegin: Long): MutableList<LyricWord> {
        val marks = STAMP.findAll(content).toList()
        if (marks.isEmpty()) return mutableListOf()
        val bounds = mutableListOf(lineBegin)
        for (m in marks) bounds.add(toMs(m))
        val out = mutableListOf<LyricWord>()
        // Segment before the first inner stamp.
        val first = content.substring(0, marks.first().range.first)
        if (first.isNotEmpty()) {
            out.add(LyricWord(first, bounds[0], bounds[1]))
        }
        for ((i, m) in marks.withIndex()) {
            val textStart = m.range.last + 1
            val textEnd = marks.getOrNull(i + 1)?.range?.first ?: content.length
            val text = content.substring(textStart, textEnd)
            if (text.isEmpty()) continue
            val begin = bounds[i + 1]
            val end = if (i + 2 < bounds.size) bounds[i + 2] else -1L
            out.add(LyricWord(text, begin, end))
        }
        return out
    }

    /**
     * Enhanced-LRC words: inner timestamps are absolute. The text before the
     * first timestamp belongs to the line timestamp; each inner timestamp
     * starts the following word, whose end is the next timestamp (or the
     * line end, fixed up by the caller via the -1 sentinel).
     */
    private fun parseEnhancedWords(content: String, lineBegin: Long): MutableList<LyricWord> {
        val marks = WORD_STAMP.findAll(content).toList()
        if (marks.isEmpty()) return mutableListOf()
        val bounds = mutableListOf(lineBegin)
        for (m in marks) bounds.add(m.groupValues[1].toLong())
        val starts = mutableListOf(0)
        for (m in marks) starts.add(m.range.last + 1)
        starts.add(content.length)
        val out = mutableListOf<LyricWord>()
        for (i in 0 until starts.size - 1) {
            val text = content.substring(starts[i], starts[i + 1])
            if (text.isEmpty()) continue
            val end = if (i + 1 < bounds.size) bounds[i + 1] else -1L
            out.add(LyricWord(text, bounds[i], end))
        }
        return out
    }

    /** YRC words carry absolute begin + duration. */
    private fun parseYrcWords(content: String, lineBegin: Long): MutableList<LyricWord> {
        val marks = WORD_STAMP.findAll(content).toList()
        if (marks.isEmpty()) return mutableListOf()
        val out = mutableListOf<LyricWord>()
        val leading = content.substring(0, marks.first().range.first)
        if (leading.isNotEmpty()) {
            out.add(LyricWord(leading, lineBegin, marks.first().groupValues[1].toLong()))
        }
        for ((i, m) in marks.withIndex()) {
            val begin = m.groupValues[1].toLong()
            val dur = m.groupValues[2].toLong()
            val textStart = m.range.last + 1
            val textEnd = marks.getOrNull(i + 1)?.range?.first ?: content.length
            val text = content.substring(textStart, textEnd)
            if (text.isEmpty()) continue
            out.add(LyricWord(text, begin, begin + dur))
        }
        return out
    }
}
