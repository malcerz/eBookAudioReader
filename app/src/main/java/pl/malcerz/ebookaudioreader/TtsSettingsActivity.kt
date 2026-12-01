package pl.malcerz.ebookaudioreader
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import pl.czytacz.CzytaczApp
import pl.czytacz.ui.VoiceSettingsScreen
class TtsSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CzytaczApp
        setContent { MaterialTheme { VoiceSettingsScreen(app) { app.speech.stop(); finish() } } }
    }
    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) {
            (application as CzytaczApp).speech.cancelBenchmark()
            (application as CzytaczApp).speech.stop()
        }
        super.onDestroy()
    }
}
