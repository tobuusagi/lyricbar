package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class SongIdentityTest {

    @Test
    fun `match key is title artist album only`() {
        val a = SongIdentity("告死鸟", "ilem", "告死鸟")
        val b = SongIdentity(" 告死鸟 ", "ILEM", "告死鸟")
        assertEquals(a.matchKey(), b.matchKey())
    }

    @Test
    fun `different album does not match`() {
        val a = SongIdentity("告死鸟", "ilem", "告死鸟")
        val b = SongIdentity("告死鸟", "ilem", "合集")
        assertNotEquals(a.matchKey(), b.matchKey())
    }

    @Test
    fun `no duration field exists on the identity`() {
        val fields = SongIdentity::class.java.declaredFields.map { it.name }
        assertTrue(fields.containsAll(listOf("title", "artist", "album")))
        assertFalse("duration must never be part of matching", fields.contains("duration"))
    }
}
