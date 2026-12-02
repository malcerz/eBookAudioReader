package pl.czytacz
import android.app.Application
import pl.czytacz.tts.ModelManager
import pl.czytacz.tts.SpeechController
import pl.czytacz.tts.VoiceProfiles
class CzytaczApp : Application() {
    lateinit var models: ModelManager
        private set
    lateinit var speech: SpeechController
        private set
    lateinit var voices: VoiceProfiles
        private set
    override fun onCreate() {
        super.onCreate()
        pl.malcerz.ebookaudioreader.UiLanguage.initialize(this)
        models = ModelManager(this)
        speech = SpeechController(this, models)
        voices = VoiceProfiles(this)
    }
}
