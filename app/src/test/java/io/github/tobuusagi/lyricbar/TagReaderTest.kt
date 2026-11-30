package io.github.tobuusagi.lyricbar

import io.github.tobuusagi.lyricbar.parse.TagReader
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TagReaderTest {

    private fun le32(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun u32be(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(v).array()

    private fun syncSafe(v: Int): ByteArray {
        val b = ByteArray(4)
        b[0] = ((v shr 21) and 0x7F).toByte()
        b[1] = ((v shr 14) and 0x7F).toByte()
        b[2] = ((v shr 7) and 0x7F).toByte()
        b[3] = (v and 0x7F).toByte()
        return b
    }

    private fun vorbisBlock(vararg comments: String): ByteArray {
        val vendor = "test".toByteArray()
        val out = mutableListOf<Byte>()
        out.addAll(le32(vendor.size).toList())
        out.addAll(vendor.toList())
        out.addAll(le32(comments.size).toList())
        for (c in comments) {
            val b = c.toByteArray(Charsets.UTF_8)
            out.addAll(le32(b.size).toList())
            out.addAll(b.toList())
        }
        return out.toByteArray()
    }

    @Test
    fun `flac vorbis comment yields LYRICS`() {
        val lrc = "[00:01.00]hello\n"
        val comment = vorbisBlock("TITLE=x", "LYRICS=$lrc")
        val header = "fLaC".toByteArray() +
            byteArrayOf(0x10.toByte(), 0, 0, 34) + ByteArray(34) + // STREAMINFO, not last
            byteArrayOf(0x84.toByte()) + byteArrayOf(
            (comment.size shr 16 and 0xFF).toByte(),
            (comment.size shr 8 and 0xFF).toByte(),
            (comment.size and 0xFF).toByte(),
        ) + comment
        assertEquals(lrc, TagReader.readFlacLyrics(header))
    }

    @Test
    fun `flac without lyrics returns null`() {
        val comment = vorbisBlock("TITLE=x")
        val header = "fLaC".toByteArray() +
            byteArrayOf(0x90.toByte(), 0, 0, comment.size.toByte()) + comment
        assertNull(TagReader.readFlacLyrics(header))
    }

    private fun usltFrame(text: String): ByteArray {
        val payload = byteArrayOf(0x03) + "eng".toByteArray() + byteArrayOf(0) + text.toByteArray(Charsets.UTF_8)
        return "USLT".toByteArray() + u32be(payload.size) + byteArrayOf(0, 0) + payload
    }

    @Test
    fun `id3 uslt yields full text`() {
        val body = usltFrame("[00:01.00]hi\n")
        val head = "ID3".toByteArray() + byteArrayOf(3, 0, 0) + syncSafe(body.size) + body
        assertEquals("[00:01.00]hi", TagReader.readMp3Lyrics(head, ByteArray(0)))
    }

    @Test
    fun `ape footer yields LYRICS item`() {
        val text = "[00:02.00]ape\n".toByteArray(Charsets.UTF_8)
        val key = "LYRICS\u0000".toByteArray(Charsets.US_ASCII)
        val item = le32(text.size) + byteArrayOf(0, 0, 0, 0) + key + text
        val header = ByteArray(32)
        val tail = item + "APETAGEX".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0xE8.toByte(), 0x03, 0, 0) + // version 2000
            le32(item.size + 32) + le32(1) + le32(0) + ByteArray(8)
        assertEquals("[00:02.00]ape", TagReader.readApeLyrics(tail))
        assertNull(TagReader.readApeLyrics(header))
    }
}
