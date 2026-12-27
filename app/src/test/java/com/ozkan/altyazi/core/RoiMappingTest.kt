package com.ozkan.altyazi.core

import com.ozkan.altyazi.data.Roi
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class RoiMappingTest {

    private val bottomStrip = floatArrayOf(0f, 0.8f, 1f, 1f)
    private val delta = 1e-6f

    private fun map(rotation: Int) =
        RoiMapping.displayToSensor(bottomStrip[0], bottomStrip[1], bottomStrip[2], bottomStrip[3], rotation)

    @Test
    fun `no rotation is identity`() = assertArrayEquals(bottomStrip, map(0), delta)

    @Test
    fun `90 degrees maps the bottom strip to the sensor's right column`() =
        assertArrayEquals(floatArrayOf(0.8f, 0f, 1f, 1f), map(90), delta)

    @Test
    fun `180 degrees maps the bottom strip to the sensor's top strip`() =
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 0.2f), map(180), delta)

    @Test
    fun `270 degrees maps the bottom strip to the sensor's left column`() =
        assertArrayEquals(floatArrayOf(0f, 0f, 0.2f, 1f), map(270), delta)

    @Test
    fun `negative rotation is normalized`() = assertArrayEquals(map(270), map(-90), delta)

    @Test
    fun `pixel rectangle of a region`() =
        assertArrayEquals(intArrayOf(64, 533, 1152, 166), RoiMapping.pixelRect(Roi.STREAM_DEFAULT, 1280, 720))

    @Test
    fun `a full region covers the whole picture`() =
        assertArrayEquals(intArrayOf(0, 0, 1280, 720), RoiMapping.pixelRect(Roi(0f, 0f, 1f, 1f), 1280, 720))

    @Test
    fun `pixel rectangle stays inside the picture and is never empty`() {
        assertArrayEquals(intArrayOf(0, 0, 100, 50), RoiMapping.pixelRect(Roi(-0.5f, -0.5f, 1.5f, 1.5f), 100, 50))
        assertArrayEquals(intArrayOf(99, 49, 1, 1), RoiMapping.pixelRect(Roi(1f, 1f, 1f, 1f), 100, 50))
    }
}
