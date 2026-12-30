package pl.czytacz.tts

/** Dialogue punctuation must not reach Reverb's verbalizer as a spoken symbol.
 * Preserve internal hyphens and signed numbers, and never edit the book text.
 */
internal object ReverbSpokenText {
    private val dashOnly = Regex("[-\u2010\u2011\u2012\u2013\u2014\u2015]+")
    private val dialoguePrefix = Regex("""^[-\u2010\u2011\u2012\u2013\u2014\u2015]+(?=\p{L})""")
    private val whitespace = Regex("\\s+")

    fun word(original: String): String {
        val clean = PolishNormalizer.clean(original)
        if (dashOnly.matches(clean)) return ""
        val text = dialoguePrefix.replaceFirst(clean, "")
        return PolishNormalizer.word(text)
    }

    /** Collapse empty spoken tokens without changing original character offsets. */
    fun compact(spoken: String): String = spoken.replace(whitespace, " ").trim()
}
