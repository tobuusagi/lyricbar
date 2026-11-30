package io.github.tobuusagi.lyricbar.parse

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Minimal embedded-tag reader. Operates on byte slices so unit tests can feed
 * synthetic files without Android APIs:
 * - FLAC: StreamInfo-skipped header (~1MB cap by the caller); finds the
 *   VORBIS_COMMENT block and returns the LYRICS comment.
 * - MP3 head: ID3v2 USLT (full text) / SYLT (text runs); returns the text.
 * - MP3 tail: APEv2 footer ("APETAGEX") with a LYRICS item.
 * Cover art is never downloaded or parsed.
 */
object TagReader {

    fun readFlacLyrics(data: ByteArray): String? {
        if (data.size < 8 || data[0] != 'f'.code.toByte() || data[1] != 'L'.code.toByte() ||
            data[2] != 'a'.code.toByte() || data[3] != 'C'.code.toByte()
        ) return null
        var pos = 4
        while (pos + 4 <= data.size) {
            val header = data[pos].toInt() and 0xFF
            val last = header and 0x80 != 0
            val type = header and 0x7F
            val len = ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + len > data.size) return null
            if (type == 4) {
                val text = readVorbisLyrics(data, pos, len)
                if (text != null) return text
            }
            pos += len
            if (last) break
        }
        return null
    }

    private fun readVorbisLyrics(data: ByteArray, off: Int, len: Int): String? {
        val buf = ByteBuffer.wrap(data, off, len).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() < 4) return null
        val vendorLen = buf.int
        if (vendorLen < 0 || vendorLen > buf.remaining()) return null
        buf.position(buf.position() + vendorLen)
        if (buf.remaining() < 4) return null
        val count = buf.int
        if (count < 0 || count > 4096) return null
        repeat(count) {
            if (buf.remaining() < 4) return@repeat
            val entryLen = buf.int
            if (entryLen < 0 || entryLen > buf.remaining()) return@repeat
            val entry = ByteArray(entryLen)
            buf.get(entry)
            val text = String(entry, StandardCharsets.UTF_8)
            val eq = text.indexOf('=')
            if (eq > 0 && text.substring(0, eq).equals("LYRICS", ignoreCase = true)) {
                return text.substring(eq + 1)
            }
        }
        return null
    }

    fun readMp3Lyrics(head: ByteArray, tail: ByteArray): String? {
        readId3Lyrics(head)?.let { return it }
        return readApeLyrics(tail)
    }

    private fun readId3Lyrics(data: ByteArray): String? {
        if (data.size < 10 || data[0] != 'I'.code.toByte() || data[1] != 'D'.code.toByte() ||
            data[2] != '3'.code.toByte()
        ) return null
        val ver = data[3].toInt() and 0xFF
        if (ver !in 3..4) return null
        val v24 = ver == 4
        var size = syncSafe(data, 6)
        var pos = 10
        // Extended header: skip it.
        if (data[5].toInt() and 0x40 != 0) {
            val ext = if (v24) syncSafe(data, pos) + 4 else u32be(data, pos) + 4
            pos += ext
        }
        val end = minOf(pos + size, data.size)
        val out = StringBuilder()
        while (pos + 10 <= end) {
            if (data[pos] == 0.toByte()) break
            val id = String(data, pos, 4, StandardCharsets.ISO_8859_1)
            val frameSize = if (v24) syncSafe(data, pos + 4) else u32be(data, pos + 4)
            pos += 10
            if (frameSize <= 0 || pos + frameSize > end) break
            if (id == "USLT" || id == "SYLT") {
                val text = decodeId3Text(data, pos, frameSize)
                if (text.isNotBlank()) {
                    if (out.isNotEmpty()) out.append('\n')
                    out.append(text.trim())
                }
            }
            pos += frameSize
        }
        return out.toString().ifBlank { null }
    }

    private fun decodeId3Text(data: ByteArray, off: Int, len: Int): String {
        if (len < 1) return ""
        val enc = data[off].toInt() and 0xFF
        var p = off + 1
        val end = off + len
        return when (enc) {
            1, 2 -> { // UTF-16 with/without BOM
                var bom = 0
                if (p + 1 < end && ((data[p] == 0xFF.toByte() && data[p + 1] == 0xFE.toByte()) ||
                        (data[p] == 0xFE.toByte() && data[p + 1] == 0xFF.toByte()))
                ) bom = 2
                // USLT/SYLT start with 3-byte language + descriptor; take text after first NUL run.
                val raw = String(data, p + bom, end - p - bom, StandardCharsets.UTF_16)
                raw.substringAfter('\u0000').trim('\u0000', ' ', '\n', '\r')
            }
            else -> { // ISO-8859-1 or UTF-8: language(3) + descriptor + text
                if (p + 3 > end) return ""
                p += 3
                while (p < end && data[p] != 0.toByte()) p++
                p += 1
                val cs = if (enc == 3) StandardCharsets.UTF_8 else StandardCharsets.ISO_8859_1
                String(data, p, maxOf(0, end - p), cs).trim { it <= ' ' || it == '\u0000' }
            }
        }
    }

    fun readApeLyrics(tail: ByteArray): String? {
        // APEv2 footer is 32 bytes at the very end: "APETAGEX" + version/item count.
        if (tail.size < 32) return null
        val foot = tail.size - 32
        if (String(tail, foot, 8, StandardCharsets.US_ASCII) != "APETAGEX") return null
        val itemCount = le32(tail, foot + 16)
        if (itemCount < 0 || itemCount > 128) return null
        // APEv2 item layout: [valueLen:4][flags:4][key\0][value bytes].
        // The value follows its key, so valueStart = key end.
        var i = 0
        while (i + 7 <= tail.size) {
            if (tail[i] == 'L'.code.toByte() && tail.copyOfRange(i, i + 7).toString(Charsets.US_ASCII) == "LYRICS\u0000") {
                if (i < 8) return null
                val valueLen = le32(tail, i - 8)
                // "LYRICS" is 6 chars + NUL = key length 7; value follows the key.
                val valueStart = i + 7
                if (valueLen <= 0 || valueLen > tail.size || valueStart + valueLen > tail.size) return null
                val text = String(tail, valueStart, valueLen, StandardCharsets.UTF_8).trim { it <= ' ' || it == '\u0000' }
                if (text.isNotEmpty()) return text
            }
            i++
        }
        return null
    }

    private fun syncSafe(d: ByteArray, o: Int): Int =
        ((d[o].toInt() and 0x7F) shl 21) or ((d[o + 1].toInt() and 0x7F) shl 14) or
            ((d[o + 2].toInt() and 0x7F) shl 7) or (d[o + 3].toInt() and 0x7F)

    private fun u32be(d: ByteArray, o: Int): Int =
        ((d[o].toInt() and 0xFF) shl 24) or ((d[o + 1].toInt() and 0xFF) shl 16) or
            ((d[o + 2].toInt() and 0xFF) shl 8) or (d[o + 3].toInt() and 0xFF)

    private fun le32(d: ByteArray, o: Int): Int =
        (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8) or
            ((d[o + 2].toInt() and 0xFF) shl 16) or ((d[o + 3].toInt() and 0xFF) shl 24)
}
