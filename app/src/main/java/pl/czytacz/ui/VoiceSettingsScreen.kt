package pl.czytacz.ui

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
        if(!embedded) TopAppBar(title = { Text("Głosy i czytanie") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") }
        })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("eBookAudioReader ${pl.malcerz.ebookaudioreader.BuildConfig.VERSION_NAME} · ${pl.malcerz.ebookaudioreader.BuildConfig.BUILD_COMMIT} · ET ${pl.malcerz.ebookaudioreader.BuildConfig.ET_VERSION}", style = MaterialTheme.typography.labelSmall)
            Text("Modele: Pobrane/Czytacz/Modele", style = MaterialTheme.typography.titleSmall)
            Text("Wybierz silnik i użyj przycisku Wskaż pliki przy konkretnym modelu. Pliki nie muszą mieć oryginalnych nazw.", style = MaterialTheme.typography.bodySmall)
            if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                TextButton(onClick = { notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }) { Text("Zezwól na powiadomienia o pobieraniu") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = progress == null && !voiceCreation.busy, onClick = { importModels.launch(arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")) }) { Text("Przywróć kopie ZIP") }
                OutlinedButton(enabled = progress == null && !voiceCreation.busy, onClick = { app.models.backupInstalled() }) { Text("Zapisz kopie") }
            }
            progress?.let {
                LinearProgressIndicator(progress = { if (it.total > 0) (it.bytes.toFloat()/it.total).coerceIn(0f,1f) else 0f }, modifier = Modifier.fillMaxWidth())
                Text(it.stage)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Silnik mowy", style = MaterialTheme.typography.titleMedium)
            EngineType.entries.forEach { e ->
                Row(Modifier.fillMaxWidth().clickable { update(settings.copy(engine = e)) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = settings.engine == e, onClick = { update(settings.copy(engine = e)) })
                    Text(e.label)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Tempo: ${"%.2f".format(settings.speed)}×")
            Slider(value = settings.speed, onValueChange = { update(settings.copy(speed = it)) }, valueRange = 0.5f..2.5f)
            if (settings.engine == EngineType.SYSTEM) {
                Text("Wysokość głosu: ${"%.2f".format(settings.pitch)}")
                Slider(value = settings.pitch, onValueChange = { update(settings.copy(pitch = it)) }, valueRange = 0.5f..2f)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !voiceCreation.busy && !benchmark.running, onClick = {
                    val book = Book("Próbka", "", listOf(Chapter("Próbka", SAMPLE, false)))
                    app.speech.start(book, BookPos(0, 0))
                }) { Text(if (speech.loading) "Ładowanie…" else "Odsłuchaj próbkę") }
                OutlinedButton(onClick = { app.speech.stop() }) { Text("Stop") }
            }
            if (settings.engine != EngineType.SYSTEM) {
                if(!settings.isVulkan()) {
                Text("Wątki CPU: "+(if(settings.threads()==0) "auto" else settings.threads().toString()))
                Slider(value=settings.threads().toFloat().coerceAtLeast(if(settings.engine==EngineType.REVERB) 0f else 1f), onValueChange={update(settings.withThreads(it.toInt()))}, valueRange=(if(settings.engine==EngineType.REVERB) 0f else 1f)..8f, steps=if(settings.engine==EngineType.REVERB) 7 else 6, enabled=!benchmark.running && !speech.speaking && !speech.loading)
                }
                Text("Benchmark energii · ta sama próbka, tempo 1,00×, bez odtwarzania", style = MaterialTheme.typography.bodySmall)
                Text("Odłącz ładowarkę, zachowaj tę samą jasność ekranu. Rozgrzewka, 10 s pomiaru spoczynkowego, min. 45 s syntezy (do 30 cykli).", style = MaterialTheme.typography.bodySmall)
                if (benchmark.running) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Test: " + benchmark.label)
                    TextButton(onClick = { app.speech.cancelBenchmark() }) { Text("Anuluj test") }
                } else {
                    OutlinedButton(enabled = !voiceCreation.busy && progress == null && !speech.speaking && !speech.loading,
                        onClick = { app.speech.startBenchmark() }) { Text("Benchmark modelu") }
                    if(!settings.isVulkan()) OutlinedButton(enabled = !voiceCreation.busy && progress == null && !speech.speaking && !speech.loading,
                        onClick = { app.speech.startThreadBenchmark() }) { Text("Benchmark wątków: 1, 2, 3, 4, 6, 8") }
                }
                benchmark.recommendedThreads?.takeIf{!settings.isVulkan() && benchmark.recommendationKey==settings.withThreads(4).engineKey()}?.let{ n ->
                    Text("Najmniej energii netto na cykl przy ≥1,5× realtime: $n wątków")
                    TextButton(onClick={update(settings.withThreads(n))}){Text("Zastosuj $n wątków")}
                }
                benchmark.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                benchmark.results.forEach { result ->
                    Text(result.report(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                }
                if (benchmark.results.isNotEmpty()) TextButton(onClick = {
                    (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("Benchmark TTS", benchmark.results.joinToString("\n\n") { it.report() }))
                }) { Text("Kopiuj wyniki benchmarku") }
            }
            speech.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { (app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("TTS", it)) }) { Text("Kopiuj błąd") }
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
                }) { Text("Kopiuj raport backendu Reverb") }
            }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            when (settings.engine) {
                EngineType.SYSTEM -> SystemSection(app, settings, ::update)
                EngineType.SUPERTONIC -> {
                    val v = ModelCatalog.supertonic.first()
                    ModelRow(app, v, installedTick, progress?.takeIf { it.id == v.id }, busy = progress != null, selected = true,
                        onSelect = {}, onDownload = { download(v) }, onDelete = { app.speech.releaseEngine(); app.models.delete(v) })
                    Text("Głos (0–9): ${settings.supertonicSpeaker + 1}", Modifier.padding(top = 8.dp))
                    Slider(value = settings.supertonicSpeaker.toFloat(), onValueChange = { update(settings.copy(supertonicSpeaker = it.toInt())) },
                        valueRange = 0f..9f, steps = 8)
                    Text("Kroki syntezy (więcej = lepiej, wolniej): ${settings.supertonicSteps}")
                    Slider(value = settings.supertonicSteps.toFloat(), onValueChange = { update(settings.copy(supertonicSteps = it.toInt())) },
                        valueRange = 2f..10f, steps = 7)
                    Text("Model ma 5 głosów męskich i 5 żeńskich; posłuchaj próbek, aby wybrać.", style = MaterialTheme.typography.bodySmall)
                }
                EngineType.PIPER -> {
                    Text("Każdy głos w trzech wariantach: int8 (najszybszy) → fp16 → fp32 (pełna precyzja).", style = MaterialTheme.typography.bodySmall)
                    ModelCatalog.piper.forEach { v ->
                        ModelRow(app, v, installedTick, progress?.takeIf { it.id == v.id }, busy = progress != null, selected = settings.piperModel == v.id,
                            onSelect = { update(settings.copy(piperModel = v.id)) }, onDownload = { download(v) },
                            onDelete = { app.speech.releaseEngine(); app.models.delete(v) })
                    }
                }
                EngineType.REVERB -> {
                    Text("Reverb INT8 CPU XNNPACK lub INT4 GPU Vulkan. Polski głos wbudowany lub własny z WAV. Licencja wag: tylko użytek niekomercyjny (CC BY-NC 4.0).", style = MaterialTheme.typography.bodySmall)
                    Text("Dekoder dźwięku: Built with Higgs Materials licensed from Boson AI USA, Inc., Copyright Boson AI USA, Inc., " +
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
        if (error == null) AlertDialog(onDismissRequest = { app.models.clearImportResult() }, confirmButton = { TextButton(onClick = { app.models.clearImportResult() }) { Text("OK") } }, title = { Text("Import modeli") }, text = { Text(result, modifier = Modifier.verticalScroll(rememberScrollState())) })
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
    Text("Silnik systemowy", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemEngine = null, systemVoice = null)) }, verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = settings.systemEngine == null, onClick = { update(settings.copy(systemEngine = null, systemVoice = null)) })
        Text("Domyślny w systemie")
    }
    engines.forEach { e ->
        Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemEngine = e.name, systemVoice = null)) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = settings.systemEngine == e.name, onClick = { update(settings.copy(systemEngine = e.name, systemVoice = null)) })
            Text(e.label)
        }
    }
    Spacer(Modifier.height(8.dp))
    Text("Polskie głosy", style = MaterialTheme.typography.titleSmall)
    if (loaded && voices.isEmpty()) Text("Brak polskich głosów. Zainstaluj dane głosowe w Ustawieniach → Zamiana tekstu na mowę.")
    val male = voices.count { it.gender == "mężczyzna" }
    if (voices.isNotEmpty()) Text(if (male > 0) "Głosy męskie: $male" else "Silnik nie oznacza płci głosów — posłuchaj próbek.",
        style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemVoice = null)) }, verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = settings.systemVoice == null, onClick = { update(settings.copy(systemVoice = null)) })
        Text("Domyślny polski")
    }
    voices.forEach { v ->
        Row(Modifier.fillMaxWidth().clickable { update(settings.copy(systemVoice = v.name)) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = settings.systemVoice == v.name, onClick = { update(settings.copy(systemVoice = v.name)) })
            Text(v.label)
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
            Text(v.title)
            Text("${v.detail} · ${v.sizeBytes / 1_000_000} MB", style = MaterialTheme.typography.bodySmall)
            if (!installed) OutlinedButton(enabled = !busy, onClick = { manual = true }) { Text("Wskaż pliki") }
            if (progress != null) {
                LinearProgressIndicator(progress = { if (progress.total > 0) (progress.bytes.toFloat() / progress.total).coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth())
                Text(progress.stage, style = MaterialTheme.typography.labelSmall)
            }
        }
        when {
            installed -> {
                Icon(Icons.Default.CheckCircle, "Pobrany", tint = MaterialTheme.colorScheme.primary)
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Usuń") }
            }
            progress == null -> IconButton(onClick = onDownload, enabled = !busy) { Icon(Icons.Default.Download, "Pobierz") }
        }
    }
}
