package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.protocol.earfun.*
import kotlinx.coroutines.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File

class ParametricFilterCountTest {
    private class Store : TextStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String) { values[key] = value }
    }
    private fun fixture() = File("../../data/earfun/presets/squiglink-6khz-regression.txt").readText()
    private fun Equalizer.openNative() {
        val session = EarfunSession(EarfunModels.of("TW700")!!, "TW700")
        val target = BandEqTarget(EarfunBandEq(session, session.model.eq!!), EarfunParametricTarget(session))
        open("test", EarfunModels.model("TW700"), target.layout, target)
    }

    @TestFactory fun oneThroughTenFiltersSurviveStorageSelectionAndEditing() = (1..10).map { count ->
        dynamicTest("$count filters remain $count through the local workflow and selection") { runBlocking {
            val real = fixture().lineSequence().filter { "ON PK" in it }.toList() +
                "Filter 10: OFF HSC Fc 6000 Hz Gain 0 dB Q 0.600"
            val text = (listOf("Preamp: -3.5 dB") + real.take(count)).joinToString("\r\n")
            val preset = ParametricPreset("Count $count", ParametricTxt.parse(text))
            val store = Store()
            val sent = mutableListOf<List<ByteArray>>()
            val equalizer = Equalizer(store, this, { sent += it }).also { it.openNative() }
            val library = ParametricPresets(store)
            library.save(preset)
            val loaded = ParametricPresets(store).load().single()
            assertEquals(preset, loaded)
            val draft = ParametricDraft.decode(ParametricDraft.from(loaded).encode())
            assertEquals(count, draft.filters.size)
            assertEquals(preset, draft.preset())
            val edited = draft.copy(filters = draft.filters.mapIndexed { i, f -> if (i == count - 1) f.copy(gain = "-1.123456") else f }).preset()
            library.save(edited)
            assertEquals(edited, ParametricPresets(store).load().single())
            assertEquals(count, edited.eq.filters.size)
            assertEquals(preset.eq.filters.dropLast(1), edited.eq.filters.dropLast(1))
            assertEquals(-1.123456, edited.eq.filters.last().gainDb)
            assertTrue(sent.isEmpty())
            assertFalse(equalizer.state.value!!.known)
            equalizer.applyParametric(loaded, true)
            delay(Equalizer.SEND_AFTER_MS + 50)
            assertEquals(loaded, equalizer.state.value!!.setting.parametric)
            assertEquals(count, ParametricDraft.from(equalizer.state.value!!.setting.parametric!!).filters.size)
            assertEquals(1, sent.size); assertEquals(10, sent.single().size)
            assertEquals(edited, library.load().single()) // Selection does not rewrite the local draft.
        } }
    }

    @Test fun actualNineFilterImportAfterTenFiltersClearsSlotAA() = runBlocking {
        val store = Store()
        val sent = mutableListOf<List<ByteArray>>()
        val equalizer = Equalizer(store, this, { sent += it }).also { it.openNative() }
        val ten = ParametricPreset("Ten", ParametricTxt.parse(File("../../data/earfun/presets/squiglink-regression.txt").readText()))
        equalizer.applyParametric(ten, true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        val previous = equalizer.state.value!!.setting
        val nine = ParametricPreset("Six kHz", ParametricTxt.parse(fixture()))
        ParametricPresets(store).save(nine)
        assertEquals(9, ParametricDraft.from(ParametricPresets(store).load().single()).filters.size)
        assertEquals(previous, equalizer.state.value!!.setting)
        assertEquals(1, sent.size)
        equalizer.applyParametric(nine, true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertEquals(listOf(10, 10), sent.map { it.size })
        fun last(batch: List<ByteArray>) = FrameParser().feed(batch.last()).single().payload
        assertFalse(last(sent[0]).sliceArray(5..6).contentEquals(byteArrayOf(0, 0)))
        assertArrayEquals(byteArrayOf(0xAA.toByte(), 0xFF.toByte(), 0x2E, 0x01, 0x2C, 0, 0, 0x10, 0, 0x0D), last(sent[1]))
        assertEquals(nine, equalizer.state.value!!.setting.parametric)
        assertEquals(nine, ParametricPresets(store).load().single())
    }
}
