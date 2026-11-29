package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class PlaybackResumerTest {

    @Test
    fun `window shows before service starts`() {
        val calls = mutableListOf<String>()
        PlaybackResumer.showThenStart(
            showWindow = { calls.add("window") },
            startService = { calls.add("service") },
        )
        assertEquals(listOf("window", "service"), calls)
    }
}
