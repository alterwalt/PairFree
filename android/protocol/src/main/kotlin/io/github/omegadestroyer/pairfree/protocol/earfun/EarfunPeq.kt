package io.github.omegadestroyer.pairfree.protocol.earfun

import io.github.omegadestroyer.pairfree.protocol.Frame
import io.github.omegadestroyer.pairfree.protocol.ParametricEq
import io.github.omegadestroyer.pairfree.protocol.ParametricFilter
import io.github.omegadestroyer.pairfree.protocol.ParametricFilterType
import kotlin.math.abs
import kotlin.math.roundToInt

/** A wire-resolution adjustment the user must review before sending a preset. Filter 0 means preamp. */
public data class PeqAdjustment(val filter: Int, val parameter: String, val original: Double, val transmitted: Double)

/** TW700's native ten-slot EQ, from ledoge's serializer. No graphic-band interpolation or gain compensation. */
public object EarfunPeq {
    /** The shared model row also includes TW700AI. Only the original TW700 Bluetooth name enables PEQ. */
    public fun identifiedCode(name: String): String? = EarfunModels.of(EarfunQcc.PEQ_MODEL_CODE)
        ?.takeIf { it.name.equals(name.trim(), ignoreCase = true) }?.let { EarfunQcc.PEQ_MODEL_CODE }

    public fun validate(eq: ParametricEq) {
        require(eq.filters.size in 1..EarfunQcc.PEQ_SLOTS.toInt()) { "Use between 1 and 10 filters" }
        fun check(value: Double, min: Double, max: Double, label: String) {
            require(value.isFinite() && value in min..max) { "$label must be between $min and $max" }
        }
        check(eq.preampDb, EarfunQcc.PEQ_MIN_PREAMP_DB, EarfunQcc.PEQ_MAX_PREAMP_DB, "Preamp (dB)")
        eq.filters.forEachIndexed { i, f ->
            check(f.frequencyHz, EarfunQcc.PEQ_MIN_HZ, EarfunQcc.PEQ_MAX_HZ, "Filter ${i + 1} frequency (Hz)")
            check(f.gainDb, EarfunQcc.PEQ_MIN_GAIN_DB, EarfunQcc.PEQ_MAX_GAIN_DB, "Filter ${i + 1} gain (dB)")
            check(f.q, EarfunQcc.PEQ_MIN_Q, EarfunQcc.PEQ_MAX_Q, "Filter ${i + 1} Q")
        }
    }

    /** Originals stay in the preset; only the explicitly accepted wire values are quantized. */
    public fun adjustments(eq: ParametricEq): List<PeqAdjustment> {
        validate(eq)
        return buildList {
            fun check(index: Int, label: String, value: Double, scale: Double) {
                val sent = (value * scale).roundToInt() / scale
                if (abs(value - sent) > 1e-10) add(PeqAdjustment(index, label, value, sent))
            }
            check(0, "preamp_db", eq.preampDb, EarfunQcc.PEQ_GAIN_SCALE)
            eq.filters.forEachIndexed { i, f ->
                if (f.enabled) {
                    check(i + 1, "frequency_hz", f.frequencyHz, EarfunQcc.PEQ_FREQUENCY_SCALE)
                    check(i + 1, "gain_db", f.gainDb, EarfunQcc.PEQ_GAIN_SCALE)
                    check(i + 1, "q", f.q, EarfunQcc.PEQ_Q_SCALE)
                }
            }
        }
    }

    /** Rejects unreviewed precision loss. All ten slots are written, including disabled and unused slots. */
    public fun frames(eq: ParametricEq, acceptQuantization: Boolean = false): List<ByteArray> {
        val adjustments = adjustments(eq)
        require(acceptQuantization || adjustments.isEmpty()) { "Review wire-resolution adjustments before applying" }
        val neutral = ParametricFilter(ParametricFilterType.PEAKING, EarfunQcc.PEQ_NEUTRAL_HZ, 0.0, EarfunQcc.PEQ_NEUTRAL_Q)
        fun u16(v: Double, scale: Double): ByteArray {
            val n = (v * scale).roundToInt()
            return byteArrayOf((n shr 8).toByte(), n.toByte())
        }
        return List(EarfunQcc.PEQ_SLOTS.toInt()) { i ->
            val f = eq.filters.getOrNull(i)?.takeIf { it.enabled } ?: neutral
            val type = when (f.type) {
                ParametricFilterType.PEAKING -> EarfunQcc.PEQ_PEAKING
                ParametricFilterType.LOW_SHELF -> EarfunQcc.PEQ_LOW_SHELF
                ParametricFilterType.HIGH_SHELF -> EarfunQcc.PEQ_HIGH_SHELF
            }
            val payload = byteArrayOf((EarfunQcc.PEQ_INDEX_BASE.toInt() + i).toByte()) +
                u16(eq.preampDb, EarfunQcc.PEQ_GAIN_SCALE) + u16(f.frequencyHz, EarfunQcc.PEQ_FREQUENCY_SCALE) +
                u16(f.gainDb, EarfunQcc.PEQ_GAIN_SCALE) + u16(f.q, EarfunQcc.PEQ_Q_SCALE) + byteArrayOf(type.toInt().toByte())
            Frame.build(EarfunQcc.EQ_COMMAND, payload, EarfunQcc.EQ_VENDOR)
        }
    }
}
