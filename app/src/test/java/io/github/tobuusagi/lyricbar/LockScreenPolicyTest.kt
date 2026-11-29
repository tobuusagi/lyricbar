package io.github.tobuusagi.lyricbar

import org.junit.Assert.*
import org.junit.Test

class LockScreenPolicyTest {

    @Test
    fun `on plus allowed shows on lock screen`() {
        assertTrue(LockScreenPolicy.shouldShowOnLockScreen(userEnabled = true, romAllows = true))
    }

    @Test
    fun `switch off never shows`() {
        assertFalse(LockScreenPolicy.shouldShowOnLockScreen(userEnabled = false, romAllows = true))
    }

    @Test
    fun `rom denial hides without error`() {
        assertFalse(LockScreenPolicy.shouldShowOnLockScreen(userEnabled = true, romAllows = false))
    }
}
