package com.ozkan.altyazi.core

import com.ozkan.altyazi.core.AdaptiveLayout.Split
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveLayoutTest {

    @Test
    fun `a window taller than wide is stacked`() {
        assertEquals(Split.STACKED, AdaptiveLayout.split(widthDp = 411, heightDp = 891))
        assertEquals(Split.STACKED, AdaptiveLayout.split(widthDp = 800, heightDp = 801))
    }

    @Test
    fun `a window at least as wide as tall is side by side`() {
        assertEquals(Split.SIDE_BY_SIDE, AdaptiveLayout.split(widthDp = 891, heightDp = 411))
        assertEquals(Split.SIDE_BY_SIDE, AdaptiveLayout.split(widthDp = 800, heightDp = 800))
    }

    @Test
    fun `compact is below 600 dp of width`() {
        assertTrue(AdaptiveLayout.compact(widthDp = 599))
        assertFalse(AdaptiveLayout.compact(widthDp = 600))
    }

    @Test
    fun `the button stack is centered on the seam when that clears the picture`() {
        assertEquals(138f, AdaptiveLayout.seamStackTop(seam = 400f, picture = 100f, stack = 124f, margin = 8f), 0.01f)
        // Portrait: nothing to avoid.
        assertEquals(0f, AdaptiveLayout.seamStackTop(seam = 56f, picture = 0f, stack = 56f, margin = 0f), 0.01f)
    }

    @Test
    fun `the button stack moves below the picture when centering would cover it`() {
        assertEquals(208f, AdaptiveLayout.seamStackTop(seam = 400f, picture = 200f, stack = 124f, margin = 8f), 0.01f)
    }

    @Test
    fun `the button stack stays centered when it does not fit below the picture`() {
        assertEquals(88f, AdaptiveLayout.seamStackTop(seam = 300f, picture = 200f, stack = 124f, margin = 8f), 0.01f)
    }

    @Test
    fun `an unrotated or upside-down frame keeps its aspect`() {
        assertEquals(16f / 9f, AdaptiveLayout.uprightAspect(1920, 1080, rotationDegrees = 0), 0.001f)
        assertEquals(16f / 9f, AdaptiveLayout.uprightAspect(1920, 1080, rotationDegrees = 180), 0.001f)
    }

    @Test
    fun `a quarter-turned frame swaps its aspect`() {
        assertEquals(9f / 16f, AdaptiveLayout.uprightAspect(1920, 1080, rotationDegrees = 90), 0.001f)
        assertEquals(3f / 4f, AdaptiveLayout.uprightAspect(640, 480, rotationDegrees = 270), 0.001f)
    }
}
