package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunPeq
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File

class ParametricEditorTest {
    private fun fixture(): String = File("../../data/earfun/presets/squiglink-regression.txt").readText()
    @Test fun exactHardwarePresetWithCrLfAndDuplicatesSurvivesEditorRestoration() {
        val text = fixture()
        assertEquals(11, text.windowed(2).count { it == "\r\n" })
        val eq = ParametricTxt.parse(text)
        EarfunPeq.validate(eq)
        assertEquals(-3.6, eq.preampDb)
        assertEquals(listOf(28.0,68.0,180.0,250.0,440.0,800.0,1200.0,1200.0,4600.0,15000.0), eq.filters.map { it.frequencyHz })
        assertEquals(listOf(.4,-1.3,.9,-3.1,-.8,1.6,3.5,-.7,5.3,-11.8), eq.filters.map { it.gainDb })
        assertEquals(listOf(1.3,1.1,1.8,.5,1.5,2.0,.7,2.0,1.8,.5), eq.filters.map { it.q })
        val draft = ParametricDraft.from(ParametricPreset("Hardware", eq))
        val restored = ParametricDraft.decode(draft.encode())
        // Calculating every displayed slider position cannot quantize the draft.
        restored.filters.forEach { f ->
            ParametricControl.FREQUENCY.position(f.hz.toDouble()); ParametricControl.GAIN.position(f.gain.toDouble()); ParametricControl.Q.position(f.q.toDouble())
        }
        assertEquals(eq, restored.preset().eq)
        assertEquals(10, EarfunPeq.frames(eq, true).size)
        assertTrue(EarfunPeq.adjustments(eq).isNotEmpty())
        assertThrows(IllegalArgumentException::class.java) { restored.add() }
    }
    @Test fun incompleteSignedDecimalInputSurvivesSavedStateWithoutReset() {
        for (s in listOf("", "-", ".", "-.", "+", "−", "-3.", "-3.6", "−3,6")) {
            assertTrue(DecimalInput.accepts(s, true), s)
            val draft = ParametricDraft("Draft", s, listOf(ParametricFilterDraft(gain = s)))
            assertEquals(draft, ParametricDraft.decode(draft.encode()))
        }
        assertEquals(-3.6, DecimalInput.number("−3,6"))
        assertEquals("-3.6", DecimalInput.toggleSign("3.6"))
        assertEquals("", DecimalInput.toggleSign("-"))
        for (s in listOf("-", "-1", "1..2", "NaN", "Infinity", "words")) assertFalse(DecimalInput.accepts(s, false))
        for (s in listOf("", "-", ".", "-.")) assertNull(DecimalInput.value(s))
    }
    @Test fun octaveDefaultsOnlyInitializeNewFilters() {
        var draft = ParametricDraft("New")
        repeat(9) { draft = draft.add() }
        assertEquals(listOf(31.5,63.0,126.0,252.0,504.0,1008.0,2016.0,4032.0,8064.0,16128.0), draft.filters.map { it.hz.toDouble() })
        val duplicate = ParametricDraft("Duplicates", filters = listOf(ParametricFilterDraft(hz="1200"),ParametricFilterDraft(hz="1200")))
        assertEquals(duplicate.filters, duplicate.add().filters.take(2))
        assertEquals("2400.0", duplicate.add().filters.last().hz)
        assertEquals("20000.0", ParametricDraft("High", filters=listOf(ParametricFilterDraft(hz="15000"))).add().filters.last().hz)
    }
    @Test fun logarithmicAndLinearSlidersCoverTheirRanges() {
        for (control in ParametricControl.entries) {
            assertEquals(control.min, control.value(0)); assertEquals(control.max, control.value(10000))
            assertEquals(0, control.position(control.min)); assertEquals(10000, control.position(control.max))
        }
        assertEquals(0.0, ParametricControl.GAIN.value(5000))
        assertEquals(-7.5, ParametricControl.PREAMP.value(5000))
        assertEquals(kotlin.math.sqrt(20.0*20000), ParametricControl.FREQUENCY.value(5000), .1)
        assertEquals(kotlin.math.sqrt(.25*15), ParametricControl.Q.value(5000), .001)
    }
    @Test fun malformedImportsCannotProduceAPartialPreset() {
        for (text in listOf("", fixture()+"Filter 11: ON PK Fc 100 Hz Gain 0 dB Q 1\r\n", fixture().replace("Gain -11.8", "Gain nope"), fixture()+"Include: remote.txt")) {
            assertThrows(IllegalArgumentException::class.java) { ParametricTxt.parse(text) }
        }
        val invalid = ParametricDraft("Invalid", preamp="-.")
        assertThrows(IllegalArgumentException::class.java) { invalid.preset() }
        assertEquals("-.", invalid.preamp)
    }
    @Test fun responseAddsEveryDuplicateAndHonorsDisabledStateAndPreamp() {
        val peak = ParametricFilter(ParametricFilterType.PEAKING, 1200.0, 3.5, .7)
        val other = peak.copy(gainDb = -.7, q = 2.0)
        assertEquals(3.5, ParametricResponse.filterDb(peak, 1200.0), 1e-8)
        assertEquals(-.8, ParametricResponse.db(ParametricEq(-3.6, listOf(peak,other)), 1200.0), 1e-8)
        assertEquals(-.1, ParametricResponse.db(ParametricEq(-3.6, listOf(peak,other.copy(enabled=false))), 1200.0), 1e-8)
        for (type in listOf(ParametricFilterType.LOW_SHELF, ParametricFilterType.HIGH_SHELF)) {
            val f = peak.copy(type=type, gainDb=6.0)
            assertEquals(3.0, ParametricResponse.filterDb(f,1200.0),1e-8)
            assertEquals(6.0, ParametricResponse.filterDb(f, if(type==ParametricFilterType.LOW_SHELF) 1.0 else 23999.0),.001)
        }
    }
}
