package com.valkyrie.companion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SubGHz Viewer/Trimmer's pure core: .sub RAW parse, re-serialize, and the drag-selection ->
 * pulse-range trim (extracted from the Compose screen so it runs as a plain JVM unit test).
 */
class SubRawTest {
    private val sample = """
        Filetype: Flipper SubGhz RAW File
        Version: 1
        Frequency: 433920000
        Preset: FuriHalSubGhzPresetOok650Async
        Protocol: RAW
        RAW_Data: 100 -200 300 -400 500
        RAW_Data: -600 700 -800
    """.trimIndent()

    @Test fun parsesMetaAndConcatenatesRawDataLines() {
        val p = parseSubRaw(sample)
        assertEquals("433920000", p.meta["Frequency"])
        assertEquals("FuriHalSubGhzPresetOok650Async", p.meta["Preset"])
        assertArrayEquals(intArrayOf(100, -200, 300, -400, 500, -600, 700, -800), p.durations)
    }

    @Test fun ignoresBlankLinesAndNonNumericTokens() {
        val p = parseSubRaw("Frequency: 868350000\n\nRAW_Data: 10 x -20  40\n")
        assertEquals("868350000", p.meta["Frequency"])
        assertArrayEquals(intArrayOf(10, -20, 40), p.durations)
    }

    @Test fun buildRoundTripsStandardCapture() {
        val p = parseSubRaw(sample)
        val rebuilt = parseSubRaw(buildSubText(p.meta, p.durations))
        assertEquals(p.meta["Frequency"], rebuilt.meta["Frequency"])
        assertEquals(p.meta["Preset"], rebuilt.meta["Preset"])
        assertArrayEquals(p.durations, rebuilt.durations)
    }

    @Test fun buildFillsDefaultsWhenMetaMissing() {
        val t = buildSubText(emptyMap(), intArrayOf(1, -2, 3))
        assertTrue(t.contains("Frequency: 433920000"))
        assertTrue(t.contains("Preset: FuriHalSubGhzPresetOok650Async"))
        assertTrue(t.contains("Protocol: RAW"))
        assertTrue(t.contains("RAW_Data: 1 -2 3"))
    }

    // Regression: a custom-preset capture must keep its Custom_preset_data, or the trimmed file
    // replays on the default modulation and never fires on a real receiver.
    @Test fun buildPreservesCustomPresetData() {
        val meta = linkedMapOf(
            "Frequency" to "433920000",
            "Preset" to "FuriHalSubGhzPresetCustom",
            "Custom_preset_data" to "02 0D 03 07 08 32 0B 06",
        )
        val t = buildSubText(meta, intArrayOf(100, -100))
        assertTrue("keeps the custom preset name", t.contains("Preset: FuriHalSubGhzPresetCustom"))
        assertTrue("keeps the register blob", t.contains("Custom_preset_data: 02 0D 03 07 08 32 0B 06"))
        assertEquals("02 0D 03 07 08 32 0B 06", parseSubRaw(t).meta["Custom_preset_data"])
    }

    @Test fun buildOmitsCustomDataForStandardPreset() {
        val meta = mapOf("Preset" to "FuriHalSubGhzPresetOok650Async", "Custom_preset_data" to "AA BB")
        assertFalse(buildSubText(meta, intArrayOf(1)).contains("Custom_preset_data"))
    }

    // ---- trim: equal-magnitude pulses each span 1/N of the drawn width, so fractions map linearly ----
    private val eqPulses = IntArray(10) { if (it % 2 == 0) 100 else -100 }

    @Test fun trimFullSpanKeepsEverything() {
        assertArrayEquals(eqPulses, subTrimRange(eqPulses, 0f, 1f))
    }

    @Test fun trimMiddleKeepsPulsesThatCrossTheSpan() {
        // 0.25..0.75 over 10 equal pulses: first pulse whose span crosses 0.25 is index 2; last that
        // begins before 0.75 is index 7 -> [2,8).
        assertArrayEquals(eqPulses.copyOfRange(2, 8), subTrimRange(eqPulses, 0.25f, 0.75f))
    }

    @Test fun trimIsOrderIndependent() {
        assertArrayEquals(subTrimRange(eqPulses, 0.2f, 0.6f), subTrimRange(eqPulses, 0.6f, 0.2f))
    }

    @Test fun trimDegenerateSpanIsNull() {
        assertNull(subTrimRange(eqPulses, 0.5f, 0.5f))
        assertNull(subTrimRange(IntArray(0), 0f, 1f))
    }

    @Test fun trimWeightsByDuration() {
        // one long pulse then two short: abs [900,50,50], total 1000. Selecting 0..0.5 covers only the
        // first pulse (it alone spans 0..0.9), proving the map is duration-weighted, not index-uniform.
        assertArrayEquals(intArrayOf(900), subTrimRange(intArrayOf(900, -50, 50), 0f, 0.5f))
    }
}
