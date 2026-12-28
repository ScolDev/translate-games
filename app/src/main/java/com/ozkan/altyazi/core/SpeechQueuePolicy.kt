package com.ozkan.altyazi.core

/**
 * Decides what the speaker should say for each presented line.
 *
 * Lines are compared by their recognized (source) text, because translations of the same subtitle can
 * differ between calls. The last [WINDOW] spoken lines are remembered, so a line that is committed
 * again, even slightly misread or alternating with another one, is not read twice. A subtitle that
 * grows word by word (typewriter effect) replaces the newest line, and queue mode only speaks what is
 * new. Pure Kotlin so the rules are unit-testable; the Android speaker only executes the result.
 */
class SpeechQueuePolicy {

    enum class Mode { FLUSH, ADD }

    data class Utterance(val text: String, val mode: Mode)

    private data class Entry(val key: String, val spoken: String)

    /** The last spoken lines, newest last. */
    private val window = ArrayDeque<Entry>()

    /**
     * Returns what to speak for [text], or null when there is nothing new to say. [key] is the source
     * text that [text] was translated from.
     */
    fun next(text: String, queue: Boolean, key: String = text): Utterance? {
        val entry = Entry(normalize(key), normalize(text))
        if (entry.key.isEmpty() || entry.spoken.isEmpty()) return null
        val newest = window.lastOrNull()
        if (newest != null && extends(entry.key, newest.key)) {
            window[window.lastIndex] = entry
            return extension(entry, newest, queue)
        }
        if (isRepeat(entry.key)) return null
        window.addLast(entry)
        if (window.size > WINDOW) window.removeFirst()
        return Utterance(entry.spoken, if (queue) Mode.ADD else Mode.FLUSH)
    }

    /** Forgets the spoken lines, so the same text is spoken in full again. */
    fun reset() {
        window.clear()
    }

    private fun extends(current: String, previous: String) =
        current.length > previous.length && current.startsWith(previous, ignoreCase = true)

    private fun extension(entry: Entry, previous: Entry, queue: Boolean): Utterance? {
        if (!entry.key.substring(previous.key.length).any { it.isLetterOrDigit() }) return null
        if (!queue) return Utterance(entry.spoken, Mode.FLUSH)
        if (!entry.spoken.startsWith(previous.spoken, ignoreCase = true)) return Utterance(entry.spoken, Mode.ADD)
        val suffix = newPart(entry.spoken, previous.spoken)
        return if (suffix.any { it.isLetterOrDigit() }) Utterance(suffix, Mode.ADD) else null
    }

    /** Short lines are only compared with the newest one, longer ones with any remembered line. */
    private fun isRepeat(key: String): Boolean {
        val candidates = if (key.length < MIN_FUZZY_LENGTH) listOfNotNull(window.lastOrNull()) else window
        return candidates.any { isSameLine(key, it.key) }
    }

    /** The part of [current] after [previous], backed up to the start of a word that [previous] cut in half. */
    private fun newPart(current: String, previous: String): String {
        val cut = previous.length
        val midWord = current.getOrNull(cut)?.isLetterOrDigit() == true && previous.last().isLetterOrDigit()
        val start = if (midWord) current.lastIndexOf(' ', cut - 1) + 1 else cut
        return current.substring(start).trim()
    }

    companion object {
        private const val WINDOW = 2
        private const val MIN_FUZZY_LENGTH = 12
        private const val SIMILARITY = 0.90
        private val WHITESPACE = Regex("\\s+")
        private val NUMBER = Regex("\\d+")

        /**
         * Whether [text] is [other] read again: short lines must match exactly, longer ones only have
         * to reach [similarity]. A different number always makes a different line.
         */
        internal fun isSameLine(text: String, other: String, similarity: Double = SIMILARITY): Boolean {
            val a = normalize(text)
            val b = normalize(other)
            if (a.length < MIN_FUZZY_LENGTH) return a.equals(b, ignoreCase = true)
            return numbersIn(a) == numbersIn(b) && TextSimilarity.ratio(a, b) >= similarity
        }

        private fun normalize(text: String) = text.trim().replace(WHITESPACE, " ")

        private fun numbersIn(text: String) = NUMBER.findAll(text).map { it.value }.toList()
    }
}
