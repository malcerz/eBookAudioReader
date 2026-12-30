package pl.czytacz.tts

import org.junit.Assert.*
import org.junit.Test

class ReverbSpokenTextTest {
    private fun spoken(text: String): String = ReverbSpokenText.compact(
        TextSplitter.words(text).joinToString(" ") { ReverbSpokenText.word(text.substring(it.start,it.end)) }
    )

    @Test fun dialogueMarkersAreSilent() {
        for (marker in listOf("-", "\u2013", "\u2014", "\u2015", "--")) {
            assertEquals("Dzień dobry!", spoken("$marker Dzień dobry!"))
            assertEquals("Dzień dobry!", spoken(marker+"Dzień dobry!"))
            assertEquals("Tak odpowiedział Jan.", spoken("Tak $marker odpowiedział Jan."))
        }
    }

    @Test fun signedNumbersAndCompoundsRetained() {
        assertEquals("minus piętnaście stopni", spoken("-15 stopni"))
        assertEquals("biało-czerwony", spoken("biało-czerwony"))
        assertEquals("Co robisz?", spoken("— Co robisz?"))
        assertEquals("Natychmiast!", spoken("- Natychmiast!"))
    }

    @Test fun noOriginalTextChanges() {
        val original="– Dzień dobry!"
        val words=TextSplitter.words(original)
        assertEquals(2, words[1].start)
        assertEquals("Dzień dobry!", spoken(original))
        assertEquals("– Dzień dobry!", original)
    }
}
