package eus.busdonostia.app.ui.components

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentWidthAllocationTest {
    @Test
    fun `mantiene anchos equitativos cuando todos los segmentos caben en el reparto igual`() {
        val widths = computeSegmentWidths(totalWidth = 288, desiredWidths = intArrayOf(64, 80, 84), minWidth = 48)
        assertArrayEquals(intArrayOf(96, 96, 96), widths)
    }

    @Test
    fun `redistribuye ancho con water-filling para evitar saltos de linea en 288dp`() {
        val es = computeSegmentWidths(totalWidth = 288, desiredWidths = intArrayOf(52, 100, 109), minWidth = 48)
        assertArrayEquals(intArrayOf(79, 100, 109), es)
        assertEquals(288, es.sum())

        val eu = computeSegmentWidths(totalWidth = 288, desiredWidths = intArrayOf(68, 106, 104), minWidth = 48)
        assertArrayEquals(intArrayOf(78, 106, 104), eu)
        assertEquals(288, eu.sum())

        val en = computeSegmentWidths(totalWidth = 288, desiredWidths = intArrayOf(30, 100, 73), minWidth = 48)
        assertArrayEquals(intArrayOf(94, 100, 94), en)
        assertEquals(288, en.sum())
    }

    @Test
    fun `reparte proporcionalmente sin romper suma ni minimo cuando los anchos naturales exceden el contenedor`() {
        val widths = computeSegmentWidths(totalWidth = 240, desiredWidths = intArrayOf(60, 120, 140), minWidth = 48)
        assertEquals(240, widths.sum())
        assertTrue(widths.all { it >= 48 })
        assertTrue(widths[2] > widths[1] && widths[1] > widths[0])
    }
}
