package io.github.lswlc33.maibms.data

import io.github.lswlc33.maibms.transport.DeviceFamily
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BrandPreviewTest {
    private fun preview(family: DeviceFamily) = UiPreview.presets.single { it.family == family }.snapshot()

    @Test fun everyNamedFamilyHasExactlyOnePresetWithExplicitCapabilitiesAndUniqueIdentity() {
        val expected = DeviceFamily.values().filterNot { it == DeviceFamily.Unknown }.toSet()
        val presets = UiPreview.presets
        assertEquals(expected.size, presets.size)
        assertEquals(expected, presets.map { it.family }.toSet())
        assertEquals(9, presets.count { it.family.supportsDirectConnection })
        assertEquals(4, presets.count { !it.family.supportsDirectConnection })
        assertEquals(presets.size, presets.map { it.key }.toSet().size)
        assertEquals(presets.size, presets.map { it.label }.toSet().size)
        val ids = presets.map { it.snapshot().id }
        assertEquals(presets.size, ids.toSet().size)
        assertTrue(ids.all { it < 0 && it != UiPreview.ID })
        for (preset in presets) {
            val snapshot = preset.snapshot()
            assertTrue(preset.key.isNotBlank())
            assertEquals(preset.family, snapshot.family)
            assertEquals(DeviceCapabilities.forFamily(preset.family), snapshot.capabilities)
            assertEquals(preset.label, snapshot.deviceName)
            assertEquals(preset.label, snapshot.status.deviceName)
            assertEquals(null, snapshot.deviceAddress)
            assertFalse(snapshot.status.connected)
            assertEquals(snapshot, preset.snapshot())
        }
    }

    @Test fun requestedExamplesAndLegacyScreenshotRemainSeparate() {
        val ant = preview(DeviceFamily.Ant)
        assertEquals(DeviceFamily.Ant, UiPreview.presets.first().family)
        assertTrue(ant.deviceName.contains("72117"))
        assertEquals(67, ant.status.soc)
        assertEquals(117.0, ant.status.totalCapAh)
        assertEquals(78.39, ant.status.remainCapAh, 1e-8)
        val rawCapacity = (ant.liveParams.getValue(164).toLong() shl 16) or ant.liveParams.getValue(162).toLong()
        assertEquals(117_000_000L, rawCapacity)
        val luxing = preview(DeviceFamily.LuXing)
        assertTrue(luxing.deviceName.contains("6045"))
        assertEquals(85, luxing.status.soc)
        assertEquals(45.0, luxing.status.totalCapAh)
        assertEquals(38.25, luxing.status.remainCapAh, 1e-8)
        val legacy = UiPreview.snapshot()
        assertEquals(UiPreview.ID, legacy.id)
        assertEquals(UiPreview.DEVICE_NAME, legacy.deviceName)
        assertEquals(114.0, legacy.status.totalCapAh)
        assertEquals(21, legacy.status.cells.size)
    }

    @Test fun numericReadingsAreSelfConsistentAndCellHighlightsAreUnambiguous() {
        for (preset in UiPreview.presets) {
            val snapshot = preset.snapshot()
            val status = snapshot.status
            val caps = assertNotNull(snapshot.capabilities)
            assertTrue(status.soc in 0..100, preset.key)
            if (status.hasReading("capacity")) {
                assertEquals(status.totalCapAh * status.soc / 100.0, status.remainCapAh, 0.051, preset.key)
            }
            if (status.hasReading("power")) {
                assertEquals((status.totalVoltage * status.current).roundToInt(), status.power, preset.key)
            }
            val valid = status.cells.filterNot { it.missing }
            if (valid.isNotEmpty()) {
                assertTrue(caps.perCellVoltage, preset.key)
                assertTrue(status.cells.size <= caps.maxCells, preset.key)
                assertEquals((1..status.cells.size).toList(), status.cells.map { it.index }, preset.key)
                assertTrue(abs(valid.sumOf { it.volt } - status.totalVoltage) <= 0.011, preset.key)
                assertEquals(1, valid.count { it.isMax }, preset.key)
                assertEquals(1, valid.count { it.isMin }, preset.key)
                val max = valid.maxOf { it.volt }
                val min = valid.minOf { it.volt }
                assertEquals(max, status.maxCell.toDouble(), 0.00051, preset.key)
                assertEquals(min, status.minCell.toDouble(), 0.00051, preset.key)
                assertEquals(max - min, status.deltaCell.toDouble(), 0.00051, preset.key)
                assertEquals(valid.map { it.volt }.average(), status.avgCell.toDouble(), 0.00051, preset.key)
            }
        }
    }

    @Test fun nonAntFamiliesNeverAcquireAntParametersOrWriteCapabilities() {
        for (preset in UiPreview.presets.filterNot { it.family == DeviceFamily.Ant }) {
            val snapshot = preset.snapshot()
            val caps = assertNotNull(snapshot.capabilities)
            assertTrue(snapshot.liveParams.isEmpty(), preset.key)
            assertEquals(0, snapshot.status.permissionLevel, preset.key)
            assertEquals(0, snapshot.status.totalCycleAh, preset.key)
            assertEquals(0L, snapshot.status.thisChargeSec, preset.key)
            assertEquals(0L, snapshot.status.lastChargeGapSec, preset.key)
            assertFalse(caps.antDetails, preset.key)
            assertFalse(caps.permission, preset.key)
            assertFalse(caps.controlCharge, preset.key)
            assertFalse(caps.controlDischarge, preset.key)
            assertFalse(caps.controlBalance, preset.key)
            assertTrue(caps.readOnly, preset.key)
            assertTrue(snapshot.identity.keys.none { it in setOf("codeKey", "packId") }, preset.key)
        }
    }

    @Test fun discoveryPreviewsContainOnlySupportedBroadcastSoc() {
        for (family in listOf(DeviceFamily.Xingheng, DeviceFamily.Zhiba, DeviceFamily.Shanchong, DeviceFamily.Xiaoha)) {
            val snapshot = preview(family)
            val xiaoha = family == DeviceFamily.Xiaoha
            assertEquals(DeviceCapabilities.DiscoveryOnly, snapshot.capabilities)
            assertEquals(xiaoha, snapshot.status.hasData)
            assertEquals(if (xiaoha) setOf("soc") else emptySet(), snapshot.status.availableFields)
            assertEquals(if (xiaoha) DeviceFamily.advertisedSoc("HBB20260001SOC073") else 0, snapshot.status.soc)
            assertEquals(BmsStatus(deviceName = snapshot.deviceName),
                snapshot.status.copy(hasData = false, soc = 0, availableFields = null), family.name)
            assertTrue(snapshot.identity.isEmpty())
            assertTrue(snapshot.boardSettings.isEmpty())
        }
    }

    @Test fun boardFieldsFollowTheirOwnDecodersRatherThanAnt() {
        val expectedFields = mapOf(
            DeviceFamily.YanYang to setOf("voltage", "current", "power", "soc", "capacity", "remaining", "soh", "cycles",
                "runtime", "remainingTime", "mos", "balance", "state", "protection", "alarms"),
            DeviceFamily.Jbd to setOf("voltage", "current", "power", "soc", "capacity", "remaining", "cycles", "mos",
                "balance", "state", "protection", "alarms"),
            DeviceFamily.Jikong to setOf("voltage", "current", "power", "soc", "capacity", "remaining", "soh", "cycles",
                "mos", "balance", "state", "protection", "alarms"),
            DeviceFamily.Yadi to setOf("voltage", "soc", "cycles"),
            DeviceFamily.Mingtang to setOf("voltage", "current", "soc", "capacity", "remaining", "balance"),
        )
        val prefixes = mapOf(DeviceFamily.YanYang to "yy.", DeviceFamily.Jbd to "jbd.", DeviceFamily.Jikong to "jk.",
            DeviceFamily.Yadi to "yadi.", DeviceFamily.Mingtang to "mingtang.")
        for ((family, fields) in expectedFields) {
            val snapshot = preview(family)
            assertEquals(fields, snapshot.status.availableFields, family.name)
            assertTrue(snapshot.boardSettings.isNotEmpty(), family.name)
            assertTrue(snapshot.boardSettings.all { it.key.startsWith(prefixes.getValue(family)) }, family.name)
        }
        val yadi = preview(DeviceFamily.Yadi).status
        assertEquals(0.0, yadi.current)
        assertEquals(0, yadi.power)
        assertEquals(0.0, yadi.totalCapAh)
        assertTrue(yadi.temps.isEmpty())
        assertEquals("--", yadi.chMos)
        assertTrue(yadi.protectPairs.isEmpty())
        val mingtang = preview(DeviceFamily.Mingtang).status
        assertEquals(0, mingtang.power)
        assertEquals(0, mingtang.cycles)
        assertFalse(mingtang.hasReading("state"))
        assertEquals("--", mingtang.chMos)
        assertTrue(mingtang.alarmPairs.isEmpty())
        for (family in listOf(DeviceFamily.Jbd, DeviceFamily.Jikong, DeviceFamily.Yadi, DeviceFamily.Mingtang)) {
            assertEquals("--", preview(family).status.runtime, family.name)
            assertEquals(0, preview(family).status.remainDischargeMin, family.name)
        }
        for (family in listOf(DeviceFamily.YanYang, DeviceFamily.Jbd, DeviceFamily.Mingtang)) {
            assertTrue(preview(family).status.current < 0, family.name)
        }
        assertEquals("充电", preview(DeviceFamily.Jikong).status.battState)
        assertTrue(preview(DeviceFamily.Jikong).status.current > 0)
    }

    @Test fun meterIdentityAndTelemetryRespectTableBoundaries() {
        val lanbao = preview(DeviceFamily.LanBao)
        val luxing = preview(DeviceFamily.LuXing)
        for (snapshot in listOf(lanbao, luxing)) {
            val s = snapshot.status
            assertEquals(setOf("voltage", "current", "power", "soc", "capacity", "remaining", "cycles", "state"), s.availableFields)
            assertEquals("--", s.runtime)
            assertEquals("--", s.chMos)
            assertEquals("--", s.disMos)
            assertEquals("--", s.balance)
            assertTrue(s.protectPairs.isEmpty())
            assertTrue(s.alarmPairs.isEmpty())
            assertTrue(snapshot.boardSettings.isEmpty())
            assertTrue(s.current < 0 && s.power < 0)
            assertEquals("放电", s.battState)
            assertTrue(s.deviceName != s.relayBoardName)
        }
        assertTrue(lanbao.status.cells.isEmpty())
        assertEquals(listOf("温度"), lanbao.status.temps.map { it.first })
        assertEquals("--", lanbao.status.avgCell)
        assertEquals(setOf("serialNo", "hwVersion", "swVersion", "batteryType", "cellCount"), lanbao.identity.keys)
        assertEquals(mapOf("cellCount" to "16"), luxing.identity)
        assertEquals("--", luxing.status.swVersion)
        assertEquals("--", luxing.status.batteryType)
        assertEquals(1, assertNotNull(luxing.capabilities).voltageDecimals)
        assertEquals(luxing.status.totalCapAh * luxing.status.soc / 100, luxing.status.remainCapAh, 1e-8)
    }
}
