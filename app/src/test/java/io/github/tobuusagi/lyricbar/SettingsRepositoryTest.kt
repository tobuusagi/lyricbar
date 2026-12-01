package io.github.tobuusagi.lyricbar

import android.content.SharedPreferences
import org.junit.Assert.*
import org.junit.Test

/** In-memory SharedPreferences fake: the interface is pure JVM-testable. */
private class FakePrefs : SharedPreferences {
    val data = mutableMapOf<String, Any?>()
    var editor = FakeEditor()

    inner class FakeEditor : SharedPreferences.Editor {
        val pending = mutableMapOf<String, Any?>()
        var clearAll = false
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun putInt(key: String, value: Int) = apply { pending[key] = value }
        override fun putLong(key: String, value: Long) = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { pending[key] = values }
        override fun remove(key: String) = apply { pending.remove(key); data.remove(key) }
        override fun clear() = apply { clearAll = true }
        override fun commit(): Boolean {
            if (clearAll) data.clear()
            data.putAll(pending)
            pending.clear()
            clearAll = false
            return true
        }
        override fun apply() {
            commit()
        }

        private fun apply(block: FakeEditor.() -> Unit): FakeEditor {
            block()
            return this
        }
    }

    override fun getBoolean(key: String, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
    override fun getInt(key: String, defValue: Int): Int = (data[key] as? Int) ?: defValue
    override fun getLong(key: String, defValue: Long): Long = (data[key] as? Long) ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = (data[key] as? Float) ?: defValue
    override fun getString(key: String, defValue: String?): String? = (data[key] as? String) ?: defValue
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? =
        (data[key] as? MutableSet<String>) ?: defValues
    override fun contains(key: String): Boolean = data.containsKey(key)
    override fun edit(): SharedPreferences.Editor = editor
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun getAll(): MutableMap<String, *> = data
}

class SettingsRepositoryTest {

    @Test
    fun `lock screen switch defaults to on`() {
        assertTrue(SettingsRepository(FakePrefs()).showOnLockScreen)
    }

    @Test
    fun `switch persists across instances`() {
        val prefs = FakePrefs()
        SettingsRepository(prefs).showOnLockScreen = false
        assertFalse(SettingsRepository(prefs).showOnLockScreen)
    }

    @Test
    fun `length defaults to one and persists`() {
        val prefs = FakePrefs()
        assertEquals(1.0f, SettingsRepository(prefs).lyricLengthScale, 0.0001f)
        SettingsRepository(prefs).lyricLengthScale = 1.5f
        assertEquals(1.5f, SettingsRepository(prefs).lyricLengthScale, 0.0001f)
    }

    @Test
    fun `length clamps to 0_6 to 1_8`() {
        val prefs = FakePrefs()
        SettingsRepository(prefs).lyricLengthScale = 5f
        assertEquals(1.8f, SettingsRepository(prefs).lyricLengthScale, 0.0001f)
        SettingsRepository(prefs).lyricLengthScale = 0.1f
        assertEquals(0.6f, SettingsRepository(prefs).lyricLengthScale, 0.0001f)
    }

    @Test
    fun `position defaults to center and persists`() {
        val prefs = FakePrefs()
        assertEquals(0, SettingsRepository(prefs).lyricPosition)
        SettingsRepository(prefs).lyricPosition = -1
        assertEquals(-1, SettingsRepository(prefs).lyricPosition)
        SettingsRepository(prefs).lyricPosition = 1
        assertEquals(1, SettingsRepository(prefs).lyricPosition)
    }

    @Test
    fun `position clamps to minus 1 0 1`() {
        val prefs = FakePrefs()
        SettingsRepository(prefs).lyricPosition = 9
        assertEquals(1, SettingsRepository(prefs).lyricPosition)
        prefs.data[SettingsKeys.LYRIC_POSITION] = 7
        assertEquals(0, SettingsRepository(prefs).lyricPosition)
    }
}
