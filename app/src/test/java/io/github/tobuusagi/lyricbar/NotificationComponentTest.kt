package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class NotificationComponentTest {

    private val pkg = "io.github.tobuusagi.lyricbar"
    private val cls = "io.github.tobuusagi.lyricbar.LyricNotificationListener"

    @Test
    fun `matches absolute and relative class names`() {
        assertTrue(
            LyricNotificationListener.matchesComponent(
                "$pkg/$cls", pkg, cls,
            ),
        )
        assertTrue(
            LyricNotificationListener.matchesComponent(
                "$pkg/.LyricNotificationListener", pkg, cls,
            ),
        )
    }

    @Test
    fun `ignores other packages and malformed entries`() {
        assertFalse(
            LyricNotificationListener.matchesComponent(
                "com.other.app/.Listener:$pkg/$cls", "com.other.app", cls,
            ),
        )
        assertFalse(LyricNotificationListener.matchesComponent("", pkg, cls))
        assertFalse(LyricNotificationListener.matchesComponent(null, pkg, cls))
        assertFalse(LyricNotificationListener.matchesComponent("garbage", pkg, cls))
        assertFalse(LyricNotificationListener.matchesComponent("$pkg/$cls", "", cls))
    }
}
