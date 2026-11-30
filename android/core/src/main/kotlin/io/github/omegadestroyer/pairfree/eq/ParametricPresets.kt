package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.ParametricEq
import io.github.omegadestroyer.pairfree.protocol.ParametricFilter
import io.github.omegadestroyer.pairfree.protocol.ParametricFilterType
import io.github.omegadestroyer.pairfree.protocol.ParametricPreset
import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunPeq
import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunSession
import io.github.omegadestroyer.pairfree.protocol.earfun.PeqAdjustment
import kotlinx.serialization.json.*

/** A capability separate from fixed bands; only the TW700 driver supplies it. */
interface ParametricEqTarget {
    fun adjustments(eq: ParametricEq): List<PeqAdjustment>
    fun frames(eq: ParametricEq, acceptQuantization: Boolean): List<ByteArray>
}

class EarfunParametricTarget(private val session: EarfunSession) : ParametricEqTarget {
    init { require(session.supportsParametricEq) }
    override fun adjustments(eq: ParametricEq) = EarfunPeq.adjustments(eq)
    override fun frames(eq: ParametricEq, acceptQuantization: Boolean) = session.parametricEqFrames(eq, acceptQuantization)
}

/** Versioned local PEQ storage. Original doubles and disabled filters survive; graphic keys are never changed. */
class ParametricPresets(private val store: TextStore) {
    fun load(): List<ParametricPreset> = try {
        val root = Json.parseToJsonElement(store.get(KEY) ?: "{}").jsonObject
        require(root["version"]?.jsonPrimitive?.int == VERSION)
        root.getValue("presets").jsonArray.mapNotNull { element ->
            try { decode(element) } catch (_: IllegalArgumentException) { null } catch (_: NoSuchElementException) { null }
        }
    } catch (_: IllegalArgumentException) { emptyList() } catch (_: NoSuchElementException) { emptyList() }

    fun save(preset: ParametricPreset) {
        validate(preset)
        write(load().filter { it.name != preset.name } + preset)
    }

    fun delete(name: String) = write(load().filter { it.name != name })

    /** Editor saves must never overwrite another preset just because its name was entered. */
    fun saveEdit(originalName: String?, preset: ParametricPreset) {
        validate(preset)
        val all = load()
        require(originalName == null || all.any { it.name == originalName }) { "The original preset is no longer saved" }
        require(all.none { it.name == preset.name && it.name != originalName }) { "A preset with that name already exists" }
        write(if (originalName == null) all + preset else all.map { if (it.name == originalName) preset else it })
    }

    fun rename(originalName: String, name: String): ParametricPreset {
        val preset = load().firstOrNull { it.name == originalName }
            ?: throw IllegalArgumentException("The original preset is no longer saved")
        return preset.copy(name = name.trim()).also { saveEdit(originalName, it) }
    }

    fun availableName(proposed: String): String {
        val stem = proposed.trim().take(65)
        val names = load().map { it.name }.toSet()
        var name = stem
        var suffix = 2
        while (name in names) name = "$stem (${suffix++})"
        return name
    }

    private fun write(presets: List<ParametricPreset>) = store.put(KEY, buildJsonObject {
        put("version", VERSION)
        put("presets", JsonArray(presets.map(::encode)))
    }.toString())

    companion object {
        const val KEY = "peq_presets_TW700"
        private const val VERSION = 1

        fun validate(preset: ParametricPreset) {
            require(preset.name.isNotBlank() && preset.name.length <= 80) { "Preset name must contain 1 to 80 characters" }
            EarfunPeq.validate(preset.eq)
        }

        fun encode(preset: ParametricPreset): JsonObject {
            validate(preset)
            return buildJsonObject {
                put("name", preset.name)
                put("preamp_db", preset.eq.preampDb)
                put("filters", buildJsonArray {
                    preset.eq.filters.forEach { f -> add(buildJsonObject {
                        put("type", f.type.name)
                        put("frequency_hz", f.frequencyHz)
                        put("gain_db", f.gainDb)
                        put("q", f.q)
                        put("enabled", f.enabled)
                    }) }
                })
            }
        }

        fun decode(element: JsonElement): ParametricPreset = try {
            val o = element.jsonObject
            val filters = o.getValue("filters").jsonArray.map { item ->
                val f = item.jsonObject
                ParametricFilter(
                    ParametricFilterType.valueOf(f.getValue("type").jsonPrimitive.content),
                    f.getValue("frequency_hz").jsonPrimitive.double,
                    f.getValue("gain_db").jsonPrimitive.double,
                    f.getValue("q").jsonPrimitive.double,
                    f.getValue("enabled").jsonPrimitive.boolean,
                )
            }
            ParametricPreset(o.getValue("name").jsonPrimitive.content, ParametricEq(o.getValue("preamp_db").jsonPrimitive.double, filters)).also(::validate)
        } catch (e: NoSuchElementException) { throw IllegalArgumentException("Incomplete parametric preset", e) }
    }
}
