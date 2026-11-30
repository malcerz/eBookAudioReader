package pl.czytacz.tts

internal fun Throwable.ttsDiagnostic(): String {
    android.util.Log.e("Czytacz", "TTS failure", this)
    return stackTraceToString().take(12000)
}
