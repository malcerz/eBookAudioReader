package pl.czytacz.ui
import pl.malcerz.ebookaudioreader.UiLanguage.tr

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.czytacz.CzytaczApp
import pl.czytacz.tts.ModelCatalog
import pl.czytacz.tts.TtsSettings

@Composable
internal fun ReverbVoiceSection(app: CzytaczApp, settings: TtsSettings, update: (TtsSettings) -> Unit) {
    val status by app.voices.status.collectAsState()
    val speech by app.speech.state.collectAsState()
    val progress by app.models.progress.collectAsState()
    val revision by app.models.revision.collectAsState()
    val encoder = ModelCatalog.reverbEncoder
    val installed = remember(revision, progress) { app.models.isInstalled(encoder) }
    var manualEncoder by remember { mutableStateOf(false) }
    if (manualEncoder) ManualModelDialog(app, encoder, onDismiss = { manualEncoder = false }, onInstall = { manualEncoder = false })
    var profiles by remember { mutableStateOf(app.voices.all()) }
    var uri by remember { mutableStateOf<Uri?>(null) }
    var name by remember { mutableStateOf("") }
    var transcript by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        uri = selected
        selected?.let { runCatching { app.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
    }
    LaunchedEffect(status) {
        profiles = app.voices.all()
        status.created?.let { id ->
            if (profiles.any { it.id == id } && settings.reverbVoice != id) update(settings.copy(reverbVoice = id))
            uri = null; name = ""; transcript = ""
            app.voices.consumeCreated()
        }
    }
    Text(tr("Głos Reverb","Reverb voice"), style = MaterialTheme.typography.titleMedium)
    Row {
        RadioButton(selected = settings.reverbVoice == null, onClick = { update(settings.copy(reverbVoice = null)) }, enabled = !status.busy)
        Text(tr("Wbudowany głos polski","Built-in Polish voice"), Modifier.padding(top = 12.dp))
    }
    profiles.forEach { profile ->
        Row(Modifier.fillMaxWidth()) {
            RadioButton(selected = settings.reverbVoice == profile.id, onClick = { update(settings.copy(reverbVoice = profile.id)) }, enabled = !status.busy)
            Text(profile.name, Modifier.weight(1f).padding(top = 12.dp))
            TextButton(enabled = !status.busy, onClick = {
                if (settings.reverbVoice == profile.id) { app.speech.releaseEngine(); update(settings.copy(reverbVoice = null)) }
                app.voices.delete(profile.id); profiles = app.voices.all()
            }) { Text(tr("Usuń","Delete")) }
        }
    }
    Text(tr("Własny głos z WAV (3–20 s). Najlepiej 5–10 s czystej mowy jednej osoby. Używaj głosów, do których masz zgodę. Nagranie nie jest wysyłane do sieci.","Custom voice from WAV (3–20 s). Ideally 5–10 s of clean speech from one person. Use voices you have permission to use. The recording is not uploaded."), style = MaterialTheme.typography.bodySmall)
    if (!installed) {
        Button(enabled = progress == null && !status.busy, onClick = { app.models.download(encoder) }) { Text(tr("Pobierz enkoder (~654 MB)","Download encoder (~654 MB)")) }
        OutlinedButton(enabled = progress == null && !status.busy, onClick = { manualEncoder = true }) { Text(tr("Wskaż plik enkodera","Select encoder file")) }
        progress?.takeIf { it.id == encoder.id }?.let {
            LinearProgressIndicator(progress = { (it.bytes.toFloat()/it.total).coerceIn(0f,1f) }, modifier = Modifier.fillMaxWidth())
            Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(it.stage))
        }
    } else {
        OutlinedButton(enabled = !status.busy, onClick = { picker.launch(arrayOf("audio/wav","audio/x-wav","audio/*","application/octet-stream")) }) {
            Text(if (uri == null) tr("Wybierz próbkę WAV","Choose WAV sample") else tr("Wybrano WAV – zmień","WAV selected – change"))
        }
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(tr("Nazwa głosu","Voice name")) }, modifier = Modifier.fillMaxWidth(), enabled = !status.busy, singleLine = true)
        OutlinedTextField(value = transcript, onValueChange = { transcript = it }, label = { Text(tr("Dokładny tekst nagrania","Exact recording transcript")) }, modifier = Modifier.fillMaxWidth(), enabled = !status.busy, minLines = 2)
        Button(enabled = !status.busy && !speech.speaking && !speech.loading && uri != null && name.isNotBlank() && transcript.isNotBlank(), onClick = {
            app.speech.releaseEngine()
            app.voices.create(uri!!, name, transcript, app.models.dir(encoder).resolve("codec_encoder.onnx"))
        }) { Text(tr("Utwórz głos lokalnie","Create voice locally")) }
        TextButton(enabled = !status.busy && progress == null, onClick = { app.models.delete(encoder) }) { Text(tr("Usuń enkoder (zachowaj głosy)","Delete encoder (keep voices)")) }
    }
    if (status.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    status.message?.let { Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(it), style = MaterialTheme.typography.bodySmall) }
}
