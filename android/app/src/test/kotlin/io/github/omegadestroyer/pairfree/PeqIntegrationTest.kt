package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.protocol.earfun.*
import kotlinx.coroutines.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** Native filters and upstream's adjustable graphic bands share storage, not restrictions or writers. */
class PeqIntegrationTest {
    private class Store : TextStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String) { values[key] = value }
    }
    private val model = EarfunModels.model("TW700")
    private fun target(): BandEqTarget {
        val session = EarfunSession(EarfunModels.of("TW700")!!, "TW700")
        return BandEqTarget(EarfunBandEq(session, session.model.eq!!), EarfunParametricTarget(session))
    }
    private fun Equalizer.openNative() {
        val target = target()
        open("test", model, target.layout, target)
    }
    private val native = ParametricPreset("Independent", ParametricEq(-6.123456, listOf(
        ParametricFilter(ParametricFilterType.HIGH_SHELF, 15000.125, -11.123456, 14.123456),
        ParametricFilter(ParametricFilterType.PEAKING, 1200.125, 3.123456, .712345),
        ParametricFilter(ParametricFilterType.LOW_SHELF, 1200.125, -.123456, .345678),
    )))
    private fun assertFrames(expected: List<ByteArray>, actual: List<ByteArray>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (a, b) -> assertArrayEquals(a, b) }
    }

    @Test fun preTuningGraphicProfilesAndSettingsLoadWithoutMigration() = runBlocking {
        val store = Store()
        val gains = List(10) { if (it == 1) 2.0 else 0.0 }
        store.put("eq_profiles_TW700", """[{"name":"Legacy","gains":$gains}]""")
        store.put("eq_setting_test", """{"profile":"user:Legacy","gains":$gains,"preamp":-2}""")
        val before = store.values.toMap()
        val eq = Equalizer(store, this, {}).also { it.openNative() }
        assertEquals(gains, eq.state.value!!.setting.gains)
        assertEquals(-2, eq.state.value!!.setting.preampDb)
        assertNull(eq.state.value!!.setting.tune)
        assertNull(eq.state.value!!.setting.parametric)
        assertEquals("Legacy", eq.state.value!!.selected?.name)
        assertEquals(before, store.values)
    }

    @Test fun nativeSettingsFromTheTestedUiBranchKeepOriginalPrecisionAndWireBytes() = runBlocking {
        val store = Store()
        ParametricPresets(store).save(native)
        val zeros = List(10) { 0.0 }
        // The existing native snapshot has no upstream hz/q band-tuning fields.
        store.put("eq_setting_test", """{"profile":"","gains":$zeros,"preamp":0,"parametric":${ParametricPresets.encode(native)}}""")
        val before = store.values.toMap()
        val sent = mutableListOf<List<ByteArray>>()
        val eq = Equalizer(store, this, { sent += it }).also { it.openNative() }
        assertEquals(native, eq.state.value!!.setting.parametric)
        assertNull(eq.state.value!!.setting.tune)
        assertNull(eq.state.value!!.selected)
        assertEquals(before, store.values)
        assertTrue(sent.isEmpty())
        eq.applyParametric(native, true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertFrames(EarfunPeq.frames(native.eq, true), sent.single())
        assertEquals(native, ParametricPresets(store).load().single())
        assertEquals(native.eq, ParametricTxt.parse(ParametricExport.text(native)))
        assertEquals(native, ParametricDraft.decode(ParametricDraft.from(native).encode()).preset())
    }

    @Test fun upstreamTuningAndNativeFiltersSurviveSwitchingAndRestartIndependently() = runBlocking {
        val store = Store()
        val sent = mutableListOf<List<ByteArray>>()
        val eq = Equalizer(store, this, { sent += it }).also { it.openNative() }
        eq.setBand(1, 50_000, 3.26)
        val graphic = eq.state.value!!
        assertEquals(graphic.bands[2].hz - 1, graphic.bands[1].hz)
        assertEquals(3.3, graphic.bands[1].q)
        eq.save("Moved bands")
        val savedGraphic = eq.state.value!!.selected!!
        ParametricPresets(store).save(native)
        eq.applyParametric(native, true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertFrames(EarfunPeq.frames(native.eq, true), sent.single())
        val reopened = Equalizer(store, this, { sent += it }).also { it.openNative() }
        assertEquals(native, reopened.state.value!!.setting.parametric)
        assertEquals(graphic.setting.tune, reopened.state.value!!.setting.tune)
        assertEquals(savedGraphic, reopened.state.value!!.profiles.first { it.id == savedGraphic.id })
        assertNull(reopened.state.value!!.selected)
        reopened.select(savedGraphic)
        delay(Equalizer.SEND_AFTER_MS + 50)
        val selected = reopened.state.value!!
        assertNull(selected.setting.parametric)
        assertEquals(savedGraphic, selected.selected)
        assertFrames(selected.target.frames(selected.layout, selected.setting, null), sent.last())
        assertEquals(10, sent.last().size)
        val roundTrip = Equalizer(Store(), this, {}).also { it.openNative() }
        assertTrue(roundTrip.importJson(reopened.exportJson()))
        assertEquals(savedGraphic.tune, roundTrip.state.value!!.setting.tune)
        assertEquals(native, ParametricPresets(store).load().single())
        reopened.select(selected.profiles.first { it.id == EqProfile.STOCK })
        assertNull(reopened.state.value!!.setting.tune)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertEquals(10, sent.last().size)
    }
}
