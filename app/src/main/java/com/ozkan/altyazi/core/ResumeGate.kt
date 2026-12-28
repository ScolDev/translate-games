package com.ozkan.altyazi.core

/**
 * Keeps the subtitle that is already on screen when detection resumes from being read aloud again.
 *
 * The first frame read after [arm] is the baseline. A committed line that matches it must not be
 * spoken. Matching follows [SpeechQueuePolicy], but with the looser similarity [SubtitleStabilizer]
 * groups reads by, because the baseline is one raw read. The gate disarms on the first other line, or
 * once the screen goes blank as the stabilizer defines it, so later repeats behave normally.
 *
 * Not thread-safe: confine it to the thread that analyzes frames.
 */
class ResumeGate {

    private var armed = false
    private var baseline: String? = null
    private var blankFrames = 0

    fun arm() {
        armed = true
        baseline = null
        blankFrames = 0
    }

    /** Takes the text read from every analyzed frame, blank when there is no subtitle. */
    fun observe(frameText: String) {
        if (!armed) return
        val onScreen = baseline ?: frameText.also { baseline = it }
        blankFrames = if (frameText.isBlank()) blankFrames + 1 else 0
        // A blank baseline leaves nothing to mute; otherwise single missed reads are tolerated.
        if (onScreen.isBlank() || blankFrames >= SubtitleStabilizer.EMPTY_FRAMES_TO_CLEAR) armed = false
    }

    /** Whether the committed [text] may be read aloud. */
    fun shouldSpeak(text: String): Boolean {
        val onScreen = baseline
        if (!armed || onScreen == null) return true
        if (SpeechQueuePolicy.isSameLine(text, onScreen, SubtitleStabilizer.SAME_THRESHOLD)) return false
        armed = false
        return true
    }
}
