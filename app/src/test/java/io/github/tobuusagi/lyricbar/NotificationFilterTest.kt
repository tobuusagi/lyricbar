package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class NotificationFilterTest {

    @Test
    fun `only coneplayer enters the perception layer`() {
        assertTrue(
            LyricNotificationListener.shouldObserve(
                LyricNotificationListener.CONEPLAYER_PACKAGE,
            ),
        )
    }

    @Test
    fun `other sources are ignored`() {
        assertFalse(LyricNotificationListener.shouldObserve("com.android.systemui"))
        assertFalse(LyricNotificationListener.shouldObserve("com.netease.cloudmusic"))
        assertFalse(LyricNotificationListener.shouldObserve(null))
        assertFalse(LyricNotificationListener.shouldObserve(""))
        assertFalse(LyricNotificationListener.shouldObserve("ink.trantor.coneplayer.gp.evil"))
    }

    @Test
    fun `both coneplayer package names are accepted`() {
        assertTrue(
            LyricNotificationListener.shouldObserve(
                LyricNotificationListener.CONEPLAYER_PACKAGE_ALT,
            ),
        )
        assertEquals(
            setOf("ink.trantor.coneplayer.gp", "ink.trantor.android.mediaplayer"),
            LyricNotificationListener.CONEPLAYER_PACKAGES,
        )
    }
}
