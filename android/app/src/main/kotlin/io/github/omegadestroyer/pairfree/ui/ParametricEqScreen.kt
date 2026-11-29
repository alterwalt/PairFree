package io.github.omegadestroyer.pairfree.ui

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlin.math.*

internal val LocalPeqEditor = staticCompositionLocalOf<ParametricEditorViewModel> { error("PEQ editor requires activity scope") }
internal val LocalPeqImport = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
internal fun ParametricEqScreen(eq: EqState, actions: EqActions, onGraphic: () -> Unit) {
    val target = eq.target.parametric ?: return
    val editor = LocalPeqEditor.current
    val importer = LocalPeqImport.current
    val newName = stringResource(R.string.peq_new_name)
    LaunchedEffect(editor) { editor.initialize(eq.setting.parametric) }
    val draftText by editor.draftText.collectAsState()
    val draft = remember(draftText) { ParametricDraft.decode(draftText) }
    val selection by editor.selected.collectAsState()
    val selected = selection.coerceIn(draft.filters.indices)
    val profiles by editor.profiles.collectAsState()
    val error by editor.error.collectAsState()
    val notice by editor.notice.collectAsState()
    val importing by editor.importing.collectAsState()
    var info by rememberSaveable { mutableStateOf(false) }
    // Store the exact reviewed draft, not a reference tied to a Bluetooth session or a frequency key.
    var reviewText by rememberSaveable { mutableStateOf<String?>(null) }
    fun checked(action: (ParametricPreset) -> Unit) {
        editor.error(null)
        try { action(draft.preset()) } catch (e: IllegalArgumentException) { editor.error(e.message) }
    }
    fun apply(p: ParametricPreset, accept: Boolean) {
        actions.applyParametric(p, accept)
        editor.save(p)
        editor.message(R.string.peq_applied)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.peq_title), Modifier.weight(1f), style = Look.type.heading)
            AppButton(stringResource(R.string.peq_graphic), onGraphic)
        }
        // Selection stays visible while the fields and actions scroll (also above the keyboard).
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            draft.filters.indices.forEach { i -> Chip((i + 1).toString(), i == selected) { editor.select(i) } }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val preview = runCatching { draft.preset().eq }.getOrNull()
            if (preview != null) ResponseGraph(preview, selected) else Text(stringResource(R.string.peq_preview_incomplete), style = Look.type.small)
            PeqControl(stringResource(R.string.peq_preamp), draft.preamp, ParametricControl.PREAMP) { editor.edit(draft.copy(preamp = it)) }
            val f = draft.filters[selected]
            fun update(next: ParametricFilterDraft) { editor.edit(draft.copy(filters = draft.filters.mapIndexed { i, old -> if (i == selected) next else old })) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(stringResource(R.string.peq_filter, selected + 1), Modifier.weight(1f))
                Chip(stringResource(R.string.peq_enabled), f.enabled) { update(f.copy(enabled = !f.enabled)) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ParametricFilterType.entries.forEach { type -> Chip(filterTypeLabel(type), f.type == type) { update(f.copy(type = type)) } }
            }
            PeqControl(stringResource(R.string.peq_frequency), f.hz, ParametricControl.FREQUENCY) { update(f.copy(hz = it)) }
            PeqControl(stringResource(R.string.peq_gain), f.gain, ParametricControl.GAIN) { update(f.copy(gain = it)) }
            PeqControl(stringResource(R.string.peq_q), f.q, ParametricControl.Q) { update(f.copy(q = it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.peq_add), { editor.edit(draft.add()); editor.select(draft.filters.size) }, Modifier.weight(1f), enabled = draft.filters.size < 10)
                AppButton(stringResource(R.string.peq_remove), {
                    editor.edit(draft.copy(filters = draft.filters.filterIndexed { i, _ -> i != selected })); editor.select((selected - 1).coerceAtLeast(0))
                }, Modifier.weight(1f), enabled = draft.filters.size > 1)
            }
            PeqField(stringResource(R.string.peq_name), draft.name) { editor.edit(draft.copy(name = it)) }
            error?.let { Text(stringResource(R.string.peq_invalid, it), color = Look.colors.destructive) }
            notice?.let { Text(stringResource(it), style = Look.type.small) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.eq_save), { checked { editor.save(it); editor.message(R.string.peq_saved) } }, Modifier.weight(1f))
                AppButton(stringResource(R.string.peq_apply), { checked {
                    if (target.adjustments(it.eq).isEmpty()) apply(it, false) else reviewText = draft.encode()
                } }, Modifier.weight(1f), primary = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.peq_import), importer, Modifier.weight(1f), enabled = !importing)
                AppButton(stringResource(R.string.eq_new), { editor.edit(ParametricDraft(newName)); editor.select(0) })
            }
            if (profiles.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                profiles.forEach { p -> Chip(p.name, eq.setting.parametric == p) { editor.edit(ParametricDraft.from(p)); editor.select(0) } }
            }
            if (profiles.any { it.name == draft.name }) AppButton(stringResource(R.string.peq_delete), {
                editor.delete(draft.name); editor.message(R.string.peq_deleted)
            }, Modifier.fillMaxWidth(), destructive = true)
            Text(stringResource(R.string.peq_local_note), style = Look.type.small)
            AppButton(stringResource(R.string.peq_info), { info = !info })
            if (info) Text(stringResource(R.string.peq_hint), style = Look.type.small, color = Look.colors.secondaryText)
            Spacer(Modifier.height(8.dp))
        }
    }
    reviewText?.let { text ->
        val p = ParametricDraft.decode(text).preset()
        val changes = target.adjustments(p.eq)
        AppDialog(stringResource(R.string.peq_resolution_title), { reviewText = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.peq_resolution_body), style = Look.type.small)
                changes.forEach { c ->
                    val label = stringResource(when (c.parameter) {
                        "frequency_hz" -> R.string.peq_frequency; "gain_db" -> R.string.peq_gain; "q" -> R.string.peq_q; else -> R.string.peq_preamp
                    })
                    val field = if (c.filter == 0) label else stringResource(R.string.peq_filter_parameter, c.filter, label)
                    Text(stringResource(R.string.peq_adjustment, field, c.original.toString(), c.transmitted.toString()), style = Look.type.small)
                }
            }
            AppButton(stringResource(R.string.peq_accept), { apply(p, true); reviewText = null }, Modifier.fillMaxWidth(), primary = true)
            AppButton(stringResource(R.string.cancel), { reviewText = null }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun filterTypeLabel(type: ParametricFilterType): String = stringResource(when (type) {
    ParametricFilterType.PEAKING -> R.string.peq_peaking
    ParametricFilterType.LOW_SHELF -> R.string.peq_low_shelf
    ParametricFilterType.HIGH_SHELF -> R.string.peq_high_shelf
})

@Composable
private fun PeqControl(label: String, text: String, control: ParametricControl, change: (String) -> Unit) {
    Column {
        PeqField(label, text, control, change)
        Physical {
            AppSlider(control.position(DecimalInput.value(text) ?: control.min), 0..ParametricControl.STEPS,
                { change(control.value(it).toString()) }, description = label,
                origin = if (control == ParametricControl.GAIN) control.position(0.0) else 0)
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun PeqField(label: String, value: String, control: ParametricControl? = null, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = Look.type.small)
        InterceptPlatformTextInput(interceptor = { request, next ->
            next.startInputMethod(object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo): android.view.inputmethod.InputConnection {
                    val connection = request.createInputConnection(outAttributes)
                    if (control != null) outAttributes.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or
                        (if (control.signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0)
                    return connection
                }
            })
        }) {
            BasicTextField(value, { if (control == null || DecimalInput.accepts(it, control.signed)) onChange(it) },
                Modifier.width(if (control == null) 200.dp else 100.dp).semantics { contentDescription = label }
                    .border(Look.shape.hairline, Look.colors.hairline, Look.shape.control).padding(8.dp),
                singleLine = true, textStyle = Look.type.body.copy(color = Look.colors.text), cursorBrush = SolidColor(Look.colors.accent),
                keyboardOptions = if (control == null) KeyboardOptions.Default else KeyboardOptions(keyboardType = KeyboardType.Decimal, autoCorrectEnabled = false))
        }
        if (control?.signed == true) AppButton("±", { onChange(DecimalInput.toggleSign(value)) }, Modifier.semantics { contentDescription = label + " ±" })
    }
}

@Composable
private fun ResponseGraph(eq: ParametricEq, selected: Int) {
    val combined = remember(eq) { List(241) { i -> ParametricResponse.db(eq, 20.0 * 1000.0.pow(i / 240.0)) } }
    val single = remember(eq, selected) { List(241) { i -> ParametricResponse.filterDb(eq.filters[selected], 20.0 * 1000.0.pow(i / 240.0)) } }
    val limit = max(12.0, ceil((combined + single).maxOf { abs(it) } / 6) * 6)
    val colors = Look.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row { Text(stringResource(R.string.peq_response), Modifier.weight(1f), style = Look.type.small, color = colors.accent)
            Text(stringResource(R.string.peq_selected_response, selected + 1), style = Look.type.small, color = colors.secondaryText) }
        Text("±${limit.toInt()} dB", style = Look.type.label)
        Physical {
            Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "20 Hz–20 kHz" }) {
                fun y(db: Double) = (size.height * (1 - (db + limit) / (2 * limit))).toFloat()
                for (hz in listOf(20, 100, 1000, 10000, 20000)) {
                    val x = (ln(hz / 20.0) / ln(1000.0) * size.width).toFloat()
                    drawLine(colors.hairline, Offset(x, 0f), Offset(x, size.height))
                }
                drawLine(colors.hairline, Offset(0f, y(0.0)), Offset(size.width, y(0.0)))
                fun path(values: List<Double>): Path = Path().apply { values.forEachIndexed { i, v ->
                    val x = size.width * i / values.lastIndex
                    if (i == 0) moveTo(x, y(v)) else lineTo(x, y(v))
                } }
                drawPath(path(single), colors.secondaryText, style = Stroke(1.dp.toPx()))
                drawPath(path(combined), colors.accent, style = Stroke(2.dp.toPx()))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("20 Hz", "200 Hz", "2 kHz", "20 kHz").forEach { Text(it, style = Look.type.label) }
            }
        }
    }
}
