package pl.czytacz.ui
import pl.malcerz.ebookaudioreader.UiLanguage.tr

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.czytacz.CzytaczApp
import pl.czytacz.tts.ModelVariant

/** Manual file assignment. No folder scanning, no filename guessing. */
@Composable
internal fun ManualModelDialog(app: CzytaczApp, variant: ModelVariant, onDismiss: () -> Unit, onInstall: () -> Unit) {
    var selected by rememberSaveable(variant.id) { mutableStateOf(arrayListOf<String>()) }
    var slot by rememberSaveable(variant.id) { mutableStateOf("") }
    val chosen = selected.chunked(2).filter { it.size == 2 }.associate { it[0] to Uri.parse(it[1]) }
    val progress by app.models.progress.collectAsState()
    val voiceCreation by app.voices.status.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && slot.isNotEmpty()) {
            runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val updated = chosen.toMutableMap().apply { put(slot, uri) }
            selected = ArrayList(updated.flatMap { (key, value) -> listOf(key, value.toString()) })
        }
    }
    fun name(uri: Uri): String = runCatching {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: tr("Wybrany plik","Selected file")

    val files = variant.files.sortedBy { if (it.name == variant.program) 0 else 1 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Wskaż pliki – ","Select files – ") + variant.title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Wybierz oryginalne pliki, nie dodatkowe ZIP-y. Każdy plik zostanie przypisany do wybranego pola.","Select original files, not additional ZIP archives. Each file will be assigned to the selected slot."), style = MaterialTheme.typography.bodySmall)
                for (file in files) {
                    val uri = chosen[file.name]
                    val label = when (file.name) {
                        variant.program -> tr("Model główny (.pte)","Main model (.pte)")
                        "tokenizer.json" -> "Tokenizer"
                        "pl_male_standard.json" -> tr("Profil głosu","Voice profile")
                        "higgs_audio_2_decoder_xnnpack_fp32.pte", "codec_decoder_vulkan_fp16.pte" -> tr("Dekoder audio","Audio decoder")
                        "codec_encoder.onnx" -> tr("Enkoder głosu","Voice encoder")
                        else -> tr("Archiwum modelu (.tar.bz2)","Model archive (.tar.bz2)")
                    }
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    Text(file.name, style = MaterialTheme.typography.labelSmall)
                    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                        slot = file.name
                        picker.launch(arrayOf("*/*"))
                    }) { Text(if (uri == null) tr("Wybierz plik","Choose file") else "✓ " + name(uri)) }
                }
            }
        },
        confirmButton = {
            Button(enabled = progress == null && !voiceCreation.busy && variant.files.all { chosen.containsKey(it.name) }, onClick = {
                app.speech.releaseEngine()
                app.speech.clearError()
                app.models.importManual(variant, chosen)
                onInstall()
            }) { Text(tr("Zainstaluj model","Install model")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Anuluj","Cancel")) } }
    )
}
