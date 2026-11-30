package io.github.omegadestroyer.pairfree

import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.protocol.earfun.*
import kotlinx.coroutines.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ParametricLibraryTest {
    private class Store : TextStore {
        val values = mutableMapOf<String, String>()
        override fun get(key: String) = values[key]
        override fun put(key: String, value: String) { values[key] = value }
    }
    private val preset = ParametricPreset("Original", ParametricEq(-3.61234, List(10) { i ->
        ParametricFilter(ParametricFilterType.entries[i % 3], 1200.125, -1.123456, .712345, i != 4)
    }))

    @Test fun apoExportRoundTripsOriginalPrecisionTypesDisabledFiltersAndDuplicateFrequencies() {
        val text = ParametricExport.text(preset)
        assertEquals(preset.eq, ParametricTxt.parse(text))
        assertEquals(11, text.split("\r\n").count { it.isNotEmpty() })
        assertTrue(text.contains("OFF LSC"))
        assertFalse(text.contains(preset.name)) // Names cannot inject APO directives.
    }

    @Test fun renamedPresetKeepsValuesOrderAndAppliedSnapshot() {
        val store = Store()
        val library = ParametricPresets(store)
        library.save(preset)
        library.save(preset.copy(name = "Second"))
        val renamed = library.rename("Original", "Renamed")
        assertEquals(preset.eq, renamed.eq)
        assertEquals(listOf("Renamed", "Second"), library.load().map { it.name })
        assertEquals(renamed, appliedParametricPreset(library.load(), preset))
        assertEquals("Original", preset.name)
        assertEquals(renamed, ParametricPresets(store).load().first())
    }

    @Test fun editorRejectsNameCollisionsAtomicallyAndDoesNotDuplicateRenamedEdits() {
        val store = Store()
        val library = ParametricPresets(store)
        library.save(preset)
        library.save(preset.copy(name = "Second"))
        val before = store.values.toMap()
        assertThrows(IllegalArgumentException::class.java) { library.saveEdit(null, preset) }
        assertThrows(IllegalArgumentException::class.java) { library.rename("Original", "Second") }
        assertThrows(IllegalArgumentException::class.java) { library.saveEdit("Original", preset.copy(name = " ")) }
        assertEquals(before, store.values)
        val changed = preset.copy(name = "Edited", eq = preset.eq.copy(preampDb = -4.0))
        library.saveEdit("Original", changed)
        assertEquals(listOf(changed, preset.copy(name = "Second")), library.load())
        assertEquals("Second (2)", library.availableName("Second"))
        assertEquals("New", library.availableName("New"))
    }

    @Test fun selectingAnUnreviewedPresetUsesDevicePrecisionAndKeepsOriginals() = runBlocking {
        val store = Store()
        val sent = mutableListOf<List<ByteArray>>()
        val equalizer = Equalizer(store, this, { sent += it })
        val session = EarfunSession(EarfunModels.of("TW700")!!, "TW700")
        val target = BandEqTarget(EarfunBandEq(session, session.model.eq!!), EarfunParametricTarget(session))
        equalizer.open("test", EarfunModels.model("TW700"), target.layout, target)
        val library = ParametricPresets(store)
        library.save(preset)
        assertTrue(target.parametric!!.adjustments(preset.eq).isNotEmpty())
        // The deliberate preset tap supplies this flag; no stored approval is required.
        equalizer.applyParametric(preset, acceptQuantization = true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertEquals(1, sent.size)
        target.parametric!!.frames(preset.eq, true).zip(sent.single()).forEach { (expected, actual) ->
            assertArrayEquals(expected, actual)
        }
        assertEquals(preset, library.load().single())
        assertEquals(preset, equalizer.state.value!!.setting.parametric)
    }

    @Test fun namingStartsBlankForNewPresetsAndKeepsExistingNamesAfterRestoration() {
        val fresh = ParametricEditSession(ParametricDraft("Internal draft name"), null)
        assertEquals("", ParametricEditSession.decode(fresh.encode()).saveName)
        val editing = ParametricEditSession(ParametricDraft.from(preset), preset.name)
        assertEquals(preset.name, ParametricEditSession.decode(editing.encode()).saveName)
    }

    @Test fun togglingAFilterPreservesDuplicateFrequenciesAndUnfinishedValues() {
        val draft = ParametricDraft.from(preset).copy(preamp = "-.")
        val disabled = draft.toggle(1)
        assertEquals(draft.copy(filters = draft.filters.mapIndexed { i, f -> if (i == 1) f.copy(enabled = false) else f }), disabled)
        assertEquals(draft, disabled.toggle(1))
        assertEquals(disabled, ParametricDraft.decode(disabled.encode()))
        assertThrows(IllegalArgumentException::class.java) { draft.toggle(10) }
    }

    @Test fun editingBaselineRestoresIncompleteTextAndDetectsDiscardWithoutChangingSource() {
        val initial = ParametricDraft.from(preset)
        val session = ParametricEditSession(initial, preset.name)
        val edited = initial.copy(preamp = "-.", filters = initial.filters.mapIndexed { i, f -> if (i == 2) f.copy(hz = "") else f })
        val restored = ParametricEditSession.decode(session.encode())
        assertEquals(session, restored)
        assertTrue(restored.changed(ParametricDraft.decode(edited.encode())))
        assertFalse(restored.changed(initial))
        assertEquals(preset, restored.initial.preset())
        val fresh = ParametricEditSession(ParametricDraft("New"), null)
        assertEquals(fresh, ParametricEditSession.decode(fresh.encode()))
    }

    @Test fun savingEditingRenamingExportingAndDeletingNeverSendOrChangeLastApplied() = runBlocking {
        val store = Store()
        val sent = mutableListOf<List<ByteArray>>()
        val equalizer = Equalizer(store, this, { sent += it })
        val session = EarfunSession(EarfunModels.of("TW700")!!, "TW700")
        val target = BandEqTarget(EarfunBandEq(session, session.model.eq!!), EarfunParametricTarget(session))
        equalizer.open("test", EarfunModels.model("TW700"), target.layout, target)
        val library = ParametricPresets(store)
        library.saveEdit(null, preset)
        assertTrue(sent.isEmpty())
        assertFalse(equalizer.state.value!!.known)
        equalizer.applyParametric(preset, true)
        delay(Equalizer.SEND_AFTER_MS + 50)
        val applied = equalizer.state.value!!.setting
        library.rename(preset.name, "Renamed")
        ParametricExport.text(library.load().single())
        library.saveEdit("Renamed", preset.copy(name = "Edited", eq = preset.eq.copy(preampDb = -2.0)))
        assertNull(appliedParametricPreset(library.load(), applied.parametric))
        library.delete("Edited")
        delay(Equalizer.SEND_AFTER_MS + 50)
        assertEquals(1, sent.size)
        assertEquals(applied, equalizer.state.value!!.setting)
        assertTrue(library.load().isEmpty())
        val graphic = equalizer.state.value!!.profiles.first { it.id == EqProfile.STOCK }
        equalizer.select(graphic)
        assertNull(equalizer.state.value!!.setting.parametric)
        assertEquals(graphic, equalizer.state.value!!.selected)
    }
}
