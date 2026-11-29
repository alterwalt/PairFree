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
class ParametricEditorViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    val draftText = saved.getStateFlow("peq_draft", ParametricDraft(app.getString(R.string.peq_new_name)).encode())
    val selected = saved.getStateFlow("peq_selected", 0)
    val error = saved.getStateFlow<String?>("peq_error", null)
    val notice = saved.getStateFlow<Int?>("peq_notice", null)
    val importing = MutableStateFlow(false)
    private val presets = ParametricPresets(PrefsTextStore(app.hub.prefs))
    val profiles = MutableStateFlow(presets.load())

    fun edit(draft: ParametricDraft) { saved["peq_initialized"] = true; saved["peq_draft"] = draft.encode(); saved["peq_error"] = null; saved["peq_notice"] = null }
    fun initialize(preset: ParametricPreset?) {
        if (saved.get<Boolean>("peq_initialized") == true) return
        if (preset != null) edit(ParametricDraft.from(preset))
        saved["peq_initialized"] = true
    }
    fun select(index: Int) { saved["peq_selected"] = index }
    fun message(value: Int) { saved["peq_notice"] = value }
    fun error(value: String?) { saved["peq_error"] = value }
    fun save(preset: ParametricPreset) { presets.save(preset); profiles.value = presets.load() }
    fun delete(name: String) { presets.delete(name); profiles.value = presets.load() }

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
                var name = stem
                var suffix = 2
                while (presets.load().any { it.name == name }) name = "$stem (${suffix++})"
                val preset = ParametricPreset(name, eq)
                save(preset) // No Bluetooth or apply action, including while disconnected.
                edit(ParametricDraft.from(preset))
                select(0)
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
