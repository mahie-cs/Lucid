package com.simohypers.lucid.lyrics

import kotlin.math.abs

/**
 * Checks that a lyrics search hit is the song being played. Netease, QQ, Kugou and LRCLIB's search
 * rank remixes, covers and namesakes next to the original, and length alone lets a different song of
 * about the same length through; these compare the title and the artist as well.
 *
 * Deliberately forgiving about spelling (case, punctuation, "(feat. X)", "[Official Video]") and
 * strict only about a different song: a hit that is dropped costs one provider, and the chain
 * moves on to the next.
 */

/** How far past the song's end a timed line may sit before the lyrics are another cut's. */
internal const val LYRICS_OVERRUN_SECS = 20.0

/** A hit whose title doesn't agree but whose artist does is taken only when the lengths are this close. */
private const val SAME_CUT_SECS = 2.0

private val creditTail = Regex("\\b(feat|ft|featuring)\\b.*$")
private val htmlTags = Regex("<[^>]*>")
private val artistSplit = Regex("[,&/;\u3001\u00d7]|\\b(feat|ft|featuring|x|and|with|vs)\\b\\.?")

private fun withoutBracketed(s: String): String {
    var depth = 0
    val out = StringBuilder()
    for (c in s) {
        when (c) {
            '(', '[', '\u3010', '\uff08' -> depth++
            ')', ']', '\u3011', '\uff09' -> depth = (depth - 1).coerceAtLeast(0)
            else -> if (depth == 0) out.append(c)
        }
    }
    return out.toString()
}

/** Lowercase letters and digits in single-spaced words: no brackets, "feat." credit, tags or punctuation. */
internal fun normalizeForMatch(s: String): String {
    val plain = withoutBracketed(s.replace(htmlTags, "")).lowercase().replace(creditTail, "")
    val out = StringBuilder()
    for (c in plain) out.append(if (c.isLetterOrDigit()) c else ' ')
    return out.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
}

/** Same song title, allowing a spelling difference or a suffix ("Song" and "Song - Remastered"). */
internal fun titleMatches(
    ours: String,
    theirs: String?,
): Boolean {
    if (theirs == null) return false
    val a = normalizeForMatch(ours)
    val b = normalizeForMatch(theirs)
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val ta = a.split(' ').toSet()
    val tb = b.split(' ').toSet()
    val shared = ta.intersect(tb).size
    // Scripts written without spaces (Chinese, Japanese) are one word: containment decides.
    if (shared == 0) return minOf(a.length, b.length) >= 2 && (a.contains(b) || b.contains(a))
    val small = minOf(ta.size, tb.size)
    val large = maxOf(ta.size, tb.size)
    return shared * 5 >= small * 4 && shared * 2 >= large
}

private fun artistNames(s: String): List<String> = s.lowercase().split(artistSplit).map(::normalizeForMatch).filter { it.isNotEmpty() }

/** Some artist in common. True when either side names none: there is nothing to judge by. */
internal fun artistMatches(
    ours: String,
    theirs: List<String>,
): Boolean {
    val o = artistNames(ours)
    val t = theirs.flatMap(::artistNames)
    if (o.isEmpty() || t.isEmpty()) return true
    return o.any { x ->
        t.any { y -> x == y || (minOf(x.length, y.length) >= 3 && (x.contains(y) || y.contains(x))) }
    }
}

/**
 * How far in length a hit is from ours (0 when either length is unknown), or null when it is not
 * this song: too far off in length, or by another artist, or under another title.
 */
internal fun matchDistance(
    q: LyricsQuery,
    title: String?,
    artists: List<String>,
    seconds: Double?,
): Double? {
    val ours = q.durationSeconds?.takeIf { it > 0 }
    val d = if (ours != null && seconds != null) abs(seconds - ours) else null
    if (d != null && d > MATCH_TOLERANCE_SECS) return null
    val artistOk = artistMatches(q.artist, artists)
    val sameSong = titleMatches(q.title, title) && artistOk
    // A title in another script ("Qing Tian" and the Chinese title) with the artist and the exact length.
    val sameCut = artistOk && artists.isNotEmpty() && d != null && d <= SAME_CUT_SECS
    return if (sameSong || sameCut) d ?: 0.0 else null
}

/**
 * The hit that is this song, closest in length; rank breaks a tie. Null when none is, which sends
 * the chain on to the next provider rather than showing another song's lyrics.
 */
internal fun <T> List<T>.bestMatch(
    q: LyricsQuery,
    title: (T) -> String?,
    artists: (T) -> List<String>,
    seconds: (T) -> Double?,
): T? =
    withIndex()
        .mapNotNull { (i, c) -> matchDistance(q, title(c), artists(c), seconds(c))?.let { Triple(it, i, c) } }
        .minWithOrNull(compareBy<Triple<Double, Int, T>>({ it.first }, { it.second }))
        ?.third

/** Timed lyrics that run well past the end of the song belong to a longer cut, or another song. */
internal fun Found.fitsLength(seconds: Int?): Boolean {
    val ours = seconds?.takeIf { it > 0 } ?: return true
    val last = lines.flatMap { l -> listOfNotNull(l.timeMs) + l.words.orEmpty().map { it.startMs } }.maxOrNull() ?: return true
    return last / 1000.0 <= ours + LYRICS_OVERRUN_SECS
}
