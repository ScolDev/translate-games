package com.ozkan.altyazi.obs

import org.junit.Assert.assertEquals
import org.junit.Test

class BlackFrameDetectorTest {

    private val size = BlackFrameDetector.SAMPLE_WIDTH * BlackFrameDetector.SAMPLE_HEIGHT

    private fun gray(level: Int) = (0xFF shl 24) or (level shl 16) or (level shl 8) or level
    private fun frame(bright: Int, level: Int = 0) = IntArray(size) { if (it < bright) gray(255) else gray(level) }

    @Test
    fun `dark frames are black up to the luma threshold`() {
        val detector = BlackFrameDetector()
        assertEquals(true, detector.accept(frame(bright = 0)))
        assertEquals(true, detector.accept(frame(bright = 0, level = 16)))
        assertEquals(false, detector.accept(frame(bright = 0, level = 17)))
    }

    @Test
    fun `at least 98 percent of samples must be dark`() {
        val detector = BlackFrameDetector()
        // 576 samples: 11 bright ones leave 98.09% dark, 12 leave 97.9%.
        assertEquals(true, detector.accept(frame(bright = 11)))
        assertEquals(false, detector.accept(frame(bright = 12)))
    }

    @Test
    fun `an empty sample is not black`() {
        assertEquals(false, BlackFrameDetector().accept(IntArray(0)))
    }

    @Test
    fun `hint after three consecutive black frames`() {
        val detector = BlackFrameDetector()
        detector.accept(frame(0))
        detector.accept(frame(0))
        assertEquals(false, detector.hint)
        detector.accept(frame(0))
        assertEquals(true, detector.hint)
    }

    @Test
    fun `a picture clears the hint and restarts the count`() {
        val detector = BlackFrameDetector()
        repeat(3) { detector.accept(frame(0)) }
        detector.accept(frame(bright = size))
        assertEquals(false, detector.hint)
        repeat(2) { detector.accept(frame(0)) }
        assertEquals(false, detector.hint)
    }

    @Test
    fun `reset clears the hint`() {
        val detector = BlackFrameDetector()
        repeat(3) { detector.accept(frame(0)) }
        detector.reset()
        assertEquals(false, detector.hint)
    }
}
