package io.github.omegadestroyer.pairfree.protocol.earfun

import io.github.omegadestroyer.pairfree.protocol.*
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class EarfunPeqTest {
    private val peak = ParametricFilter(ParametricFilterType.PEAKING, 1000.0, -2.5, 1.0)
    private val eq = ParametricEq(-6.25, listOf(peak))
    private fun hex(b: ByteArray) = b.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    private fun reject(eq: ParametricEq) { assertThrows(IllegalArgumentException::class.java) { EarfunPeq.frames(eq, true) } }

    @Test fun matchesUnmodifiedReferenceSerializerByteForByte() {
        val root = Json.parseToJsonElement(repoFile("data/earfun/parametric_vectors.json").readText()).jsonObject
        for (item in root.getValue("vectors").jsonArray) {
            val o = item.jsonObject
            val filters = o.getValue("filters").jsonArray.map { element ->
                val f = element.jsonObject
                val type = when (f.getValue("type").jsonPrimitive.content) {
                    "lowshelf" -> ParametricFilterType.LOW_SHELF
                    "highshelf" -> ParametricFilterType.HIGH_SHELF
                    else -> ParametricFilterType.PEAKING
                }
                ParametricFilter(type, f.getValue("frequency").jsonPrimitive.double, f.getValue("gain").jsonPrimitive.double, f.getValue("q").jsonPrimitive.double)
            }
            val actual = EarfunPeq.frames(ParametricEq(o.getValue("preamp_db").jsonPrimitive.double, filters), true)
            assertEquals(o.getValue("frames").jsonArray.map { it.jsonPrimitive.content }, actual.map(::hex))
        }
    }

    @Test fun allSlotsHaveTheExplicitPreampAndUnusedSlotsAreNeutral() {
        val frames = EarfunPeq.frames(eq)
        assertEquals(10, frames.size)
        assertEquals("ff04000a001d0e01a1fe890bb8ff6a10000d", hex(frames.first()))
        for (i in 1..9) assertEquals("ff04000a001d0e01${(161+i).toString(16)}fe89012c000010000d", hex(frames[i]))
        val parser = FrameParser()
        frames.forEach {
            val f = parser.feed(it).single()
            assertEquals(0x001D, f.vendor); assertEquals(0x0E01, f.command); assertEquals(10, f.payload.size)
        }
    }

    @Test fun hardwareDiagnosticUsesSignedBigEndianAndNineNeutralSlots() {
        for (gain in listOf(0.0, -12.0)) {
            val preset = ParametricEq(-6.0, listOf(peak.copy(gainDb = gain, q = .7)))
            assertThrows(IllegalArgumentException::class.java) { EarfunPeq.frames(preset) }
            val frames = EarfunPeq.frames(preset, true)
            assertEquals(10, frames.size)
            assertEquals("ff04000a001d0e01a1fe980bb8${if (gain == 0.0) "0000" else "fd30"}0b330d", hex(frames[0]))
            for (i in 1..9) assertEquals("ff04000a001d0e01${(161+i).toString(16)}fe98012c000010000d", hex(frames[i]))
        }
    }

    @Test fun disabledFiltersKeepTheirSlotButSendNeutral() {
        val filters = listOf(peak.copy(enabled = false), peak.copy(type = ParametricFilterType.HIGH_SHELF))
        val frames = EarfunPeq.frames(eq.copy(filters = filters))
        assertEquals("ff04000a001d0e01a1fe89012c000010000d", hex(frames[0]))
        assertEquals("ff04000a001d0e01a2fe890bb8ff6a10000b", hex(frames[1]))
        assertEquals(-2.5, filters[0].gainDb)
    }

    @Test fun roundingRequiresExplicitAcceptanceAndDoesNotMutateOriginals() {
        val original = eq.copy(preampDb = -6.123, filters = listOf(peak.copy(frequencyHz = 31.5, q = .707, gainDb = -1.234)))
        val changes = EarfunPeq.adjustments(original)
        assertEquals(setOf("preamp_db", "frequency_hz", "gain_db", "q"), changes.map { it.parameter }.toSet())
        assertThrows(IllegalArgumentException::class.java) { EarfunPeq.frames(original) }
        assertEquals(10, EarfunPeq.frames(original, true).size)
        assertEquals(31.5, original.filters[0].frequencyHz)
        assertEquals(.707, original.filters[0].q)
        assertEquals(95.0 / 3, changes.first { it.parameter == "frequency_hz" }.transmitted)
    }

    @Test fun rejectsInvalidCountsAndEveryOutOfRangeOrNonFiniteParameter() {
        reject(eq.copy(filters = emptyList())); reject(eq.copy(filters = List(11) { peak }))
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -15.01, .01)) reject(eq.copy(preampDb = v))
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 19.9, 20000.1)) reject(eq.copy(filters = listOf(peak.copy(frequencyHz = v))))
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -12.1, 12.1)) reject(eq.copy(filters = listOf(peak.copy(gainDb = v))))
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0, .249, 15.001)) reject(eq.copy(filters = listOf(peak.copy(q = v))))
        reject(eq.copy(filters = listOf(peak.copy(q = 0.0, enabled = false))))
    }

    @Test fun inclusiveRangeBoundariesAreAccepted() {
        assertEquals(10, EarfunPeq.frames(ParametricEq(-15.0, listOf(peak.copy(frequencyHz = 20.0, gainDb = -12.0, q = .25)))).size)
        assertEquals(10, EarfunPeq.frames(ParametricEq(0.0, listOf(peak.copy(frequencyHz = 20000.0, gainDb = 12.0, q = 15.0)))).size)
    }

    @Test fun tw700OnlyIncludingTheSharedAiModelRow() {
        assertEquals("TW700", EarfunPeq.identifiedCode(" earfun air pro 4+ "))
        assertNull(EarfunPeq.identifiedCode("EarFun Air Pro 4+AI"))
        val model = EarfunModels.of("TW700")!!
        assertFalse(EarfunSession(model).supportsParametricEq) // Ambiguous row alone is insufficient.
        assertFalse(EarfunSession(model, "TW700AI").supportsParametricEq)
        for (m in EarfunModels.ALL) {
            val s = EarfunSession(m, "TW700")
            if ("TW700" in m.codes) assertEquals(10, s.parametricEqFrames(eq).size)
            else assertThrows(IllegalArgumentException::class.java) { s.parametricEqFrames(eq) }
        }
        val talk = EarfunTalk(model, "TW700")
        assertEquals(50L, talk.pacing.gapMs)
        for (frame in talk.session.parametricEqFrames(eq)) {
            assertTrue(talk.allowed(frame)); assertEquals(0L, talk.replyMs(frame))
        }
    }

    @Test fun graphicFramesAreUnaffectedByNativeCapability() {
        val model = EarfunModels.of("TW700")!!
        val positions = List(10) { it - 5 }
        assertEquals(EarfunSession(model).eqFrames(positions)!!.map(::hex), EarfunSession(model, "TW700").eqFrames(positions)!!.map(::hex))
        assertEquals(10, EarfunSession(model, "TW700").eqFrames(positions)!!.size)
    }
}
