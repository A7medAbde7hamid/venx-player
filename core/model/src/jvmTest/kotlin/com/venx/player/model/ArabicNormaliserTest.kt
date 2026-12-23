package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** One case per row of the brief's §4 table, with the corpus strings. */
class ArabicNormaliserTest {

    @Test
    fun lowercasesLatin() {
        assertEquals("hello", ArabicNormaliser.normalise("HELLO"))
    }

    @Test
    fun removesDiacritics() {
        // مُحَمَّد -> محمد
        assertEquals("محمد", ArabicNormaliser.normalise("مُحَمَّد"))
    }

    @Test
    fun removesTatweel() {
        // محـــمد -> محمد
        assertEquals("محمد", ArabicNormaliser.normalise("محـــمد"))
    }

    @Test
    fun foldsAlefForms() {
        assertEquals(ArabicNormaliser.normalise("احمد"), ArabicNormaliser.normalise("أحمد"))
        assertEquals(ArabicNormaliser.normalise("احمد"), ArabicNormaliser.normalise("إحمد"))
        assertEquals(ArabicNormaliser.normalise("احمد"), ArabicNormaliser.normalise("آحمد"))
    }

    @Test
    fun foldsAlefMaqsura() {
        assertEquals(ArabicNormaliser.normalise("مصطفي"), ArabicNormaliser.normalise("مصطفى"))
    }

    @Test
    fun foldsTehMarbuta() {
        assertEquals(ArabicNormaliser.normalise("ليله"), ArabicNormaliser.normalise("ليلة"))
    }

    @Test
    fun foldsHamzaCarriers() {
        assertEquals(ArabicNormaliser.normalise("مؤمن"), ArabicNormaliser.normalise("مؤمن"))
        assertEquals(ArabicNormaliser.normalise("ئ"), ArabicNormaliser.normalise("ي"))
        assertEquals(ArabicNormaliser.normalise("و"), ArabicNormaliser.normalise("ؤ"))
    }

    @Test
    fun keepsPunctuationAndSpaces() {
        // sq-04: the old app kept the comma, and the corpus pins it.
        assertEquals("hello, goodbye", ArabicNormaliser.normalise("Hello, Goodbye"))
    }

    @Test
    fun isIdempotent() {
        val once = ArabicNormaliser.normalise("أحمد مُحَمَّد")
        assertEquals(once, ArabicNormaliser.normalise(once))
    }
}
