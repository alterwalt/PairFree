package io.github.omegadestroyer.pairfree.protocol

import kotlin.math.*

/** RBJ biquad response preview at 48 kHz, not a measurement or a firmware readback. */
public object ParametricResponse {
    public fun db(eq: ParametricEq, hz: Double): Double = eq.preampDb + eq.filters.sumOf { filterDb(it, hz) }
    public fun filterDb(f: ParametricFilter, hz: Double): Double {
        if (!f.enabled || f.gainDb == 0.0) return 0.0
        val w = 2 * PI * f.frequencyHz / 48000.0
        val c = cos(w); val a = 10.0.pow(f.gainDb / 40); val alpha = sin(w) / (2 * f.q)
        val root = 2 * sqrt(a) * alpha
        val b: DoubleArray
        val d: DoubleArray
        when (f.type) {
            ParametricFilterType.PEAKING -> {
                b = doubleArrayOf(1 + alpha * a, -2 * c, 1 - alpha * a)
                d = doubleArrayOf(1 + alpha / a, -2 * c, 1 - alpha / a)
            }
            ParametricFilterType.LOW_SHELF -> {
                b = doubleArrayOf(a * (a + 1 - (a - 1) * c + root), 2 * a * (a - 1 - (a + 1) * c), a * (a + 1 - (a - 1) * c - root))
                d = doubleArrayOf(a + 1 + (a - 1) * c + root, -2 * (a - 1 + (a + 1) * c), a + 1 + (a - 1) * c - root)
            }
            ParametricFilterType.HIGH_SHELF -> {
                b = doubleArrayOf(a * (a + 1 + (a - 1) * c + root), -2 * a * (a - 1 + (a + 1) * c), a * (a + 1 + (a - 1) * c - root))
                d = doubleArrayOf(a + 1 - (a - 1) * c + root, 2 * (a - 1 - (a + 1) * c), a + 1 - (a - 1) * c - root)
            }
        }
        val angle = 2 * PI * hz / 48000.0
        fun power(v: DoubleArray): Double {
            val re = v[0] + v[1] * cos(angle) + v[2] * cos(2 * angle)
            val im = -v[1] * sin(angle) - v[2] * sin(2 * angle)
            return (re * re + im * im).coerceAtLeast(1e-30)
        }
        return 10 * log10(power(b) / power(d))
    }
}
