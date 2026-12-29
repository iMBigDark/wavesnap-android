package com.imbigdark.wavesnap

import com.imbigdark.wavesnap.ml.CoordinateMapper
import com.imbigdark.wavesnap.ml.CoordinateMapper.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CoordinateMapperTest {

    @Test
    fun normalizesWithinUnitBounds() {
        val (nx, ny) = CoordinateMapper.toNormalized(540f, 1200f, 1080, 2400)
        assertEquals(0.5f, nx, 0.0001f)
        assertEquals(0.5f, ny, 0.0001f)
    }

    @Test
    fun scalesRectBetweenResolutions() {
        val scaled = CoordinateMapper.scaleRect(
            rect = IntRect(10, 20, 110, 220),
            srcWidth = 200,
            srcHeight = 400,
            dstWidth = 400,
            dstHeight = 800,
        )
        assertEquals(IntRect(20, 40, 220, 440), scaled)
    }

    @Test
    fun computesMaskBoundsIgnoringNanAndBackground() {
        val mask = floatArrayOf(
            0f, Float.NaN, 0f, 0f,
            0f, 0.9f, 0.8f, 0f,
            0f, 0.7f, 0.1f, 0f,
            0f, 0f, 0f, 0f,
        )
        val bounds = CoordinateMapper.computeMaskBounds(mask, 4, 4, threshold = 0.5f)
        assertNotNull(bounds)
        assertEquals(IntRect(1, 1, 3, 3), bounds)

        val empty = FloatArray(16) { 0.1f }
        assertNull(CoordinateMapper.computeMaskBounds(empty, 4, 4, threshold = 0.5f))
    }

    @Test
    fun computesIouCorrectly() {
        val a = IntRect(0, 0, 10, 10)
        val b = IntRect(5, 0, 15, 10)
        assertEquals(50f / 150f, CoordinateMapper.iou(a, b), 0.001f)
    }
}
