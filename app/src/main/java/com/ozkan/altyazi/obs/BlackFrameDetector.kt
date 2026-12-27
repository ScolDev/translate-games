package com.ozkan.altyazi.obs

/**
 * Spots the all-black picture OBS returns when its capture source is hidden or not hooked.
 * Works on a small ARGB sample of each frame.
 */
class BlackFrameDetector {

    private var blackFrames = 0

    /** True after several black frames in a row: worth telling the user. */
    val hint: Boolean get() = blackFrames >= HINT_AFTER

    /** @return true when this frame is black */
    fun accept(argb: IntArray): Boolean {
        val black = argb.isNotEmpty() && argb.count(::isDark) * 100 >= argb.size * DARK_PERCENT
        blackFrames = if (black) (blackFrames + 1).coerceAtMost(HINT_AFTER) else 0
        return black
    }

    fun reset() {
        blackFrames = 0
    }

    private fun isDark(color: Int): Boolean {
        val r = color shr 16 and 0xFF
        val g = color shr 8 and 0xFF
        val b = color and 0xFF
        // Rec. 601 luma in integer form.
        return (r * 299 + g * 587 + b * 114) / 1000 <= MAX_DARK_LUMA
    }

    companion object {
        const val SAMPLE_WIDTH = 32
        const val SAMPLE_HEIGHT = 18
        private const val MAX_DARK_LUMA = 16
        private const val DARK_PERCENT = 98
        private const val HINT_AFTER = 3
    }
}
