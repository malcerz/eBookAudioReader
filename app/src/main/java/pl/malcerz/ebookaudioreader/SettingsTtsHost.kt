package pl.malcerz.ebookaudioreader
import android.content.Context
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.material3.*
import androidx.compose.foundation.isSystemInDarkTheme
import pl.czytacz.CzytaczApp
import pl.czytacz.ui.VoiceSettingsScreen
object SettingsTtsHost {
    @JvmStatic fun create(context: Context, back: Runnable): ComposeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        setContent {
            val dark=isSystemInDarkTheme()
            val colors=if(android.os.Build.VERSION.SDK_INT>=31) {
                if(dark)dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else if(dark)darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme=colors) { VoiceSettingsScreen(context.applicationContext as CzytaczApp, embedded=true) { back.run() } }
        }
    }
    @JvmStatic fun close(context:Context) {
        val speech=(context.applicationContext as CzytaczApp).speech
        speech.cancelBenchmark();speech.stop()
    }
}
