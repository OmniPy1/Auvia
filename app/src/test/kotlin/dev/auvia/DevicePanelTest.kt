package dev.auvia

import org.junit.Assert.assertEquals
import org.junit.Test

class DevicePanelTest {
    private val usual = DeviceSignals(Heat.NORMAL, false, false, 80, false)

    @Test fun displayRequestsOnlyUseActuallyReportedModes() {
        val rates = listOf(60f, 120f, 165f, 60f, Float.NaN, -1f)
        assertEquals(listOf(60f, 120f, 165f), availableRates(rates))
        assertEquals(0f, requestedRate(DisplayPace.AUTO, rates), 0f)
        assertEquals(60f, requestedRate(DisplayPace.SAVER, rates), 0f)
        assertEquals(60f, requestedRate(DisplayPace.BALANCED, rates), 0f)
        assertEquals(165f, requestedRate(DisplayPace.FLUID, rates), 0f)
        assertEquals(120f, requestedRate(DisplayPace.CUSTOM, rates, 120f), 0f)
        assertEquals(0f, requestedRate(DisplayPace.CUSTOM, rates, 144f), 0f)
        assertEquals(0f, requestedRate(DisplayPace.FLUID, emptyList()), 0f)
        assertEquals(90f, requestedRate(DisplayPace.FLUID, listOf(60f, 90f)), 0f)
    }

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

    @Test fun roomyPhonesUseMoreThreadsAndTightPhonesStayShort() {
        assertEquals(LocalPace(512, 6), localPace(8_000_000_000L, 3_000_000_000L, false, 8))
        assertEquals(LocalPace(256, 2), localPace(8_000_000_000L, 3_000_000_000L, true, 8))
        assertEquals(LocalPace(256, 2), localPace(4_000_000_000L, 800_000_000L, false, 8))
        assertEquals(LocalPace(512, 3), localPace(4_000_000_000L, 2_000_000_000L, false, 4))
        assertEquals("Monday\nMorning brief at 8:00.\nPinned tea", writtenBrief("Monday", 8, listOf("Pinned tea")))
        assertEquals("The morning notification is off.", writtenBrief("", -1, emptyList()))
    }
    @Test fun nativePaceReducesWorkUnderHeatAndBatterySaver() {
        fun pace(heat: Heat?, saver: Boolean = false, cores: Int = 8) =
            localPace(8_000_000_000L, 3_000_000_000L, false, cores, heat, saver)
        assertEquals(LocalPace(512, 6), pace(Heat.NORMAL))
        assertEquals(LocalPace(384, 4), pace(Heat.LIGHT))
        assertEquals(LocalPace(256, 2), pace(Heat.MODERATE))
        assertEquals(LocalPace(256, 2), pace(Heat.NORMAL, true))
        assertEquals(LocalPace(128, 1), pace(Heat.SEVERE))
        assertEquals(LocalPace(128, 1), pace(Heat.CRITICAL, true))
        assertEquals(LocalPace(256, 1), pace(Heat.NORMAL, true, 1))
    }

}
