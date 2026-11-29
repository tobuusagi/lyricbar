package io.github.tobuusagi.lyricbar

/**
 * Song identity used for matching. Per the v1.3 plan (§5.1): matching key is
 * title + artist + album ONLY. duration is ALWAYS 0 from the provider and must
 * never be used for matching or progress; therefore this class has no
 * duration field at all, so no call site can depend on it.
 */
data class SongIdentity(
    val title: String,
    val artist: String,
    val album: String,
) {
    /** Normalized matching key: title + artist + album, case/space folded. */
    fun matchKey(): String = listOf(title, artist, album)
        .joinToString("\u0001") { it.trim().lowercase() }
}
