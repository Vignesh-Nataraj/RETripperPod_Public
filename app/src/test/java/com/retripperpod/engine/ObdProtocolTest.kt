package com.retripperpod.engine

import org.junit.Assert.*
import org.junit.Test

class ObdProtocolTest {
    @Test fun parsesStandardRpmPid() {
        assertEquals(1726, ObdProtocol.rpm("41 0C 1A F8"))
        assertEquals(1000, ObdProtocol.rpm("010C\rSEARCHING...\r41 0C 0F A0\r"))
        assertEquals(0, ObdProtocol.rpm("410C0000"))
        assertNull(ObdProtocol.rpm("NO DATA"))
        assertNull(ObdProtocol.rpm("410C1A"))
    }
    @Test fun estimatesOnlyCalibratedUnambiguousGears() {
        val ratios = listOf(100f, 75f, 55f, 40f, 32f)
        assertEquals(3, ObdProtocol.estimateGear(2750, 50f, ratios))
        assertNull(ObdProtocol.estimateGear(2750, 0f, ratios))
        assertNull(ObdProtocol.estimateGear(2750, 50f, emptyList()))
        assertNull(ObdProtocol.estimateGear(1900, 50f, ratios.reversed()))
        assertNull(ObdProtocol.estimateGear(2375, 50f, ratios))
    }
}
