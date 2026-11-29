package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.protocol.earfun.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ParametricPresetsTest {
    private class MapStore(val map: MutableMap<String, String> = mutableMapOf()) : TextStore {
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map[key] = value }
    }
    private val preset = ParametricPreset("My \"local\" EQ", ParametricEq(-6.123, listOf(
        ParametricFilter(ParametricFilterType.PEAKING, 105.25, -2.15, .707),
        ParametricFilter(ParametricFilterType.LOW_SHELF, 90.0, 4.5, .71),
        ParametricFilter(ParametricFilterType.HIGH_SHELF, 8000.0, -1.75, 1.2, enabled = false),
    )))
    private val session = EarfunSession(EarfunModels.of("TW700")!!, "TW700")
    private fun target(native: Boolean = true): BandEqTarget = BandEqTarget(EarfunBandEq(session, session.model.eq!!), if (native) EarfunParametricTarget(session) else null)
    private fun Equalizer.openNative(address: String = "test-device", native: Boolean = true) {
        val target = target(native)
        open(address, EarfunModels.model("TW700"), target.layout, target)
    }
    private fun List<ByteArray>.hex() = map { b -> b.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') } }

    @Test fun roundTripPreservesEveryOriginalValueAndDisabledState() {
        val store = MapStore()
        ParametricPresets(store).save(preset)
        assertEquals(listOf(preset), ParametricPresets(store).load())
        assertEquals(preset, ParametricPresets.decode(Json.parseToJsonElement(ParametricPresets.encode(preset).toString())))
    }

    @Test fun replaceAndDeleteDoNotTouchGraphicProfiles() {
        val graphic = "[{\"name\":\"Old\",\"gains\":[1,2,3]}]"
        val store = MapStore(mutableMapOf("eq_profiles_TW700" to graphic))
        val presets = ParametricPresets(store)
        presets.save(preset)
        val changed = preset.copy(eq = preset.eq.copy(preampDb = -1.0))
        presets.save(changed)
        presets.save(preset.copy(name = "Other"))
        assertEquals(listOf(changed, preset.copy(name = "Other")), presets.load())
        presets.delete("Other")
        assertEquals(listOf(changed), presets.load())
        assertEquals(graphic, store.map["eq_profiles_TW700"])
    }

    @Test fun invalidSaveIsAtomicAndCorruptEntriesAreSkippedIndividually() {
        val store = MapStore()
        val presets = ParametricPresets(store)
        presets.save(preset)
        val before = store.map.toMap()
        for (bad in listOf(preset.copy(name = " "), preset.copy(name = "x".repeat(81)), preset.copy(eq = preset.eq.copy(preampDb = Double.NaN)))) {
            assertThrows(IllegalArgumentException::class.java) { presets.save(bad) }
            assertEquals(before, store.map)
        }
        store.put(ParametricPresets.KEY, """{"version":1,"presets":[{},${ParametricPresets.encode(preset)},{"name":"broken"}]}""")
        assertEquals(listOf(preset), presets.load())
        for (bad in listOf("not json", "[]", "{}", """{"version":2,"presets":[]}""", """{"version":1.5,"presets":[]}""")) {
            store.put(ParametricPresets.KEY, bad)
            assertEquals(emptyList<ParametricPreset>(), presets.load())
        }
    }

    @Test fun importSaveDoesNotSendAndUnreviewedApplyChangesNothing() = runBlocking {
        val store = MapStore()
        val sent = mutableListOf<List<ByteArray>>()
        val eq = Equalizer(store, this, { sent += it })
        eq.openNative()
        ParametricPresets(store).save(preset)
        assertEquals(listOf(preset), ParametricPresets(store).load())
        assertFalse(eq.state.value!!.known)
        assertThrows(IllegalArgumentException::class.java) { eq.applyParametric(preset) }
        assertFalse(eq.state.value!!.known)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertTrue(sent.isEmpty())
        assertFalse(store.map.containsKey("eq_setting_test-device"))
    }

    @Test fun acceptedApplyPersistsOriginalsAndQueuesExactNativeFrames() = runBlocking {
        val store = MapStore()
        val sent = mutableListOf<List<ByteArray>>()
        val eq = Equalizer(store, this, { sent += it })
        eq.openNative()
        ParametricPresets(store).save(preset)
        eq.applyParametric(preset, true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertEquals(EarfunPeq.frames(preset.eq, true).hex(), sent.single().hex())
        assertNull(eq.state.value!!.selected)
        assertNull(eq.profileOf("test-device"))
        assertEquals(preset, eq.state.value!!.setting.parametric)
        val reopened = Equalizer(store, this, { sent += it })
        reopened.openNative()
        assertEquals(preset, reopened.state.value!!.setting.parametric)
        assertTrue(reopened.state.value!!.known)
        assertNull(reopened.profileOf("another-device"))
        reopened.channelOpened("test-device")
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertEquals(1, sent.size) // EarFun does not restore on connect.
    }

    @Test fun switchingToGraphicReplacesNativeAndPreservesBothLibraries() = runBlocking {
        val store = MapStore()
        val sent = mutableListOf<List<ByteArray>>()
        val eq = Equalizer(store, this, { sent += it })
        eq.openNative()
        eq.startNew()
        eq.setGain(0, 2.0)
        eq.save(preset.name)
        ParametricPresets(store).save(preset)
        eq.applyParametric(preset, true)
        val graphic = eq.state.value!!.profiles.first { it.name == preset.name }
        eq.select(graphic) // Also cancels the pending native write.
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertNull(eq.state.value!!.setting.parametric)
        assertEquals(graphic, eq.state.value!!.selected)
        assertEquals(listOf(preset), ParametricPresets(store).load())
        val s = eq.state.value!!
        assertEquals(s.target.frames(s.layout, s.setting, null).hex(), sent.single().hex())
        val reopened = Equalizer(store, this, {})
        reopened.openNative()
        assertNull(reopened.state.value!!.setting.parametric)
        assertEquals(graphic.gains, reopened.state.value!!.setting.gains)
        assertEquals(listOf(preset), ParametricPresets(store).load())
    }

    @Test fun pendingNativeWriteIsCancelledWhenOpeningAnUnsupportedDevice() = runBlocking {
        val sent = mutableListOf<List<ByteArray>>()
        val eq = Equalizer(MapStore(), this, { sent += it })
        eq.openNative()
        eq.applyParametric(preset, true)
        eq.open("other", null)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertTrue(sent.isEmpty())
    }

    @Test fun unsupportedTargetsCannotLoadOrApplyNativeSettings() = runBlocking {
        val store = MapStore()
        val eq = Equalizer(store, this, {})
        eq.openNative(native = false)
        eq.applyParametric(preset, true)
        assertTrue(store.map.isEmpty())
        val setting = """{"gains":[0,0,0,0,0,0,0,0,0,0],"preamp":0,"parametric":${ParametricPresets.encode(preset)}}"""
        store.put("eq_setting_other", setting)
        eq.openNative("other", native = false)
        assertNull(eq.state.value!!.setting.parametric)
        assertFalse(eq.state.value!!.known)
    }

    @Test fun corruptNativeLastSettingDoesNotCrashOrPretendToBeGraphic() = runBlocking {
        val store = MapStore(mutableMapOf("eq_setting_test-device" to """{"gains":[0,0,0,0,0,0,0,0,0,0],"parametric":{}}"""))
        val eq = Equalizer(store, this, {})
        eq.openNative()
        assertFalse(eq.state.value!!.known)
        assertNull(eq.state.value!!.setting.parametric)
    }

    @Test fun tenFiltersSurviveStorageAndInvalidFilterTypesAreRejected() {
        val full = preset.copy(eq = preset.eq.copy(filters = List(10) { preset.eq.filters[it % 3].copy(frequencyHz = 100.0 + it) }))
        val store = MapStore()
        ParametricPresets(store).save(full)
        assertEquals(full, ParametricPresets(store).load().single())
        val invalid = ParametricPresets.encode(preset).toString().replace("PEAKING", "LOW_PASS")
        assertThrows(IllegalArgumentException::class.java) { ParametricPresets.decode(Json.parseToJsonElement(invalid)) }
    }
}
