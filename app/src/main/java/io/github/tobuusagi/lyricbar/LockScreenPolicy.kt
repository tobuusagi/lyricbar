package io.github.tobuusagi.lyricbar

/**
 * Lock-screen window policy (§7 acceptance, default ON).
 *
 * - Switch on + ROM allows: window carries FLAG_SHOW_WHEN_LOCKED / setShowWhenLocked.
 * - ROM denies (SecurityException or overlay rejected): hide automatically,
 *   no crash, no leftover window.
 * - Switch off: never show on lock screen.
 * This pure decision function is unit-tested; [OverlayWindow] applies it.
 */
object LockScreenPolicy {
    /**
     * @param userEnabled the persisted "锁屏显示歌词" switch (default true).
     * @param romAllows true when the system accepted the show-when-locked flag.
     */
    fun shouldShowOnLockScreen(userEnabled: Boolean, romAllows: Boolean): Boolean =
        userEnabled && romAllows
}
