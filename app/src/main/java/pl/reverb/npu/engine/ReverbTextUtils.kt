package pl.reverb.npu.engine

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

object ReverbTextUtils {
    const val REVERB_SAMPLE_RATE = 24000
    const val REVERB_FRAME_RATE = 25
    const val CODEBOOKS = 8

    private const val BLIP_WINDOWS = 12
    private const val SILENCE_DB = -50.0
    private const val SOUND_GAP_WINDOWS = 20

    private val CLOSERS_REGEX = Regex("""["'”’»)\]}]+$""")
    private val EOS_CHARS = setOf('.', '?', '!', ';', '…', '|', '।', '॥', '¿', '¡', '。', '．', '！', '？', '；')
    private val PAUSE_CHARS = setOf(',', ':', '\u2014', '\u00AB', '\u00BB', '、', '，', '：', '〜', '～')

    private val PAUSE_MS = mapOf(
        "." to 375,
        "?" to 500,
        "!" to 250,
        ";" to 400,
        "..." to 1000,
        "," to 130,
        ":" to 250,
        "-" to 200
    )

    fun buildPrompt(language: String, transcript: String, text: String): String {
        return "<|denoise|><|lang_start|>$language<|lang_end|><|instruct_start|>None<|instruct_end|>" +
            "<|text_start|>$transcript $text<|text_end|>"
    }

    private fun spokenWeight(text: String): Double {
        var weight = 0.0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val type = Character.getType(cp).toByte()
            weight += when (type) {
                Character.SPACE_SEPARATOR,
                Character.LINE_SEPARATOR,
                Character.PARAGRAPH_SEPARATOR -> 0.2

                Character.NON_SPACING_MARK,
                Character.COMBINING_SPACING_MARK,
                Character.ENCLOSING_MARK -> 0.0

                Character.CONNECTOR_PUNCTUATION,
                Character.DASH_PUNCTUATION,
                Character.START_PUNCTUATION,
                Character.END_PUNCTUATION,
                Character.INITIAL_QUOTE_PUNCTUATION,
                Character.FINAL_QUOTE_PUNCTUATION,
                Character.OTHER_PUNCTUATION,
                Character.MATH_SYMBOL,
                Character.CURRENCY_SYMBOL,
                Character.MODIFIER_SYMBOL,
                Character.OTHER_SYMBOL -> 0.5

                Character.DECIMAL_DIGIT_NUMBER,
                Character.LETTER_NUMBER,
                Character.OTHER_NUMBER -> 3.5

                else -> 1.0
            }
        }
        return weight
    }

    fun estimateTargetFrames(text: String, referenceText: String, referenceFrames: Int): Double {
        var frames = (spokenWeight(text) / max(spokenWeight(referenceText), 1.0)) * referenceFrames.toDouble()
        if (frames < 50.0) {
            frames = 50.0 * (frames / 50.0).pow(1.0 / 3.0)
        }
        return max(1.0, floor(frames))
    }

    fun roundHalfEven(value: Double): Int {
        val r = round(value)
        return if (abs(r - value) == 0.5 && (r.toLong() % 2L != 0L)) {
            (r - 1.0).toInt()
        } else {
            r.toInt()
        }
    }

    fun pauseAfterSec(chunk: String): Double {
        val trimmed = chunk.trimEnd().replace(CLOSERS_REGEX, "")
        if (trimmed.isEmpty()) return 0.0
        val mark = if (trimmed.endsWith("...")) "..." else trimmed.last().toString()
        return (PAUSE_MS[mark] ?: 0) / 1000.0
    }

    private fun splitAfter(words: List<String>, boundaryChars: Set<Char>): List<List<String>> {
        val runs = mutableListOf<MutableList<String>>(mutableListOf())
        for (word in words) {
            runs.last().add(word)
            val stripped = word.replace(CLOSERS_REGEX, "")
            if (stripped.isNotEmpty() && stripped.last() in boundaryChars) {
                runs.add(mutableListOf())
            }
        }
        return runs.filter { it.isNotEmpty() }
    }

    fun partitionReverbText(
        text: String,
        maxDurationSec: Double,
        durationSecFn: (String) -> Double,
        fitsFn: (String) -> Boolean
    ): List<String> {
        val wordsAll = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (wordsAll.isEmpty()) return emptyList()

        fun fitsWords(words: List<String>): Boolean {
            val chunk = words.joinToString(" ")
            return durationSecFn(chunk) <= maxDurationSec && fitsFn(chunk)
        }

        data class UnitRun(val words: List<String>, val level: Int)

        val boundaries = listOf(EOS_CHARS, PAUSE_CHARS)
        val queue = ArrayDeque(splitAfter(wordsAll, EOS_CHARS).map { UnitRun(it, 0) })
        val chunks = mutableListOf<String>()
        var current = mutableListOf<String>()

        while (queue.isNotEmpty()) {
            val unit = queue.removeFirst()
            val candidate = current + unit.words
            if (fitsWords(candidate)) {
                current = candidate.toMutableList()
            } else if (current.isNotEmpty()) {
                chunks.add(current.joinToString(" "))
                current.clear()
                queue.addFirst(unit)
            } else if (unit.words.size == 1) {
                chunks.add(unit.words[0])
            } else {
                var level = unit.level + 1
                var pieces = if (level < boundaries.size) {
                    splitAfter(unit.words, boundaries[level])
                } else {
                    emptyList()
                }
                if (pieces.size < 2) {
                    level = boundaries.size
                    pieces = unit.words.map { listOf(it) }
                }
                for (i in pieces.indices.reversed()) {
                    queue.addFirst(UnitRun(pieces[i], level))
                }
            }
        }
        if (current.isNotEmpty()) {
            chunks.add(current.joinToString(" "))
        }
        return chunks
    }

    /**
     * Measures active speaking duration of a reference clip (excluding leading/trailing silence
     * and capping internal pauses at 0.5 s), matching Reverb's `speechLength`.
     */
    fun speechLengthSec(
        audio: FloatArray,
        sampleRate: Int = REVERB_SAMPLE_RATE,
        maxPause: Double = 0.5,
        lead: Double = 0.1,
        trail: Double = 0.2
    ): Double {
        val window = sampleRate / 100
        val windows = audio.size / window
        if (windows == 0) return audio.size.toDouble() / sampleRate

        val energies = DoubleArray(windows)
        var total = 0.0
        for (w in 0 until windows) {
            var e = 0.0
            val start = w * window
            for (i in start until start + window) {
                val s = audio[i].toDouble()
                e += s * s
            }
            energies[w] = e
            total += e
        }

        val gain = 0.1 / max(sqrt(total / (windows * window).toDouble()), 1e-8)
        val cap = roundHalfEven(maxPause * 100.0)
        var first = -1
        var last = -1
        var kept = 0
        for (w in 0 until windows) {
            val db = 20.0 * log10(gain * sqrt(energies[w] / window) + 1e-10)
            if (db < SILENCE_DB) continue
            kept += if (first < 0) 1 else 1 + min(w - last - 1, cap)
            if (first < 0) first = w
            last = w
        }
        if (first < 0) return audio.size.toDouble() / sampleRate

        val edges = min(first, roundHalfEven(lead * 100.0)) +
            min(windows - 1 - last, roundHalfEven(trail * 100.0))
        return (kept + edges) / 100.0
    }

    fun trimSilence(
        audio: FloatArray,
        endIdx: Int = audio.size,
        sampleRate: Int = REVERB_SAMPLE_RATE,
        thresholdDb: Double = SILENCE_DB,
        keepSec: Double = 0.1
    ): FloatArray {
        val window = sampleRate / 100
        val windows = endIdx / window
        if (windows <= 0) return audio.copyOfRange(0, max(0, endIdx))

        data class SoundSpan(var first: Int, var last: Int, var loud: Int)
        val sounds = mutableListOf<SoundSpan>()

        for (w in 0 until windows) {
            var energy = 0.0
            val base = w * window
            for (i in base until base + window) {
                val s = audio[i].toDouble()
                energy += s * s
            }
            val db = 20.0 * log10(sqrt(energy / window) + 1e-10)
            if (db < thresholdDb) continue
            val prev = sounds.lastOrNull()
            if (prev != null && w - prev.last <= SOUND_GAP_WINDOWS) {
                prev.last = w
                prev.loud++
            } else {
                sounds.add(SoundSpan(w, w, 1))
            }
        }
        if (sounds.isEmpty()) return audio.copyOfRange(0, endIdx)

        if (sounds.size > 1 && sounds.first().loud <= BLIP_WINDOWS) sounds.removeAt(0)
        if (sounds.size > 1 && sounds.last().loud <= BLIP_WINDOWS) sounds.removeAt(sounds.lastIndex)

        val margin = roundHalfEven(keepSec * 100.0)
        val startWin = max(sounds.first().first - margin, 0)
        val endWin = min(sounds.last().last + 1 + margin, windows)
        return audio.copyOfRange(startWin * window, endWin * window)
    }
}
