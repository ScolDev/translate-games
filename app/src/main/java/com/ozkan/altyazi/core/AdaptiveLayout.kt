package com.ozkan.altyazi.core

/** Layout decisions that depend on the window's shape. Pure Kotlin so they are unit-testable. */
object AdaptiveLayout {

    enum class Split {
        /** Picture on the left, subtitles on the right. */
        SIDE_BY_SIDE,

        /** Picture on top, subtitles below. */
        STACKED,
    }

    private const val COMPACT_WIDTH_DP = 600

    fun split(widthDp: Int, heightDp: Int): Split = if (heightDp > widthDp) Split.STACKED else Split.SIDE_BY_SIDE

    /** Too narrow to fit a row of labelled controls. */
    fun compact(widthDp: Int): Boolean = widthDp < COMPACT_WIDTH_DP

    /**
     * Top of the floating button [stack] on a seam of length [seam]: centered, unless that would cover
     * the [picture] reaching down from the top of the seam and the stack fits below it. All lengths
     * share one unit.
     */
    fun seamStackTop(seam: Float, picture: Float, stack: Float, margin: Float): Float {
        val centered = (seam - stack) / 2f
        val below = picture + margin
        return if (centered >= below || below + stack > seam) centered else below
    }

    /** Width over height of a [width]×[height] frame once [rotationDegrees] has turned it upright. */
    fun uprightAspect(width: Int, height: Int, rotationDegrees: Int): Float =
        if (rotationDegrees % 180 == 0) width.toFloat() / height else height.toFloat() / width
}
