package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class ResolveGateTest {

    @Test
    fun `first observed playing triggers resolve`() {
        val g = ResolveGate()
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 1000))
    }

    @Test
    fun `pause to play edge retriggers resolve`() {
        val g = ResolveGate()
        assertFalse(g.shouldResolve(playing = false, hasLyrics = false, nowMs = 0))
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 1000))
    }

    @Test
    fun `steady playing without lyrics does not spam`() {
        val g = ResolveGate()
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 0))
        // Same state, no failure recorded yet: only the edge fired once.
        assertFalse(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 1000))
    }

    @Test
    fun `failure cools down for 60s then retries while playing`() {
        val g = ResolveGate()
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 0))
        g.onResolved(ok = false, nowMs = 1000)
        assertFalse(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 2000))
        assertFalse(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 60_000))
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 61_000))
    }

    @Test
    fun `pause to play edge respects cooldown after failure`() {
        val g = ResolveGate()
        g.shouldResolve(playing = true, hasLyrics = false, nowMs = 0)
        g.onResolved(ok = false, nowMs = 1000)
        assertFalse(g.shouldResolve(playing = false, hasLyrics = false, nowMs = 2000))
        assertFalse(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 3000))
        assertFalse(g.shouldResolve(playing = false, hasLyrics = false, nowMs = 62_000))
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 63_000))
    }

    @Test
    fun `lyrics in hand means no resolve`() {
        val g = ResolveGate()
        assertFalse(g.shouldResolve(playing = true, hasLyrics = true, nowMs = 0))
    }

    @Test
    fun `reset clears failure and edge state`() {
        val g = ResolveGate()
        g.shouldResolve(playing = true, hasLyrics = false, nowMs = 0)
        g.onResolved(ok = false, nowMs = 1000)
        g.reset()
        assertTrue(g.shouldResolve(playing = true, hasLyrics = false, nowMs = 2000))
    }

    @Test
    fun `only changed samples re-anchor the tracker`() {
        assertTrue(adoptSample(1000, null))
        assertTrue(adoptSample(2000, 1000))
        assertFalse(adoptSample(1000, 1000))
        assertFalse(adoptSample(0, 0))
    }
}
