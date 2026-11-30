package io.github.omegadestroyer.pairfree.eq

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.omegadestroyer.pairfree.R
import io.github.omegadestroyer.pairfree.hub
import io.github.omegadestroyer.pairfree.protocol.ParametricPreset
import io.github.omegadestroyer.pairfree.protocol.ParametricTxt
import io.github.omegadestroyer.pairfree.protocol.earfun.EarfunPeq
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Activity-scoped: a picker result must outlive the Bluetooth screen that launched it. */
class ParametricEditorViewModel @JvmOverloads constructor(
    app: Application, private val saved: SavedStateHandle,
    store: TextStore = PrefsTextStore(app.hub.prefs),
) : AndroidViewModel(app) {
    val draftText = saved.getStateFlow("peq_draft", ParametricDraft(app.getString(R.string.peq_new_name)).encode())
    val selected = saved.getStateFlow("peq_selected", 0)
    val error = saved.getStateFlow<String?>("peq_error", null)
    val notice = saved.getStateFlow<Int?>("peq_notice", null)
    val importing = MutableStateFlow(false)
    val sessionText = saved.getStateFlow<String?>("peq_edit_session", null)
    val librarySelection = saved.getStateFlow<String?>("peq_library_selection", null)
    private val presets = ParametricPresets(store)
    val profiles = MutableStateFlow(presets.load())

    fun edit(draft: ParametricDraft) { saved["peq_draft"] = draft.encode(); saved["peq_error"] = null; saved["peq_notice"] = null }
    fun select(index: Int) { saved["peq_selected"] = index }
    fun message(value: Int) { saved["peq_notice"] = value; saved["peq_error"] = null }
    fun error(value: String?) { saved["peq_error"] = value }
    private fun save(preset: ParametricPreset) { presets.save(preset); profiles.value = presets.load() }
    fun delete(name: String) {
        presets.delete(name)
        profiles.value = presets.load()
        if (librarySelection.value == name) choose(profiles.value.firstOrNull()?.name)
        message(R.string.peq_deleted)
    }
    fun choose(name: String?) { saved["peq_library_selection"] = name; saved["peq_notice"] = null }
    fun begin(preset: ParametricPreset? = null) {
        val draft = preset?.let(ParametricDraft::from)
            ?: ParametricDraft(presets.availableName(getApplication<Application>().getString(R.string.peq_new_name)))
        saved["peq_edit_session"] = ParametricEditSession(draft, preset?.name).encode()
        edit(draft)
        select(0)
    }
    fun cancel() {
        sessionText.value?.let { edit(ParametricEditSession.decode(it).initial) }
        saved["peq_edit_session"] = null
    }
    fun saveDraft(preset: ParametricPreset) {
        val session = sessionText.value?.let(ParametricEditSession::decode) ?: return
        presets.saveEdit(session.originalName, preset)
        profiles.value = presets.load()
        choose(preset.name)
        saved["peq_edit_session"] = null
        message(R.string.peq_saved)
    }
    fun rename(original: String, name: String) {
        val preset = presets.rename(original, name)
        profiles.value = presets.load()
        choose(preset.name)
        error(null)
    }

    /** Snapshot before launching the picker: selection and the connected screen can disappear meanwhile. */
    fun prepareExport(preset: ParametricPreset): String {
        saved["peq_export_text"] = ParametricExport.text(preset)
        return preset.name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_") + ".txt"
    }
    fun exportDocument(uri: Uri?) {
        val text = saved.get<String>("peq_export_text")
        saved["peq_export_text"] = null
        if (uri == null || text == null) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val stream = getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?: throw java.io.IOException("Cannot open TXT for writing")
                    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                message(R.string.eq_exported)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                error(getApplication<Application>().getString(R.string.eq_export_failed) + ": " + (e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun importDocument(uri: Uri?) {
        if (uri == null) return
        // Keep the URI across recreation/process restoration while the read is pending.
        saved["peq_pending_uri"] = uri.toString()
        if (importing.value) return
        importing.value = true
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val (filename, text) = withContext(Dispatchers.IO) {
                    val resolver = app.contentResolver
                    // Display names are optional provider metadata. A missing column is not a corrupt preset.
                    val name = runCatching {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
                        }
                    }.getOrNull() ?: app.getString(R.string.peq_new_name)
                    val text = resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        val chars = CharArray(ParametricTxt.MAX_CHARS + 1)
                        var length = 0
                        while (length < chars.size) {
                            val count = reader.read(chars, length, chars.size - length)
                            if (count < 0) break
                            length += count
                        }
                        require(length <= ParametricTxt.MAX_CHARS) { "TXT exceeds ${ParametricTxt.MAX_CHARS} characters" }
                        chars.concatToString(0, length)
                    } ?: throw java.io.IOException("Cannot open TXT")
                    name to text
                }
                val eq = ParametricTxt.parse(text)
                EarfunPeq.validate(eq)
                val stem = filename.substringBeforeLast('.', filename).trim().take(65).ifEmpty { app.getString(R.string.peq_new_name) }
                val preset = ParametricPreset(presets.availableName(stem), eq)
                save(preset) // No Bluetooth or apply action, including while disconnected.
                edit(ParametricDraft.from(preset))
                select(0)
                choose(preset.name)
                message(R.string.peq_imported)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                android.util.Log.w("PairFreePeq", "TXT import failed", e)
                error(getApplication<Application>().getString(R.string.peq_import_failed) + ": " + (e.message ?: e.javaClass.simpleName))
            } finally { importing.value = false; saved["peq_pending_uri"] = null }
        }
    }
    init { saved.get<String>("peq_pending_uri")?.let { importDocument(Uri.parse(it)) } }
}
