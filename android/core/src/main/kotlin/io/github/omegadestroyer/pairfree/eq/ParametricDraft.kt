package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.*
import kotlinx.serialization.json.*
import kotlin.math.*

/** Raw editing text is saved, including unfinished signs/decimals. Rendering never normalizes a value. */
data class ParametricFilterDraft(
    val type: ParametricFilterType = ParametricFilterType.PEAKING,
    val hz: String = "31.5", val gain: String = "0", val q: String = "1", val enabled: Boolean = true,
) {
    fun filter() = ParametricFilter(type, DecimalInput.number(hz), DecimalInput.number(gain), DecimalInput.number(q), enabled)
}
data class ParametricDraft(val name: String, val preamp: String = "0", val filters: List<ParametricFilterDraft> = listOf(ParametricFilterDraft())) {
    fun preset() = ParametricPreset(name, ParametricEq(DecimalInput.number(preamp), filters.map { it.filter() })).also(ParametricPresets::validate)
    fun toggle(index: Int): ParametricDraft {
        require(index in filters.indices)
        return copy(filters = filters.mapIndexed { i, filter -> if (i == index) filter.copy(enabled = !filter.enabled) else filter })
    }
    fun add(): ParametricDraft {
        require(filters.size < 10) { "At most ten filters" }
        val previous = DecimalInput.value(filters.lastOrNull()?.hz.orEmpty()) ?: 31.5
        val hz = if (filters.isEmpty()) 31.5 else (previous * 2).coerceIn(20.0, 20000.0)
        return copy(filters = filters + ParametricFilterDraft(hz = hz.toString()))
    }
    fun encode(): String = buildJsonObject {
        put("name", name); put("preamp", preamp)
        put("filters", buildJsonArray { filters.forEach { f -> add(buildJsonObject {
            put("type", f.type.name); put("hz", f.hz); put("gain", f.gain); put("q", f.q); put("enabled", f.enabled)
        }) } })
    }.toString()
    companion object {
        fun from(p: ParametricPreset) = ParametricDraft(p.name, p.eq.preampDb.toString(), p.eq.filters.map {
            ParametricFilterDraft(it.type, it.frequencyHz.toString(), it.gainDb.toString(), it.q.toString(), it.enabled)
        })
        fun decode(text: String): ParametricDraft {
            val o = Json.parseToJsonElement(text).jsonObject
            return ParametricDraft(o.getValue("name").jsonPrimitive.content, o.getValue("preamp").jsonPrimitive.content,
                o.getValue("filters").jsonArray.map { element -> val f = element.jsonObject
                    ParametricFilterDraft(ParametricFilterType.valueOf(f.getValue("type").jsonPrimitive.content),
                        f.getValue("hz").jsonPrimitive.content, f.getValue("gain").jsonPrimitive.content,
                        f.getValue("q").jsonPrimitive.content, f.getValue("enabled").jsonPrimitive.boolean)
                }).also { require(it.filters.size in 1..10) }
        }
    }
}
object DecimalInput {
    private fun normalized(text: String) = text.replace('−', '-').replace(',', '.')
    fun accepts(text: String, signed: Boolean): Boolean = Regex(if (signed) "[+-]?[0-9]*[.,]?[0-9]*" else "[0-9]*[.,]?[0-9]*").matches(text.replace('−', '-'))
    fun value(text: String): Double? = normalized(text).toDoubleOrNull()?.takeIf { it.isFinite() }
    fun number(text: String): Double = value(text) ?: throw IllegalArgumentException("Enter a complete decimal number")
    fun toggleSign(text: String): String = if (text.startsWith('-') || text.startsWith('−')) text.drop(1) else "-" + text.removePrefix("+")
}
enum class ParametricControl(val min: Double, val max: Double, val logarithmic: Boolean, val signed: Boolean, val scale: Double) {
    FREQUENCY(20.0, 20000.0, true, false, 10.0), GAIN(-12.0, 12.0, false, true, 10.0),
    Q(.25, 15.0, true, false, 1000.0), PREAMP(-15.0, 0.0, false, true, 10.0);
    fun position(value: Double): Int {
        val v = value.coerceIn(min, max)
        return ((if (logarithmic) ln(v / min) / ln(max / min) else (v - min) / (max - min)) * STEPS).roundToInt()
    }
    fun value(position: Int): Double {
        val fraction = position.coerceIn(0, STEPS).toDouble() / STEPS
        val value = if (logarithmic) min * (max / min).pow(fraction) else min + fraction * (max - min)
        return (round(value * scale) / scale).coerceIn(min, max)
    }
    companion object { const val STEPS = 10000 }
}
