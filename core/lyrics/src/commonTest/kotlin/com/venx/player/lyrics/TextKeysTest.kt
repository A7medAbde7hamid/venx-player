package com.venx.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The comparison that decides whether a sidecar's own title and artist are this track's.
 *
 * Arabic first: diacritics, tatweel, the alef and ya forms, Arabic-Indic digits. Then the
 * transliteration bridge, which must not turn a different artist into a match.
 */
class TextKeysTest {

    @Test
    fun diacriticsDoNotChangeTheTitle() {
        assertEquals(TextKeys.compareKey("يا مسافر"), TextKeys.compareKey("يَا مْسَافِر"))
    }

    @Test
    fun tatweelAndAlefFormsFold() {
        assertEquals(TextKeys.compareKey("أنا"), TextKeys.compareKey("انا"))
        assertEquals(TextKeys.compareKey("إيه"), TextKeys.compareKey("ايه"))
        assertEquals(TextKeys.compareKey("يــا"), TextKeys.compareKey("يا"))
    }

    @Test
    fun taMarbutaAndYaFormsFold() {
        assertEquals(TextKeys.compareKey("أغنية"), TextKeys.compareKey("اغنيه"))
        assertEquals(TextKeys.compareKey("على"), TextKeys.compareKey("علي"))
    }

    @Test
    fun arabicIndicDigitsFoldToAscii() {
        assertEquals(TextKeys.compareKey("مسافر ٢"), TextKeys.compareKey("مسافر 2"))
        assertEquals(TextKeys.compareKey("مسافر ۲"), TextKeys.compareKey("مسافر 2"))
    }

    @Test
    fun caseAndPunctuationFold() {
        assertEquals(TextKeys.compareKey("Ya Msafer!"), TextKeys.compareKey("ya  msafer"))
        assertEquals(TextKeys.compareKey("Café"), TextKeys.compareKey("cafe"))
    }

    @Test
    fun transliterationMeetsOnTheConsonantSkeleton() {
        assertEquals(TextKeys.transliterationKey("يا مسافر"), TextKeys.transliterationKey("Ya Msafer"))
        assertEquals(TextKeys.transliterationKey("عمرو دياب"), TextKeys.transliterationKey("Amr Diab"))
    }

    @Test
    fun aTransliteratedTitleIsSimilarButNotIdentical() {
        val similarity = TextKeys.similarity("يا مسافر", "Ya Msafer")

        assertTrue("transliteration should clear the different-track bar: $similarity", similarity >= 0.60)
        assertTrue("transliteration must not read as an exact match: $similarity", similarity < 1.0)
    }

    @Test
    fun aDifferentArtistStaysBelowTheBar() {
        val similarity = TextKeys.similarity("عمرو دياب", "Tamer Hosny")

        assertTrue("different artists must be rejected: $similarity", similarity < 0.60)
    }

    @Test
    fun differentArabicTitlesStayBelowTheBar() {
        val similarity = TextKeys.similarity("يا مسافر", "انت ايه")

        assertTrue("different titles must be rejected: $similarity", similarity < 0.60)
    }

    @Test
    fun blankSidesAreNotAMatch() {
        assertEquals(1.0, TextKeys.similarity("", ""), 0.0)
        assertEquals(0.0, TextKeys.similarity("يا مسافر", ""), 0.0)
    }

    @Test
    fun fileNamesAreComparedOnTheFoldedBaseName() {
        assertEquals(TextKeys.nameKey("03 - يا مسافر"), TextKeys.nameKey("03 - يَا مْسَافِر"))
        assertEquals(TextKeys.nameKey("03 - Track"), TextKeys.nameKey("03 - track"))
    }
}
