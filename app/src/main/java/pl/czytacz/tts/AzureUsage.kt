package pl.czytacz.tts
import android.content.Context
import java.time.YearMonth
import java.time.ZoneOffset
import pl.malcerz.ebookaudioreader.UiLanguage.tr

/** Conservative local accounting: reserve before each request, including failed requests. */
object AzureUsage {
    private fun prefs(c:Context)=c.getSharedPreferences("azure_usage",Context.MODE_PRIVATE)
    private fun month()=YearMonth.now(ZoneOffset.UTC).toString()
    @Synchronized fun used(c:Context):Long {
        val p=prefs(c)
        return if(p.getString("month","")==month())p.getLong("chars",0).coerceAtLeast(0) else 0
    }
    @Synchronized fun reserve(c:Context,chars:Int,limit:Int){
        val n=used(c)+chars
        check(limit==0||n<=limit){tr("Osiągnięto lokalny limit znaków Azure. Wybierz lokalny TTS lub zmień limit.","Local Azure character limit reached. Choose local TTS or adjust the limit.")}
        check(prefs(c).edit().putString("month",month()).putLong("chars",n).commit())
    }
}
