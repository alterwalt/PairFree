package io.github.omegadestroyer.pairfree.eq

import io.github.omegadestroyer.pairfree.protocol.*
import kotlinx.serialization.json.*

/** A rename changes library metadata, not the last-applied snapshot or the sound. */
fun appliedParametricPreset(profiles: List<ParametricPreset>, last: ParametricPreset?): ParametricPreset? =
    last?.let { profiles.firstOrNull { it == last } ?: profiles.firstOrNull { it.eq == last.eq } }

/** Export originals, including OFF filters and explicit shelf Q, never the quantized wire values. */
object ParametricExport {
    fun text(preset: ParametricPreset): String {
        ParametricPresets.validate(preset)
        return buildString {
            append("Preamp: ${preset.eq.preampDb} dB\r\n")
            preset.eq.filters.forEachIndexed { i, f ->
                val type = when (f.type) {
                    ParametricFilterType.PEAKING -> "PK"
                    ParametricFilterType.LOW_SHELF -> "LSC"
                    ParametricFilterType.HIGH_SHELF -> "HSC"
                }
                append("Filter ${i + 1}: ${if (f.enabled) "ON" else "OFF"} $type Fc ${f.frequencyHz} Hz Gain ${f.gainDb} dB Q ${f.q}\r\n")
            }
        }
    }
}

/** The baseline is separate from raw draft text so unfinished numbers survive recreation and Cancel. */
data class ParametricEditSession(val initial: ParametricDraft, val originalName: String?) {
    val saveName: String get() = originalName.orEmpty()
    fun changed(draft: ParametricDraft): Boolean = draft != initial
    fun encode(): String = buildJsonObject {
        put("initial", initial.encode())
        originalName?.let { put("original", it) }
    }.toString()
    companion object {
        fun decode(text: String): ParametricEditSession {
            val o = Json.parseToJsonElement(text).jsonObject
            return ParametricEditSession(ParametricDraft.decode(o.getValue("initial").jsonPrimitive.content), o["original"]?.jsonPrimitive?.content)
        }
    }
}
