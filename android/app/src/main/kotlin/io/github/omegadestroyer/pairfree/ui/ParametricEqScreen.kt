package io.github.omegadestroyer.pairfree.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.eq.*
import io.github.omegadestroyer.pairfree.protocol.*
import io.github.omegadestroyer.pairfree.ui.theme.Look
import kotlin.math.*

internal val LocalPeqEditor = staticCompositionLocalOf<ParametricEditorViewModel> { error("PEQ editor requires activity scope") }
internal val LocalPeqImport = staticCompositionLocalOf<() -> Unit> { {} }
internal val LocalPeqExport = staticCompositionLocalOf<(ParametricPreset) -> Unit> { {} }

@Composable
internal fun ParametricEqScreen(eq: EqState, actions: EqActions, onGraphic: () -> Unit) {
    val target = eq.target.parametric ?: return
    val editor = LocalPeqEditor.current
    val importer = LocalPeqImport.current
    val exporter = LocalPeqExport.current
    val draftText by editor.draftText.collectAsState()
    val draft = remember(draftText) { ParametricDraft.decode(draftText) }
    val sessionText by editor.sessionText.collectAsState()
    val session = remember(sessionText) { sessionText?.let(ParametricEditSession::decode) }
    val selection by editor.selected.collectAsState()
    val profiles by editor.profiles.collectAsState()
    val librarySelection by editor.librarySelection.collectAsState()
    val chosen = profiles.firstOrNull { it.name == librarySelection }
        ?: appliedParametricPreset(profiles, eq.setting.parametric) ?: profiles.firstOrNull()
    val error by editor.error.collectAsState()
    val notice by editor.notice.collectAsState()
    val importing by editor.importing.collectAsState()
    var precisionText by rememberSaveable { mutableStateOf<String?>(null) }
    var exitTo by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    fun checked(action: () -> Unit) {
        editor.error(null)
        try { action() } catch (e: IllegalArgumentException) { editor.error(e.message) }
    }
    fun leave(graphic: Boolean) {
        if (session?.changed(draft) == true) exitTo = if (graphic) "graphic" else "library"
        else { editor.cancel(); if (graphic) onGraphic() }
    }
    BackHandler(enabled = session != null) { leave(false) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoundHeader(native = true, onMode = { if (!it) leave(true) })
        if (session != null) {
            ParametricEditor(draft, selection.coerceIn(draft.filters.indices), editor::edit, editor::select,
                onSave = { naming = true }, onCancel = { leave(false) })
        } else {
            ParametricLibrary(eq, profiles, chosen, importing, notice,
                onPick = { preset -> checked {
                    // Explicit selection applies immediately. Originals remain exact in local storage;
                    // only the existing serializer's device-resolution conversion is accepted here.
                    actions.applyParametric(preset, acceptQuantization = true)
                    editor.choose(preset.name)
                } },
                onMenu = { editor.choose(it.name); menuFor = it.name },
                onNew = { editor.begin() }, onImport = importer,
                onExport = { chosen?.let { checked { exporter(it) } } })
        }
    }
    menuFor?.let { name -> profiles.firstOrNull { it.name == name }?.let { preset ->
        AppDialog(preset.name, { menuFor = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.peq_action_edit), { menuFor = null; editor.begin(preset) }, Modifier.fillMaxWidth(), enabled = !importing)
                AppButton(stringResource(R.string.peq_action_rename), { menuFor = null; renaming = name }, Modifier.fillMaxWidth())
                AppButton(stringResource(R.string.peq_resolution_title), {
                    menuFor = null; precisionText = ParametricDraft.from(preset).encode()
                }, Modifier.fillMaxWidth())
                Divider()
                AppButton(stringResource(R.string.peq_action_delete), { menuFor = null; deleting = name }, Modifier.fillMaxWidth(), destructive = true)
            }
        }
    } }
    if (naming && session != null) TextEntryDialog(
        stringResource(R.string.peq_name), session.saveName, stringResource(R.string.peq_name),
        stringResource(R.string.peq_action_save), 80,
        onDone = { name -> checked { editor.saveDraft(draft.copy(name = name.trim()).preset()); naming = false } },
        onDismiss = { naming = false }, dismissOnDone = false,
    )
    exitTo?.let { destination ->
        ConfirmDialog(stringResource(R.string.peq_discard_title), stringResource(R.string.peq_discard_body),
            stringResource(R.string.peq_discard), onConfirm = { editor.cancel(); if (destination == "graphic") onGraphic() },
            onDismiss = { exitTo = null }, destructive = true)
    }
    deleting?.let { name ->
        ConfirmDialog(stringResource(R.string.eq_delete_title, name), stringResource(R.string.peq_delete_body),
            stringResource(R.string.peq_action_delete), onConfirm = { editor.delete(name) }, onDismiss = { deleting = null }, destructive = true)
    }
    renaming?.let { name ->
        TextEntryDialog(stringResource(R.string.peq_action_rename), name, stringResource(R.string.peq_name),
            stringResource(R.string.peq_action_rename), 80, onDone = { checked { editor.rename(name, it); renaming = null } },
            onDismiss = { renaming = null }, dismissOnDone = false)
    }
    precisionText?.let { text ->
        val p = remember(text) { ParametricDraft.decode(text).preset() }
        val changes = target.adjustments(p.eq)
        AppDialog(stringResource(R.string.peq_resolution_title), { precisionText = null }) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.peq_resolution_body), style = Look.type.small)
                if (changes.isEmpty()) Text(stringResource(R.string.peq_resolution_exact), style = Look.type.small)
                changes.forEach { c ->
                    val label = stringResource(when (c.parameter) {
                        "frequency_hz" -> R.string.peq_frequency; "gain_db" -> R.string.peq_gain; "q" -> R.string.peq_q; else -> R.string.peq_preamp
                    })
                    val field = if (c.filter == 0) label else stringResource(R.string.peq_filter_parameter, c.filter, label)
                    Text(stringResource(R.string.peq_adjustment, field, c.original.toString(), c.transmitted.toString()), style = Look.type.small)
                }
            }
            AppButton(stringResource(R.string.close), { precisionText = null }, Modifier.fillMaxWidth())
        }
    }
    // Last, so validation errors appear above the naming dialog without throwing away the entered name.
    error?.let { problem ->
        AppDialog(stringResource(R.string.peq_error_details), { editor.error(null) }) {
            Text(problem, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), color = Look.colors.destructive)
            AppButton(stringResource(R.string.close), { editor.error(null) }, Modifier.fillMaxWidth())
        }
    }
}

/** Only the preset list scrolls. Header, response, state, actions and the parent's tab bar stay put. */
@Composable
private fun ColumnScope.ParametricLibrary(
    eq: EqState, profiles: List<ParametricPreset>, chosen: ParametricPreset?, importing: Boolean,
    notice: Int?, onPick: (ParametricPreset) -> Unit,
    onMenu: (ParametricPreset) -> Unit, onNew: () -> Unit, onImport: () -> Unit, onExport: () -> Unit,
) {
    val appliedPreset = if (eq.known) appliedParametricPreset(profiles, eq.setting.parametric) else null
    BoxWithConstraints(Modifier.weight(1f)) {
        val graphHeight = (maxHeight * .20f).coerceIn(28.dp, 130.dp)
        val wide = maxWidth >= 600.dp
        val preview = chosen ?: eq.setting.parametric
        val graph: @Composable () -> Unit = {
            ResponseGraph(preview?.eq ?: ParametricEq(0.0, emptyList()), height = graphHeight, legend = false)
        }
        val applied: @Composable () -> Unit = {
            LastAppliedEq(eq)
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (wide) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(2f)) { graph() }
                Box(Modifier.weight(1f)) { applied() }
            } else {
                graph()
                applied()
            }
            Divider()
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (profiles.isEmpty()) item {
                    Text(stringResource(R.string.peq_empty), Modifier.padding(vertical = 12.dp), color = Look.colors.secondaryText)
                }
                items(profiles, key = { it.name }) { preset ->
                    val applied = appliedPreset == preset
                    Column(Modifier.fillMaxWidth()
                        .surface(Look.shape.control, if (applied) Look.colors.highlight else Look.colors.panel,
                            if (applied) Look.colors.accent else Look.colors.outline)
                        .combinedClickable(role = Role.RadioButton, onClick = { onPick(preset) },
                            onLongClick = { onMenu(preset) }, onLongClickLabel = stringResource(R.string.peq_preset_actions))
                        .semantics { selected = applied }
                        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(preset.name, style = Look.type.heading,
                            color = if (applied && !Look.shape.selectedFill) Look.colors.accent else Look.colors.text)
                        Text(if (applied) stringResource(R.string.peq_last_applied_label)
                            else stringResource(R.string.peq_filter_count, preset.eq.filters.size),
                            style = Look.type.small, color = if (applied && Look.shape.selectedFill) Look.colors.text else Look.colors.secondaryText)
                    }
                }
            }
        }
    }
    if (notice != null) Text(stringResource(notice), style = Look.type.small, color = Look.colors.secondaryText,
        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val padding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
        AppButton(stringResource(R.string.eq_new), onNew, Modifier.weight(1f), enabled = !importing, contentPadding = padding)
        AppButton(stringResource(R.string.peq_action_import), onImport, Modifier.weight(1f), enabled = !importing, contentPadding = padding)
        AppButton(stringResource(R.string.peq_action_export), onExport, Modifier.weight(1f), enabled = chosen != null, contentPadding = padding)
    }
}

@Composable
private fun ColumnScope.ParametricEditor(
    draft: ParametricDraft, selected: Int, edit: (ParametricDraft) -> Unit, select: (Int) -> Unit,
    onSave: () -> Unit, onCancel: () -> Unit,
) {
    var filterMenu by rememberSaveable { mutableStateOf<Int?>(null) }
    var preampOpen by rememberSaveable { mutableStateOf(false) }
    // Stable positional slots, including duplicate center frequencies. Only this selector stays fixed.
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        draft.filters.indices.chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { i ->
                    FilterSelector(i, draft.filters[i].enabled, i == selected, Modifier.weight(1f),
                        onClick = { select(i) }, onLongClick = { filterMenu = i })
                }
                repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val padding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
            AppButton(stringResource(R.string.peq_add), { edit(draft.add()); select(draft.filters.size) },
                Modifier.weight(1f).fillMaxHeight(), enabled = draft.filters.size < 10, contentPadding = padding)
            AppButton(stringResource(R.string.peq_remove), {
                edit(draft.copy(filters = draft.filters.filterIndexed { i, _ -> i != selected })); select((selected - 1).coerceAtLeast(0))
            }, Modifier.weight(1f).fillMaxHeight(), enabled = draft.filters.size > 1, contentPadding = padding)
            val preampDescription = stringResource(R.string.peq_preamp) + ": " + draft.preamp
            AppButton(stringResource(R.string.peq_preamp_button, draft.preamp), { preampOpen = true },
                Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = preampDescription }, contentPadding = padding)
        }
        val preview = runCatching { draft.preset().eq }.getOrNull()
        if (preview != null) ResponseGraph(preview, selected) else Text(stringResource(R.string.peq_preview_incomplete), style = Look.type.small)
        val f = draft.filters[selected]
        fun update(next: ParametricFilterDraft) { edit(draft.copy(filters = draft.filters.mapIndexed { i, old -> if (i == selected) next else old })) }
        Segmented(ParametricFilterType.entries, f.type, { filterTypeLabel(it) }, { update(f.copy(type = it)) })
        PeqControl(stringResource(R.string.peq_frequency), f.hz, ParametricControl.FREQUENCY) { update(f.copy(hz = it)) }
        PeqControl(stringResource(R.string.peq_gain), f.gain, ParametricControl.GAIN) { update(f.copy(gain = it)) }
        PeqControl(stringResource(R.string.peq_q), f.q, ParametricControl.Q) { update(f.copy(q = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(stringResource(R.string.peq_action_save), onSave, Modifier.weight(1f), primary = true)
            AppButton(stringResource(R.string.cancel), onCancel, Modifier.weight(1f))
        }
    }
    filterMenu?.takeIf { it in draft.filters.indices }?.let { i ->
        AppDialog(stringResource(R.string.peq_filter, i + 1), { filterMenu = null }) {
            AppButton(stringResource(if (draft.filters[i].enabled) R.string.peq_disable else R.string.peq_enable), {
                edit(draft.toggle(i)); filterMenu = null
            }, Modifier.fillMaxWidth())
        }
    }
    if (preampOpen) {
        var text by rememberSaveable { mutableStateOf(draft.preamp) }
        val valid = DecimalInput.value(text)?.let { it in ParametricControl.PREAMP.min..ParametricControl.PREAMP.max } == true
        AppDialog(stringResource(R.string.peq_preamp), { preampOpen = false }) {
            PeqControl(stringResource(R.string.peq_preamp), text, ParametricControl.PREAMP) { text = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppButton(stringResource(R.string.cancel), { preampOpen = false }, Modifier.weight(1f))
                AppButton(stringResource(R.string.peq_done), { edit(draft.copy(preamp = text)); preampOpen = false },
                    Modifier.weight(1f), primary = true, enabled = valid)
            }
        }
    }
}

@Composable
private fun FilterSelector(index: Int, enabled: Boolean, selected: Boolean, modifier: Modifier,
    onClick: () -> Unit, onLongClick: () -> Unit,
) {
    val c = Look.colors
    val ink = if (enabled) c.accent else c.secondaryText
    val label = stringResource(R.string.peq_filter, index + 1)
    val state = stringResource(if (enabled) R.string.peq_enabled else R.string.peq_disabled)
    Box(modifier.heightIn(min = Look.shape.touch)
        .surface(Look.shape.control, if (selected) ink else c.panel, ink)
        .combinedClickable(role = Role.RadioButton, onClick = onClick, onLongClick = onLongClick,
            onLongClickLabel = stringResource(R.string.peq_filter_actions))
        .semantics { contentDescription = label; stateDescription = state; this.selected = selected }
        .padding(horizontal = 4.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Text((index + 1).toString(), style = Look.type.body,
            color = if (!selected) ink else if (enabled) c.onAccent else c.background)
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
                Modifier.widthIn(max = if (control == null) 180.dp else 100.dp).semantics { contentDescription = label }
                    .border(Look.shape.hairline, Look.colors.hairline, Look.shape.control).padding(8.dp),
                singleLine = true, textStyle = Look.type.body.copy(color = Look.colors.text), cursorBrush = SolidColor(Look.colors.accent),
                keyboardOptions = if (control == null) KeyboardOptions.Default else KeyboardOptions(keyboardType = KeyboardType.Decimal, autoCorrectEnabled = false))
        }
        if (control?.signed == true) AppButton("±", { onChange(DecimalInput.toggleSign(value)) }, Modifier.semantics { contentDescription = label + " ±" })
    }
}

@Composable
private fun ResponseGraph(eq: ParametricEq, selected: Int? = null, height: Dp = 130.dp, legend: Boolean = true) {
    val combined = remember(eq) { List(241) { i -> ParametricResponse.db(eq, 20.0 * 1000.0.pow(i / 240.0)) } }
    val single = remember(eq, selected) { if (selected == null) emptyList() else List(241) { i -> ParametricResponse.filterDb(eq.filters[selected], 20.0 * 1000.0.pow(i / 240.0)) } }
    val limit = max(12.0, ceil((combined + single).maxOf { abs(it) } / 6) * 6)
    val colors = Look.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (legend) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.peq_response), Modifier.weight(1f), style = Look.type.small, color = colors.accent,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (selected != null) Text(stringResource(R.string.peq_selected_curve), style = Look.type.small, color = colors.secondaryText)
            else Text("±${limit.toInt()} dB", style = Look.type.label)
        }
        if (selected != null) Text("±${limit.toInt()} dB", style = Look.type.label)
        Physical {
            Box {
                Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = "20 Hz–20 kHz" }) {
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
                    if (single.isNotEmpty()) drawPath(path(single), colors.secondaryText, style = Stroke(1.dp.toPx()))
                    drawPath(path(combined), colors.accent, style = Stroke(2.dp.toPx()))
                }
                if (!legend) Text("±${limit.toInt()} dB", Modifier.align(Alignment.TopEnd).padding(4.dp), style = Look.type.label)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("20 Hz", "200 Hz", "2 kHz", "20 kHz").forEach { Text(it, style = Look.type.label) }
            }
        }
    }
}
