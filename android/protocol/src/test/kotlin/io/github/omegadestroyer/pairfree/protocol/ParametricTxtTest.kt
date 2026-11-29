package io.github.omegadestroyer.pairfree.protocol

import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunPeq
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ParametricTxtTest {
    private val peak = "Filter 1: ON PK Fc 105.25 Hz Gain -2.15 dB Q 0.707"
    private fun reject(text: String) { assertThrows(IllegalArgumentException::class.java) { ParametricTxt.parse(text) } }

    @Test fun autoEqPreservesEveryParameter() {
        val eq = ParametricTxt.parse("Preamp: -6.25 dB\n$peak\nFilter 2: ON LSC Fc 90 Hz Gain 4.5 dB Q 0.7\nFilter 3: ON HSC Fc 8000 Hz Gain -1.75 dB Q 0.71")
        assertEquals(-6.25, eq.preampDb)
        assertEquals(listOf(ParametricFilterType.PEAKING, ParametricFilterType.LOW_SHELF, ParametricFilterType.HIGH_SHELF), eq.filters.map { it.type })
        assertEquals(ParametricFilter(ParametricFilterType.PEAKING, 105.25, -2.15, .707), eq.filters[0])
        assertEquals(.71, eq.filters[2].q)
    }

    @Test fun squiglinkWithBomCrLfCommentsAndFlexibleWhitespace() {
        val eq = ParametricTxt.parse("\uFEFF# Squiglink export\r\n preamp: -3.2 db # headroom\r\n filter\t1: on pk fc 1e3 hz gain +2.3 db q .75\r\n")
        assertEquals(-3.2, eq.preampDb)
        assertEquals(ParametricFilter(ParametricFilterType.PEAKING, 1000.0, 2.3, .75), eq.filters.single())
    }

    @Test fun apoHeadersDisabledFiltersAndShelfDefaultQ() {
        val eq = ParametricTxt.parse("Filter Settings file\nRoom EQ V5.40\nNotes: local export\nFilter 1: OFF LS Fc 100 Hz Gain 3 dB\nFilter 2: ON HS Fc 9000 Hz Gain -2 dB Q 1")
        assertEquals(0.0, eq.preampDb)
        assertFalse(eq.filters[0].enabled)
        assertEquals(0.6703195605671526, eq.filters[0].q, 1e-12)
        assertEquals(3.0, eq.filters[0].gainDb)
        assertEquals(1.0, eq.filters[1].q)
    }

    @Test fun allowsExactlyTenIndependentFiltersWithoutSortingOrCollapsing() {
        val eq = ParametricTxt.parse((10 downTo 1).joinToString("\n") { "Filter $it: ON PK Fc ${100+it} Hz Gain ${it/10.0} dB Q ${it.toDouble()}" })
        assertEquals(10, eq.filters.size)
        assertEquals((10 downTo 1).map { (100+it).toDouble() }, eq.filters.map { it.frequencyHz })
    }

    @Test fun apoFilterNumbersAreOptionalLabelsAndNeverAReasonToDropFilters() {
        val eq = ParametricTxt.parse(listOf(peak, peak, peak.replace("Filter 1:", "Filter:"), peak.replace("Filter 1:", "Filter 99:")).joinToString("\n"))
        assertEquals(4, eq.filters.size)
        assertTrue(eq.filters.all { it == eq.filters.first() })
    }

    @Test fun explicitShelfQIsPreservedForAllAliases() {
        for (type in listOf("LS", "LSC", "HS", "HSC")) {
            assertEquals(.707, ParametricTxt.parse(peak.replace("PK", type)).filters.single().q)
        }
    }

    @Test fun rejectsExcessFiltersAndDuplicatePreamp() {
        reject((1..11).joinToString("\n") { peak.replace("Filter 1:", "Filter $it:") })
        reject("Preamp: 0 dB\nPreamp: -1 dB\n$peak")
        reject(" "); reject("Preamp: -3 dB"); reject("# comment only")
    }

    @Test fun rejectsUnsupportedApoProcessingAndMalformedFiltersRatherThanIgnoringThem() {
        for (line in listOf("Include: another.txt", "Channel: L", "GraphicEQ: 100 3; 1000 0", "Copy: L=R", "Preamp: NaN dB", "Preamp: 1e999 dB", "unexpected text")) reject("$peak\n$line")
        for (bad in listOf("LP", "HP", "NO", "LS 6dB")) reject(peak.replace("PK", bad))
        reject(peak.substringBefore(" Q"))
        reject(peak.replace("105.25", "NaN")); reject(peak.replace("0.707", "Infinity"))
        reject(peak.replace("105.25", "1e999")); reject(peak.replace("-2.15", "-2,15"))
        reject("$peak extra"); reject("x".repeat(ParametricTxt.MAX_CHARS + 1))
    }

    @Test fun parsedValuesAreValidatedAgainstTw700WithoutClamping() {
        for (bad in listOf(peak.replace("105.25", "0"), peak.replace("-2.15", "13"), peak.replace("0.707", "0"))) {
            val eq = ParametricTxt.parse(bad)
            assertThrows(IllegalArgumentException::class.java) { EarfunPeq.validate(eq) }
        }
    }
}
