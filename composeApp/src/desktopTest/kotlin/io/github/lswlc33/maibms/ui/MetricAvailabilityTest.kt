package io.github.lswlc33.maibms.ui

import io.github.lswlc33.maibms.data.UiPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class MetricAvailabilityTest {
    @Test fun mingTangDoesNotTurnMissingPowerIntoZero() {
        val status = UiPreview.presets.first { it.key == "mingtang" }.snapshot().status
        val metrics = status.metrics().associateBy { it.label }
        assertNotEquals("--", metrics.getValue("电流").value)
        assertEquals("--", metrics.getValue("功率").value)
    }
    @Test fun reportedZeroPowerRemainsARealZero() {
        val status = UiPreview.presets.first { it.key == "ant" }.snapshot().status.copy(power = 0)
        assertEquals("0", status.metrics().first { it.label == "功率" }.value)
    }
}
