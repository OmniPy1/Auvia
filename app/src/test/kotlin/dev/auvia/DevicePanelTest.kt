package dev.auvia

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePanelTest {
    private val usual = DeviceSignals(Heat.NORMAL, false, false, 80, false)

    @Test fun thermalPressureOutranksPowerAndMemory() {
        val limited = usual.copy(saver = true, lowMemory = true)
        assertEquals(Guidance.MEMORY, guidance(limited))
        assertEquals(Guidance.COOL, guidance(limited.copy(heat = Heat.SEVERE)))
        assertEquals(Guidance.COOL, guidance(usual.copy(heat = Heat.SHUTDOWN)))
        assertEquals(Guidance.GENTLE, guidance(usual.copy(heat = Heat.MODERATE)))
    }

    @Test fun unknownSignalsDoNotClaimHealthyOperation() {
        assertEquals(Guidance.UNKNOWN, guidance(usual.copy(heat = null)))
        assertEquals(Guidance.UNKNOWN, guidance(usual.copy(lowMemory = null)))
        assertEquals(Guidance.UNKNOWN, guidance(usual.copy(battery = null)))
        assertEquals(Guidance.STANDARD, guidance(usual))
    }

    @Test fun lowBatteryAndPowerSavingAreSeparate() {
        val low = usual.copy(battery = 20)
        assertEquals(Guidance.POWER, guidance(low))
        assertEquals(Guidance.POWER, guidance(low.copy(charging = null)))
        assertEquals(Guidance.STANDARD, guidance(low.copy(charging = true)))
        assertEquals(Guidance.POWER, guidance(usual.copy(charging = true, saver = true)))
    }
}
