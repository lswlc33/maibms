package io.github.lswlc33.maibms.protocol.board

import io.github.lswlc33.maibms.data.DeviceCapabilities
import io.github.lswlc33.maibms.transport.DeviceFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GuoxuanProtocolTest {
    @Test
    fun factoryKeepsIndependentReadOnlyIdentity() {
        val protocol = assertNotNull(ReadOnlyBoardProtocol.forFamily(DeviceFamily.Guoxuan))
        assertEquals(DeviceFamily.Guoxuan, protocol.family)
        assertEquals(DeviceCapabilities.Guoxuan, protocol.caps)
        assertTrue(protocol.caps.readOnly)
        assertFalse(protocol.caps.controlCharge)
        assertFalse(protocol.caps.controlDischarge)
        assertEquals("DDA50300FFFD77", protocol.nextRequest(0)!!.joinToString("") { "%02X".format(it.toInt() and 0xFF) })
    }
}
