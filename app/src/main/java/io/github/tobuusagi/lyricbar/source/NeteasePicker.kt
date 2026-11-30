package io.github.tobuusagi.lyricbar.source

/** One song candidate from an online search. */
data class SongCandidate(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
)

/**
 * NetEase picking rule (§5.1,寧缺勿错):
 * - normalize: trim, full-width→half-width, lowercase (same folding as
 *   [io.github.tobuusagi.lyricbar.SongIdentity.matchKey]).
 * - Exact normalized title match wins. Title mismatch → null, never fuzzy.
 * - Live/Remix/伴奏/DJ versions are demoted unless the query itself asks for them.
 * - Same-title ties: prefer a singer match, then the official (unsuffixed) version.
 */
object NeteasePicker {
    private val VARIANT_TOKENS = listOf("live", "remix", "伴奏", "伴唱", "dj", "dj版", "混音", "现场")

    fun normalize(s: String): String {
        val half = s.map { c ->
            if (c in '\uFF01'..'\uFF5E') (c.code - 0xFEE0).toChar() else c
        }.joinToString("")
        return half.trim().lowercase()
    }

    /** True when the query itself is asking for a variant version. */
    fun queryWantsVariant(query: String): Boolean {
        val q = normalize(query)
        return VARIANT_TOKENS.any { q.contains(it) }
    }

    fun isVariantTitle(title: String): Boolean {
        val t = normalize(title)
        return VARIANT_TOKENS.any { t.contains(it) }
    }

    /**
     * Strip version markers ("(Live)", "伴奏", ...) for title matching, so an
     * explicit variant query still matches the plain and variant titles alike.
     */
    internal fun stripVariant(title: String): String {
        var s = normalize(title)
        for (t in VARIANT_TOKENS) s = s.replace(t, "")
        // Drop brackets left empty by the removal above: "昨夜书 ()" -> "昨夜书".
        s = s.replace(Regex("[\\(（\\[]\\s*[\\)）\\]]"), "")
        return s.trim()
    }

    /**
     * @return the chosen candidate, or null when nothing matches well enough.
     */
    fun pick(queryTitle: String, queryArtist: String, candidates: List<SongCandidate>): SongCandidate? {
        val qt = normalize(queryTitle)
        val qa = normalize(queryArtist)
        if (qt.isEmpty()) return null
        val strippedQuery = stripVariant(queryTitle).ifEmpty { qt }
        val exact = candidates.filter { stripVariant(it.title).ifEmpty { normalize(it.title) } == strippedQuery }
        if (exact.isEmpty()) return null
        val wantVariant = queryWantsVariant(queryTitle)
        val ranked = exact.sortedWith(
            compareBy<SongCandidate> { if (!wantVariant && isVariantTitle(it.title)) 1 else 0 }
                .thenByDescending {
                    val a = normalize(it.artist)
                    a.contains(qa) || (qa.isNotEmpty() && qa.contains(a))
                }
                // Tie-break: prefer the plain official version, unless the query
                // explicitly asks for a variant (then prefer the variant).
                .thenBy { if (wantVariant != isVariantTitle(it.title)) 1 else 0 },
        )
        return ranked.firstOrNull()
    }
}
