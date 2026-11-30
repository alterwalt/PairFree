package io.github.omegadestroyer.pairfree.protocol

import kotlin.math.pow
import kotlin.math.sqrt

/** Native filters, separate from the fixed-band graphic EQ. Values are kept as imported. */
public enum class ParametricFilterType { PEAKING, LOW_SHELF, HIGH_SHELF }

public data class ParametricFilter(
    val type: ParametricFilterType,
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double,
    val enabled: Boolean = true,
)

public data class ParametricEq(val preampDb: Double, val filters: List<ParametricFilter>)

/** A local preset; its name is independent of the filename and of graphic profile names. */
public data class ParametricPreset(val name: String, val eq: ParametricEq)

/**
 * AutoEQ, Squiglink and Equalizer APO's parametric TXT subset. Unknown processing instructions are errors,
 * never ignored. Shelves without Q use APO's default slope S = 0.9; explicit slope variants are unsupported.
 */
public object ParametricTxt {
    public const val MAX_CHARS: Int = 65_536
    private const val NUMBER = "[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?"
    private val zero = Regex("[+-]?(?:0+(?:\\.0*)?|\\.0+)(?:[eE][+-]?[0-9]+)?")
    private val preamp = Regex("Preamp:\\s*($NUMBER)\\s*dB", RegexOption.IGNORE_CASE)
    private val filter = Regex(
        "Filter(?:\\s+([0-9]+))?:\\s*(ON|OFF)\\s+(PK|PEQ|LS|LSC|HS|HSC)\\s+Fc\\s+($NUMBER)\\s*Hz\\s+Gain\\s+($NUMBER)\\s*dB(?:\\s+Q\\s+($NUMBER))?",
        RegexOption.IGNORE_CASE,
    )
    private val metadata = Regex("(?:Filter Settings file|Room EQ V.*|Equalizer APO.*|Notes:.*|Dated:.*|Source:.*|Target:.*|Soundcard:.*|House Curve:.*)", RegexOption.IGNORE_CASE)

    public fun parse(text: String): ParametricEq {
        require(text.length <= MAX_CHARS) { "TXT exceeds $MAX_CHARS characters" }
        var gain: Double? = null
        val filters = mutableListOf<ParametricFilter>()
        text.removePrefix("\uFEFF").lineSequence().forEachIndexed { i, raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty() || metadata.matches(line)) return@forEachIndexed
            fun fail(reason: String): Nothing = throw IllegalArgumentException("Line ${i + 1}: $reason")
            preamp.matchEntire(line)?.let {
                if (gain != null) fail("duplicate preamp")
                gain = it.groupValues[1].toDouble()
                return@forEachIndexed
            }
            val match = filter.matchEntire(line) ?: fail("unsupported or malformed parametric TXT instruction")
            val v = match.groupValues
            // Squiglink fills unused export slots with OFF PK, Fc 0, Gain 0, Q 0.
            // This exact empty marker is not an editable filter. Keep all other OFF entries.
            // Check literal zeros so underflowing nonzero values still reach normal validation.
            if (v[2].equals("OFF", true) && v[3].uppercase() in listOf("PK", "PEQ") &&
                listOf(v[4], v[5], v[6]).all(zero::matches)) return@forEachIndexed
            // APO treats the optional number as a label, not a device slot. Source order is preserved.
            if (filters.size == 10) fail("at most 10 filters are supported")
            val type = when (v[3].uppercase()) {
                "PK", "PEQ" -> ParametricFilterType.PEAKING
                "LS", "LSC" -> ParametricFilterType.LOW_SHELF
                else -> ParametricFilterType.HIGH_SHELF
            }
            val filterGain = v[5].toDouble()
            val q = v[6].takeIf { it.isNotEmpty() }?.toDouble() ?: run {
                if (type == ParametricFilterType.PEAKING) fail("peaking filter needs Q")
                // Equalizer APO BiQuadFilterFactory's default S = 0.9, also used by ledoge's importer.
                val a = 10.0.pow(filterGain / 40.0)
                1.0 / sqrt((a + 1.0 / a) * (1.0 / 0.9 - 1.0) + 2.0)
            }
            filters += ParametricFilter(type, v[4].toDouble(), filterGain, q, v[2].equals("ON", true))
        }
        require(filters.isNotEmpty()) { "No parametric filters found" }
        val eq = ParametricEq(gain ?: 0.0, filters.toList())
        require(eq.preampDb.isFinite() && eq.filters.all { it.frequencyHz.isFinite() && it.gainDb.isFinite() && it.q.isFinite() }) { "Parameters must be finite" }
        return eq
    }
}
