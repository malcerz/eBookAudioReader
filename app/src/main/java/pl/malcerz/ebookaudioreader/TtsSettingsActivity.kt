package pl.malcerz.ebookaudioreader
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.material3.Surface
import pl.czytacz.CzytaczApp
import pl.czytacz.ui.VoiceSettingsScreen
class TtsSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CzytaczApp
        setContent {
            val dark=isSystemInDarkTheme()
            val context=LocalContext.current
            val colors=if(android.os.Build.VERSION.SDK_INT>=31) {
                if(dark)dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else if(dark)darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme=colors) {
                Surface(Modifier.fillMaxSize()) { VoiceSettingsScreen(app) { app.speech.stop(); finish() } }
            }
        }
    }
    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) {
            (application as CzytaczApp).speech.cancelBenchmark()
            (application as CzytaczApp).speech.stop()
        }
        super.onDestroy()
    }
}
