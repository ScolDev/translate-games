package com.ozkan.altyazi.core

/**
 * Keeps the subtitle that is already on screen when detection resumes from being read aloud again.
 *
 * The first frame read after [arm] is the baseline. A committed line that matches it (by the rules of
 * [SpeechQueuePolicy]) must not be spoken. The gate disarms on the first other line, or once the
 * screen goes blank, so later repeats behave normally.
 *
 * Not thread-safe: confine it to the thread that analyzes frames.
 */
class ResumeGate {

    private var armed = false
    private var baseline: String? = null

    fun arm() {
        armed = true
        baseline = null
    }

    /** Takes the text read from every analyzed frame, blank when there is no subtitle. */
    fun observe(frameText: String) {
        if (!armed) return
        if (baseline == null) baseline = frameText
        // A blank frame either is the baseline (nothing to mute) or shows that the line is gone.
        if (frameText.isBlank()) armed = false
    }

    /** Whether the committed [text] may be read aloud. */
    fun shouldSpeak(text: String): Boolean {
        val onScreen = baseline
        if (!armed || onScreen == null) return true
        if (SpeechQueuePolicy.isSameLine(text, onScreen)) return false
        armed = false
        return true
    }
}
