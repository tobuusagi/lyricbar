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
}
