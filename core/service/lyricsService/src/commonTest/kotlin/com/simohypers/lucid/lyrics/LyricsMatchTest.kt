package com.simohypers.lucid.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsMatchTest {
    private fun query(
        title: String,
        artist: String,
        seconds: Int? = 200,
    ) = LyricsQuery(videoId = "x", title = title, artist = artist, album = null, durationSeconds = seconds)

    private data class Hit(
        val name: String,
        val artists: List<String>,
        val seconds: Double?,
    )

    private fun List<Hit>.pick(q: LyricsQuery) = bestMatch(q, { it.name }, { it.artists }, { it.seconds })

    @Test
    fun normalizeDropsAsidesCreditsAndPunctuation() {
        assertEquals("peach", normalizeForMatch("Peach (feat. Alec Benjamin)"))
        assertEquals("peach", normalizeForMatch("Peach feat. Alec Benjamin"))
        assertEquals("die for you", normalizeForMatch("Die For You [Official Video]"))
        assertEquals("don t stop", normalizeForMatch("Don't Stop!"))
        assertEquals("song", normalizeForMatch("<em>Song</em>"))
    }

    @Test
    fun sameTitleThroughSpellingAndSuffix() {
        assertTrue(titleMatches("Die For You", "die for you"))
        assertTrue(titleMatches("Die For You (Remix)", "Die For You"))
        assertTrue(titleMatches("Save Your Tears", "Save Your Tears - Remastered"))
        assertTrue(titleMatches("\u6674\u5929", "\u6674\u5929"))
    }

    @Test
    fun otherTitlesDontMatch() {
        assertFalse(titleMatches("Die For You", "Glimpse of Us"))
        assertFalse(titleMatches("Sometimes", "Sometimes I Wonder Why It Hurts"))
        assertFalse(titleMatches("Faded", null))
        assertFalse(titleMatches("", "Faded"))
    }

    @Test
    fun artistsShareOneName() {
        assertTrue(artistMatches("Alok, Alan Walker", listOf("Alan Walker")))
        assertTrue(artistMatches("The Weeknd", listOf("The Weeknd", "Ariana Grande")))
        assertTrue(artistMatches("Sia", listOf("Sia Furler")))
        assertFalse(artistMatches("Sia", listOf("Joji")))
        // Nothing to judge by on a side: not a reason to refuse.
        assertTrue(artistMatches("Sia", emptyList()))
    }

    @Test
    fun picksTheSongNotTheNearestLength() {
        val hits =
            listOf(
                Hit("Glimpse of Us", listOf("Joji"), 200.0),
                Hit("Die For You", listOf("The Weeknd"), 203.0),
                Hit("Die For You", listOf("Starset"), 200.0),
            )
        assertEquals(hits[1], hits.pick(query("Die For You", "The Weeknd")))
    }

    @Test
    fun noHitIsBetterThanAnotherSong() {
        val hits = listOf(Hit("Glimpse of Us", listOf("Joji"), 200.0), Hit("Die For You", listOf("The Weeknd"), 260.0))
        assertNull(hits.pick(query("Die For You", "The Weeknd")))
        assertNull(listOf(Hit("Peach", listOf("Someone Else"), 200.0)).pick(query("Faded", "Alan Walker")))
    }

    @Test
    fun titleInAnotherScriptNeedsTheArtistAndTheExactLength() {
        val hit = Hit("\u6674\u5929", listOf("Jay Chou"), 200.0)
        assertEquals(hit, listOf(hit).pick(query("Qing Tian", "Jay Chou", 201)))
        assertNull(listOf(hit).pick(query("Qing Tian", "Jay Chou", 204)))
        assertNull(listOf(hit).pick(query("Qing Tian", "Someone Else", 200)))
    }

    @Test
    fun unknownLengthsRankByOrder() {
        val hits = listOf(Hit("Faded", listOf("Alan Walker"), null), Hit("Faded", listOf("Alan Walker"), null))
        assertEquals(hits[0], hits.pick(query("Faded", "Alan Walker", null)))
    }

    private fun found(vararg timesMs: Long) = Found(timesMs.map { LyricLine(timeMs = it, text = "la") })

    @Test
    fun timedLyricsMustFitTheSong() {
        assertTrue(found(1000, 150_000, 215_000).fitsLength(200))
        assertFalse(found(1000, 150_000, 260_000).fitsLength(200))
        // Nothing to compare: kept.
        assertTrue(found(1000, 900_000).fitsLength(null))
        assertTrue(Found(emptyList(), instrumental = true).fitsLength(200))
        assertTrue(Found(listOf(LyricLine(timeMs = null, text = "plain"))).fitsLength(200))
    }
}
