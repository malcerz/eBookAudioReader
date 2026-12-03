package pl.czytacz.ui
import pl.malcerz.ebookaudioreader.UiLanguage.tr

import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pl.czytacz.CzytaczApp
import pl.czytacz.book.Book
import pl.czytacz.book.BookPos
import pl.czytacz.book.Chapter
import pl.czytacz.tts.EngineType
import pl.czytacz.tts.ModelCatalog
import pl.czytacz.tts.ModelVariant
import pl.czytacz.tts.SystemTtsEngine
import pl.czytacz.tts.SystemVoice
import pl.czytacz.tts.TtsSettings

private const val SAMPLE = "Dzień dobry. To jest próbka głosu: czytam po polsku, z podświetlaniem każdego słowa."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSettingsScreen(app: CzytaczApp, embedded: Boolean = false, onBack: () -> Unit) {
    var settings by remember { mutableStateOf(TtsSettings.load(app)) }
    fun update(s: TtsSettings) { settings = s; s.save(app) }
    val progress by app.models.progress.collectAsState()
    val installedTick by app.models.revision.collectAsState()
    val error by app.models.error.collectAsState()
    val importResult by app.models.importResult.collectAsState()
    val speech by app.speech.state.collectAsState()
    val voiceCreation by app.voices.status.collectAsState()
    val benchmark by app.speech.bench.collectAsState()
    val hostView = LocalView.current
    DisposableEffect(hostView,benchmark.running) {
        val previous = hostView.keepScreenOn
        if (benchmark.running) hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = previous }
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun download(v: ModelVariant) { app.models.download(v) }
    val importModels = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri -> runCatching { app.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            app.speech.releaseEngine()
            app.models.importArchives(uris)
        }
    }

    Scaffold(topBar = {
        if(!embedded) TopAppBar(title = { Text(tr("Głosy i czytanie","Voices and reading")) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, tr("Wstecz","Back")) }
        })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("eBookAudioReader ${pl.malcerz.ebookaudioreader.BuildConfig.VERSION_NAME} · ${pl.malcerz.ebookaudioreader.BuildConfig.BUILD_COMMIT} · ET ${pl.malcerz.ebookaudioreader.BuildConfig.ET_VERSION}", style = MaterialTheme.typography.labelSmall)
            Text(tr("Modele: Pobrane/Czytacz/Modele","Models: Downloads/Czytacz/Modele"), style = MaterialTheme.typography.titleSmall)
            Text(tr("Wybierz silnik i użyj przycisku Wskaż pliki przy konkretnym modelu. Pliki nie muszą mieć oryginalnych nazw.","Choose an engine and use Select files for the desired model. Files do not need their original names."), style = MaterialTheme.typography.bodySmall)
            if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                TextButton(onClick = { notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) { Text(tr("Zezwól na powiadomienia o pobieraniu","Allow download notifications")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = progress == null && !voiceCreation.busy, onClick = { importModels.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }) { Text(tr("Przywróć kopie ZIP","Restore ZIP backups")) }
                OutlinedButton(enabled = progress == null && !voiceCreation.busy, onClick = { app.models.backupInstalled() }) { Text(tr("Zapisz kopie","Save backups")) }
            }
            progress?.let {
                LinearProgressIndicator(progress = { if (it.total > 0) (it.bytes.toFloat()/it.total).coerceIn(0f,1f) else 0f }, modifier = Modifier.fillMaxWidth())
                Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(it.stage))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(tr("Silnik mowy","Speech engine"), style = MaterialTheme.typography.titleMedium)
            EngineType.entries.forEach { e ->
                Row(Modifier.fillMaxWidth().clickable { update(settings.copy(engine = e)) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = settings.engine == e, onClick = { update(settings.copy(engine = e)) })
                    Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(e.label))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(tr("Tempo: ","Speed: ") + "${"%.2f".format(settings.speed)}×")
            Slider(value = settings.speed, onValueChange = { update(settings.copy(speed = it)) }, valueRange = 0.5f..2.5f)
            if (settings.engine == EngineType.SYSTEM || settings.engine == EngineType.AZURE) {
                Text(tr("Wysokość głosu: ","Pitch: ") + "${"%.2f".format(settings.pitch)}")
                Slider(value = settings.pitch, onValueChange = { update(settings.copy(pitch = it)) }, valueRange = 0.5f..2f)
            }
            if(settings.engine==EngineType.AZURE) AzureSection(app,settings,::update)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !voiceCreation.busy && !benchmark.running, onClick = {
                    val book = Book(tr("Próbka","Sample"), "", listOf(Chapter(tr("Próbka","Sample"), SAMPLE, false)))
                    app.speech.start(book, BookPos(0, 0))
                }) { Text(if (speech.loading) tr("Ładowanie…","Loading…") else tr("Odsłuchaj próbkę","Play sample")) }
                OutlinedButton(onClick = { app.speech.stop() }) { Text("Stop") }
            }
            if (settings.engine != EngineType.SYSTEM && settings.engine != EngineType.AZURE) {
                if(!settings.isVulkan()) {
                Text(tr("Wątki CPU: ","CPU threads: ")+(if(settings.threads()==0) "auto" else settings.threads().toString()))
                Slider(value=settings.threads().toFloat().coerceAtLeast(if(settings.engine==EngineType.REVERB) 0f else 1f), onValueChange={update(settings.withThreads(it.toInt()))}, valueRange=(if(settings.engine==EngineType.REVERB) 0f else 1f)..8f, steps=if(settings.engine==EngineType.REVERB) 7 else 6, enabled=!benchmark.running && !speech.speaking && !speech.loading)
                }
                Text(tr("Benchmark energii · ta sama próbka, tempo 1,00×, bez odtwarzania","Energy benchmark · same sample, speed 1.00×, no playback"), style = MaterialTheme.typography.bodySmall)
                Text(tr("Odłącz ładowarkę, zachowaj tę samą jasność ekranu. Rozgrzewka, 10 s pomiaru spoczynkowego, min. 45 s syntezy (do 30 cykli).","Unplug charger, keep brightness constant. Warm-up, 10 s idle measurement, at least 45 s synthesis (up to 30 cycles)."), style = MaterialTheme.typography.bodySmall)
                if (benchmark.running) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Test: " + benchmark.label)
                    TextButton(onClick = { app.speech.cancelBenchmark() }) { Text(tr("Anuluj test","Cancel test")) }
                } else {
                    OutlinedButton(enabled = !voiceCreation.busy && progress == null && !speech.speaking && !speech.loading,
                        onClick = { app.speech.startBenchmark() }) { Text(tr("Benchmark modelu","Model benchmark")) }
                    if(!settings.isVulkan()) OutlinedButton(enabled = !voiceCreation.busy && progress == null && !speech.speaking && !speech.loading,
                        onClick = { app.speech.startThreadBenchmark() }) { Text(tr("Benchmark wątków: 1, 2, 3, 4, 6, 8","Thread benchmark: 1, 2, 3, 4, 6, 8")) }
                }
                benchmark.recommendedThreads?.takeIf{!settings.isVulkan() && benchmark.recommendationKey==settings.withThreads(4).engineKey()}?.let{ n ->
                    Text(tr("Najmniej energii netto na cykl przy ≥1,5× realtime: $n wątków","Lowest net energy per cycle at ≥1.5× realtime: $n threads"))
                    TextButton(onClick={update(settings.withThreads(n))}){Text(tr("Zastosuj $n wątków","Apply $n threads"))}
                }
                benchmark.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                benchmark.results.forEach { result ->
                    Text(result.report(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                }
                if (benchmark.results.isNotEmpty()) TextButton(onClick = {
                    (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Benchmark TTS", benchmark.results.joinToString("\n\n") { it.report() }))
                }) { Text(tr("Kopiuj wyniki benchmarku","Copy benchmark results")) }
            }
            speech.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("TTS", it)) }) { Text(tr("Kopiuj błąd","Copy error")) }
            }
            if (settings.engine == EngineType.REVERB) {
                val diagnosticScope = rememberCoroutineScope()
                TextButton(onClick = {
                    diagnosticScope.launch {
                        val report = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            pl.czytacz.tts.BackendReport.latest(app) + "\n\n" + pl.czytacz.tts.NativeCrashReport.latest(app)
                        }
                        (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                            .setPrimaryClip(android.content.ClipData.newPlainText("Reverb crash", report))
                    }
                }) { Text(tr("Kopiuj raport backendu Reverb","Copy Reverb backend report")) }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            when (settings.engine) {
                EngineType.AZURE -> Unit
                EngineType.SYSTEM -> SystemSection(app, settings, ::update)
                EngineType.SUPERTONIC -> {
                    val v = ModelCatalog.supertonic.first()
                    ModelRow(app, v, installedTick, progress?.takeIf { it.id == v.id }, busy = progress != null, selected = true,
                        onSelect = {}, onDownload = { download(v) }, onDelete = { app.speech.releaseEngine(); app.models.delete(v) })
                    Text(tr("Głos (0–9): ${settings.supertonicSpeaker + 1}","Voice (0–9): ${settings.supertonicSpeaker + 1}"), Modifier.padding(top = 8.dp))
                    Slider(value = settings.supertonicSpeaker.toFloat(), onValueChange = { update(settings.copy(supertonicSpeaker = it.toInt())) },
                        valueRange = 0f..9f, steps = 8)
                    Text(tr("Kroki syntezy (więcej = lepiej, wolniej): ${settings.supertonicSteps}","Synthesis steps (more = better, slower): ${settings.supertonicSteps}"))
                    Slider(value = settings.supertonicSteps.toFloat(), onValueChange = { update(settings.copy(supertonicSteps = it.toInt())) },
                        valueRange = 2f..10f, steps = 7)
                    Text(tr("Model ma 5 głosów męskich i 5 żeńskich; posłuchaj próbek, aby wybrać.","The model has 5 male and 5 female voices; listen to samples to choose."), style = MaterialTheme.typography.bodySmall)
                }
                EngineType.PIPER -> {
                    Text(tr("Każdy głos w trzech wariantach: int8 (najszybszy) → fp16 → fp32 (pełna precyzja).","Each voice has three variants: int8 (fastest) → fp16 → fp32 (full precision)."), style = MaterialTheme.typography.bodySmall)
                    ModelCatalog.piper.forEach { v ->
                        ModelRow(app, v, installedTick, progress?.takeIf { it.id == v.id }, busy = progress != null, selected = settings.piperModel == v.id,
                            onSelect = { update(settings.copy(piperModel = v.id)) }, onDownload = { download(v) },
                            onDelete = { app.speech.releaseEngine(); app.models.delete(v) })
                    }
                }
                EngineType.REVERB -> {
                    Text(tr("Reverb INT8 CPU XNNPACK lub INT4 GPU Vulkan. Polski głos wbudowany lub własny z WAV. Licencja wag: tylko użytek niekomercyjny (CC BY-NC 4.0).","Reverb INT8 CPU XNNPACK or INT4 GPU Vulkan. Built-in Polish voice or custom WAV voice. Weights license: non-commercial use only (CC BY-NC 4.0)."), style = MaterialTheme.typography.bodySmall)
                    Text(tr("Dekoder dźwięku: ","Audio decoder: ") + "Built with Higgs Materials licensed from Boson AI USA, Inc., Copyright Boson AI USA, Inc., " +
                        "All Rights Reserved and Meta Llama 3 licensed under the Meta Llama 3 Community License, Copyright Meta Platforms, Inc., All Rights Reserved.",
                        style = MaterialTheme.typography.labelSmall)
                    val variants = ModelCatalog.reverb
                    variants.forEach { v ->
                        ModelRow(app, v, installedTick, progress?.takeIf { it.id == v.id }, busy = progress != null, selected = settings.reverbModel == v.id,
                            onSelect = { update(settings.copy(reverbModel = v.id)) }, onDownload = { download(v) },
                            onDelete = { app.speech.releaseEngine(); app.models.delete(v) })
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    ReverbVoiceSection(app, settings, ::update)
                }
            }
        }
    }
    importResult?.let { result ->
        if (error == null) AlertDialog(onDismissRequest = { app.models.clearImportResult() }, confirmButton = { TextButton(onClick = { app.models.clearImportResult() }) { Text("OK") } }, title = { Text(tr("Import modeli","Import models")) }, text = { Text(result, modifier = Modifier.verticalScroll(rememberScrollState())) })
    }
    error?.let { e ->
        AlertDialog(onDismissRequest = { app.models.clearError() }, confirmButton = { TextButton(onClick = { app.models.clearError() }) { Text("OK") } }, text = { Text(e) })
    }
}

@Composable
private fun SystemSection(app: CzytaczApp, settings: TtsSettings, update: (TtsSettings) -> Unit) {
    var engines by remember { mutableStateOf<List<TextToSpeech.EngineInfo>>(emptyList()) }
    var voices by remember { mutableStateOf<List<SystemVoice>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(settings.systemEngine) {
        val (e, v) = SystemTtsEngine.inspect(app, settings.systemEngine)
        engines = e; voices = v; loaded = true
    }
    Text(tr("Silnik systemowy","System engine"), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemEngine = null, systemVoice = null)) }, verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = settings.systemEngine == null, onClick = { update(settings.copy(systemEngine = null, systemVoice = null)) })
        Text(tr("Domyślny w systemie","System default"))
    }
    engines.forEach { e ->
        Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemEngine = e.name, systemVoice = null)) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = settings.systemEngine == e.name, onClick = { update(settings.copy(systemEngine = e.name, systemVoice = null)) })
            Text(e.label)
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(tr("Polskie głosy","Polish voices"), style = MaterialTheme.typography.titleSmall)
    if (loaded && voices.isEmpty()) Text(tr("Brak polskich głosów. Zainstaluj dane głosowe w Ustawieniach → Zamiana tekstu na mowę.","No Polish voices. Install voice data in Settings → Text-to-speech."))
    val male = voices.count { it.gender == "mężczyzna" }
    if (voices.isNotEmpty()) Text(if (male > 0) tr("Głosy męskie: $male","Male voices: $male") else tr("Silnik nie oznacza płci głosów — posłuchaj próbek.","The engine does not label voice gender — listen to samples."),
        style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemVoice = null)) }, verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = settings.systemVoice == null, onClick = { update(settings.copy(systemVoice = null)) })
        Text(tr("Domyślny polski","Default Polish voice"))
    }
    voices.forEach { v ->
        Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemVoice = v.name)) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = settings.systemVoice == v.name, onClick = { update(settings.copy(systemVoice = v.name)) })
            Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(v.label))
        }
    }
}

@Composable
private fun ModelRow(
    app: CzytaczApp, v: ModelVariant, tick: Int, progress: pl.czytacz.tts.ModelManager.Progress?, selected: Boolean,
    busy: Boolean,
    onSelect: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit,
) {
    val installed = remember(tick, progress) { app.models.isInstalled(v) }
    var manual by remember(v.id) { mutableStateOf(false) }
    if (manual) ManualModelDialog(app, v, onDismiss = { manual = false }, onInstall = { onSelect(); manual = false })
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(Modifier.weight(1f)) {
            Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(v.title))
            Text("${pl.malcerz.ebookaudioreader.UiLanguage.catalog(v.detail)} · ${v.sizeBytes / 1_000_000} MB", style = MaterialTheme.typography.bodySmall)
            if (!installed) OutlinedButton(enabled = !busy, onClick = { manual = true }) { Text(tr("Wskaż pliki","Select files")) }
            if (progress != null) {
                LinearProgressIndicator(progress = { if (progress.total > 0) (progress.bytes.toFloat() / progress.total).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                Text(pl.malcerz.ebookaudioreader.UiLanguage.catalog(progress.stage), style = MaterialTheme.typography.labelSmall)
            }
        }
        when {
            installed -> {
                Icon(Icons.Default.CheckCircle, tr("Pobrany","Downloaded"), tint = MaterialTheme.colorScheme.primary)
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, tr("Usuń","Delete")) }
            }
            progress == null -> IconButton(onClick = onDownload, enabled = !busy) { Icon(Icons.Default.Download, tr("Pobierz","Download")) }
        }
    }
}
