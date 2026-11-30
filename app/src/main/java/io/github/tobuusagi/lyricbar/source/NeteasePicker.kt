package io.github.tobuusagi.lyricbar.source

/** One song candidate from an online search. */
data class SongCandidate(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
)

/** Pick outcome: the chosen candidate plus confidence flags. */
data class PickResult(
    val candidate: SongCandidate,
    val lowConfidence: Boolean,
    val titleHit: Boolean = true,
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
    // Longer tokens first: "dj版" must be stripped before "dj" (else "版" is left over).
    private val VARIANT_TOKENS = listOf(
        "翻唱版", "ai翻唱", "dj版", "live", "remix", "伴奏", "伴唱", "dj",
        "混音", "现场", "翻唱", "cover",
    )

    /** Full-width → half-width, trim, lowercase; punctuation kept. */
    private fun fold(s: String): String {
        val half = s.map { c ->
            if (c in '\uFF01'..'\uFF5E') (c.code - 0xFEE0).toChar() else c
        }.joinToString("")
        return half.trim().lowercase()
    }

    fun normalize(s: String): String {
        // Drop all punctuation/symbols/separators so 「明天，你好」 == 「明天你好」.
        return fold(s).replace(Regex("[\\p{P}\\p{Z}\\p{S}]+"), "")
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
     * Core title: bracketed performer/version segments ("(缇宝AI翻唱)", "[Live]")
     * and dash-suffixed extras ("- 电视剧…主题曲") carry no title identity,
     * so they are dropped before title matching. Brackets are stripped before
     * punctuation removal, or their content would leak into the core title.
     */
    fun coreTitle(s: String): String {
        val noBracket = fold(s).replace(Regex("[\\(（\\[].*?[\\)）\\]]"), " ")
        val noSuffix = noBracket.split('-', '–', '—', '~', '/', '|').firstOrNull().orEmpty()
        return noSuffix.replace(Regex("[\\p{P}\\p{Z}\\p{S}]+"), "").trim()
    }

    /**
     * Query variants for one resolve round (0.2.4): full "title artist",
     * pure-title (brackets/【】/dash extras stripped) + artist, and pure title
     * alone — so an official/hot version gets a chance to enter the pool even
     * when the sounding title carries AI-cover dressing.
     */
    fun buildQueries(title: String, artist: String): List<String> {
        val t = title.trim()
        if (t.isEmpty()) return emptyList()
        val a = artist.trim()
        val out = mutableListOf<String>()
        "$t $a".trim().takeIf { it.isNotEmpty() }?.let { if (it !in out) out += it }
        val pure = coreTitle(t)
        if (pure.isNotEmpty()) {
            "$pure $a".trim().takeIf { it.isNotEmpty() }?.let { if (it !in out) out += it }
            if (pure !in out) out += pure
        }
        return out
    }

    /**
     * @return the chosen candidate, or null only when there is nothing to choose.
     */
    fun pick(queryTitle: String, queryArtist: String, candidates: List<SongCandidate>): SongCandidate? =
        pickDetailed(queryTitle, queryArtist, candidates)?.candidate

    /**
     * Title-first picking with the hard recall rule (0.2.3); see [rankAll].
     */
    fun pickDetailed(queryTitle: String, queryArtist: String, candidates: List<SongCandidate>): PickResult? =
        rankAll(queryTitle, queryArtist, candidates).firstOrNull()

    /**
     * Full ranked list with the hard recall rule (0.2.3): whenever the search
     * returned candidates, one of them MUST be chosen. Variant marks only
     * demote in ranking, never discard; a title miss falls back to the
     * best-ranked candidate flagged low confidence. Empty only for zero
     * candidates (or a blank query).
     */
    fun rankAll(queryTitle: String, queryArtist: String, candidates: List<SongCandidate>): List<PickResult> {
        if (candidates.isEmpty()) return emptyList()
        val qt = normalize(queryTitle)
        val qa = normalize(queryArtist)
        if (qt.isEmpty()) return emptyList()
        val coreQuery = coreTitle(queryTitle).ifEmpty { qt }
        val strippedQuery = stripVariant(queryTitle).ifEmpty { qt }
        val exact = candidates.filter { c ->
            val ct = normalize(c.title)
            coreTitle(c.title).ifEmpty { ct } == coreQuery ||
                stripVariant(c.title).ifEmpty { ct } == strippedQuery
        }
        val pool = exact.ifEmpty { candidates }
        val titleHit = exact.isNotEmpty()
        val wantVariant = queryWantsVariant(queryTitle)
        // Priority: singer match first; variant versions demoted unless the
        // query itself asks for one; then the plain official version.
        val ranked = pool.sortedWith(
            compareByDescending<SongCandidate> { artistOverlaps(normalize(it.artist), qa) }
                .thenBy { if (!wantVariant && isVariantTitle(it.title)) 1 else 0 }
                // Tie-break: prefer the plain official version, unless the query
                // explicitly asks for a variant (then prefer the variant).
                .thenBy { if (wantVariant != isVariantTitle(it.title)) 1 else 0 },
        )
        return ranked.map { c ->
            val singerHit = qa.isNotEmpty() && artistOverlaps(normalize(c.artist), qa)
            PickResult(
                c,
                lowConfidence = !titleHit || (qa.isNotEmpty() && !singerHit),
                titleHit = titleHit,
            )
        }
    }

    private fun artistOverlaps(candidateArtist: String, queryArtist: String): Boolean =
        queryArtist.isNotEmpty() &&
            (candidateArtist.contains(queryArtist) || queryArtist.contains(candidateArtist))
}
