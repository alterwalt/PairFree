package io.github.omegadestroyer.pairfree.protocol

import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunPeq
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

class SquiglinkImportTest {
    private val blank = "Filter 10: OFF PK Fc 0 Hz Gain 0.0 dB Q 0.000"
    private val real = "Filter 1: ON PK Fc 105.25 Hz Gain -2.15 dB Q 0.707"
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun actualSixKhzExportHasNineFiltersAndAnEmptyExportSlot() {
        val raw = repoFile("data/earfun/presets/squiglink-6khz-regression.txt").readText()
        assertEquals(11, raw.windowed(2).count { it == "\r\n" })
        assertTrue(raw.contains(blank))
        val eq = ParametricTxt.parse(raw)
        EarfunPeq.validate(eq)
        assertEquals(-3.5, eq.preampDb)
        assertEquals(listOf(30.0, 68.0, 180.0, 250.0, 450.0, 770.0, 1200.0, 4400.0, 6000.0), eq.filters.map { it.frequencyHz })
        assertEquals(listOf(.4, -1.3, .9, -3.1, -.8, 1.5, 3.5, 5.1, -2.4), eq.filters.map { it.gainDb })
        assertEquals(listOf(1.9, 1.2, 1.8, .5, 1.2, 2.0, .7, 1.9, .6), eq.filters.map { it.q })
        assertTrue(eq.filters.all { it.type == ParametricFilterType.PEAKING && it.enabled })
        val frames = EarfunPeq.frames(eq, true)
        assertEquals(10, frames.size)
        assertEquals("ff04000a001d0e01aaff2e012c000010000d", hex(frames.last()))
        assertEquals(9, eq.filters.size) // Padding exists only on the wire.
    }

    @TestFactory fun everyFilterCountPreservesParametersAndPadsOnlyWireSlots() = (1..10).map { count ->
        dynamicTest("$count configured filters, with and without empty export slots") {
            val expected = ParametricEq(-6.25, List(count) { i ->
                ParametricFilter(ParametricFilterType.entries[i % 3], 1200.125, -2.123456, .712345, i % 4 != 3)
            })
            val lines = expected.filters.mapIndexed { i, f ->
                val type = listOf("PK", "LSC", "HSC")[i % 3]
                "Filter ${i + 1}: ${if (f.enabled) "ON" else "OFF"} $type Fc ${f.frequencyHz} Hz Gain ${f.gainDb} dB Q ${f.q}"
            }
            for (padded in listOf(false, true)) {
                val text = (listOf("Preamp: -6.25 dB") + lines + if (padded) List(10 - count) { blank } else emptyList()).joinToString("\r\n")
                val parsed = ParametricTxt.parse(text)
                assertEquals(expected, parsed)
                EarfunPeq.validate(parsed)
                val frames = EarfunPeq.frames(parsed, true)
                assertEquals(10, frames.size)
                frames.forEachIndexed { slot, bytes ->
                    val frame = FrameParser().feed(bytes).single()
                    assertEquals(0x001D, frame.vendor); assertEquals(0x0E01, frame.command)
                    assertEquals(0xA1 + slot, frame.payload[0].toInt() and 255)
                    if (slot >= count || !expected.filters[slot].enabled)
                        assertEquals("ff04000a001d0e01${(0xA1 + slot).toString(16)}fe89012c000010000d", hex(bytes))
                }
                assertEquals(expected, parsed)
            }
        }
    }

    @Test fun onlyExactEmptyDisabledPeakingSlotsAreOmitted() {
        val validOff = "Filter 2: OFF PK Fc 100 Hz Gain 0 dB Q 1"
        val parsed = ParametricTxt.parse("$blank\n$real\n$blank\n$validOff\n$blank")
        assertEquals(2, parsed.filters.size)
        assertEquals(ParametricTxt.parse(real), ParametricTxt.parse("$real\nfilter: off peq fc -0.0 hz gain +0e8 db q .000"))
        assertEquals(ParametricFilter(ParametricFilterType.PEAKING, 100.0, 0.0, 1.0, false), parsed.filters.last())
        for (invalid in listOf(blank.replace("OFF", "ON"), blank.replace("Gain 0.0", "Gain 1.0"),
            blank.replace("Q 0.000", "Q 0.700"), blank.replace("Fc 0", "Fc 20"),
            blank.replace("PK", "LSC"), blank.replace("PK", "HSC"), blank.replace("Fc 0", "Fc 1e999"),
            blank.replace("Fc 0", "Fc 1e-999"), blank.replace("Q 0.000", "Q 1e-999"))) {
            assertThrows(IllegalArgumentException::class.java, {
                EarfunPeq.validate(ParametricTxt.parse("$real\n$invalid"))
            }, invalid)
        }
        assertThrows(IllegalArgumentException::class.java) { ParametricTxt.parse(blank) }
        assertThrows(IllegalArgumentException::class.java) { ParametricTxt.parse("$real\n${blank.substringBefore(" Q")}") }
        assertThrows(IllegalArgumentException::class.java) { ParametricTxt.parse(List(11) { real }.joinToString("\n") + "\n$blank") }
        assertEquals(10, ParametricTxt.parse(List(10) { real }.joinToString("\n") + "\n$blank").filters.size)
    }
}
