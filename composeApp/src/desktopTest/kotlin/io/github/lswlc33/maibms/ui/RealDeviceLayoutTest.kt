package io.github.lswlc33.maibms

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RealDeviceLayoutTest {
    @Test fun physicalPixelsRetainFractionalLogicalSize() {
        val portrait = viewportForPixels(ShotPixelSize(1156, 2510), 3f)
        assertEquals(480, portrait.densityDpi)
        assertEquals(1156f / 3f, portrait.widthDp)
        assertEquals(2510f / 3f, portrait.heightDp)
        assertEquals(listOf(ShotPixelSize(1156, 2510), ShotPixelSize(2510, 1156)), parseShotPixelSizes("1156x2510/2510x1156"))
    }
    @Test fun invalidViewportsFailExplicitly() {
        assertFailsWith<IllegalArgumentException> { viewportForPixels(ShotPixelSize(1156, 2510), 0f) }
        assertFailsWith<IllegalArgumentException> { parseShotPixelSizes("0x2510") }
    }
    @Test fun allFiveScalesHaveEveryRepairScene() {
        assertEquals(listOf(.7f, .85f, 1f, 1.15f, 1.3f), REAL_DEVICE_REPAIR_SCALES)
        assertEquals(30, REAL_DEVICE_REPAIR_SCENES.size)
        assertEquals(30, REAL_DEVICE_REPAIR_SCENES.map { it.name }.toSet().size)
        REAL_DEVICE_REPAIR_SCALES.forEach { scale ->
            assertEquals(RealDeviceRepairKind.values().toSet(), REAL_DEVICE_REPAIR_SCENES.filter { it.scale == scale }.map { it.kind }.toSet())
        }
    }
    @Test fun temperatureCoordinateClustersDistinguishThreeColumnsAndTwoRows() {
        assertEquals(3, coordinateClusters(listOf(0f, 100f, 200f, 0f, 100f, 200f), 2f).size)
        assertEquals(2, coordinateClusters(listOf(0f, 0f, 0f, 50f, 50f, 50f), 2f).size)
    }
}
