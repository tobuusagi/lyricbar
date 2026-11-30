package io.github.tobuusagi.lyricbar

/**
 * Pure playback/resolve policy (0.2.2, JVM-testable, no Android dependency).
 *
 * - [ResolveGate]: a failed resolve must never short the track forever.
 *   pause→play edges and first-observed-playing always retry (subject only to
 *   a short failure cooldown); while playing with no lyrics, retry fires
 *   again once the cooldown elapses. A track change resets the gate.
 * - [adoptSample]: controller position samples may go stale (frozen value
 *   while audible playback continues). Only a *changed* sample may re-anchor
 *   the tracker — adopting a frozen sample pins the lyric line forever.
 */
class ResolveGate(private val failCooldownMs: Long = 60_000L) {

    private var lastFailMs: Long? = null
    private var wasPlaying: Boolean? = null
    private var everSeenPlaying = false

    fun reset() {
        lastFailMs = null
        wasPlaying = null
        everSeenPlaying = false
    }

    /**
     * @param playing current controller playing flag.
     * @param hasLyrics true when usable lyric lines are already in hand.
     */
    fun shouldResolve(playing: Boolean, hasLyrics: Boolean, nowMs: Long): Boolean {
        val edge = (wasPlaying == false && playing) || (!everSeenPlaying && playing)
        wasPlaying = playing
        if (playing) everSeenPlaying = true
        if (hasLyrics) return false
        val lastFail = lastFailMs
        if (edge) return lastFail == null || nowMs - lastFail >= failCooldownMs
        return playing && lastFail != null && nowMs - lastFail >= failCooldownMs
    }

    fun onResolved(ok: Boolean, nowMs: Long) {
        if (!ok) lastFailMs = nowMs
    }
}

/** True when the fresh controller sample differs from the previous one. */
fun adoptSample(rawPositionMs: Long, lastRawPositionMs: Long?): Boolean =
    lastRawPositionMs == null || rawPositionMs != lastRawPositionMs
