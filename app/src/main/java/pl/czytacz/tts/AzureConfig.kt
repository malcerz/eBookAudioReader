package pl.czytacz.tts
import java.util.Locale
import kotlin.math.roundToInt

object AzureConfig {
    val voices=listOf("pl-PL-MarekNeural","pl-PL-ZofiaNeural","pl-PL-AgnieszkaNeural")
    fun region(value:String):String=value.trim().lowercase(Locale.ROOT).also {
        require(it.matches(Regex("[a-z][a-z0-9]{1,39}"))){"Invalid Azure region"}
    }
    fun escape(text:String):String=buildString{
        text.codePoints().forEach { cp ->
            when(cp){
                38->append("&amp;");60->append("&lt;");62->append("&gt;");34->append("&quot;");39->append("&apos;")
                else->if(cp==9||cp==10||cp==13||cp in 32..0xd7ff||cp in 0xe000..0xfffd||cp in 0x10000..0x10ffff)appendCodePoint(cp)
            }
        }
    }
    fun ssml(text:String,voice:String,speed:Float,pitch:Float):String{
        require(voice in voices)
        val rate=((speed.coerceIn(.5f,2.5f)-1f)*100).roundToInt()
        val p=((pitch.coerceIn(.5f,2f)-1f)*100).roundToInt()
        return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='pl-PL'><voice name='$voice'><prosody rate='$rate%' pitch='$p%'>"+escape(text)+"</prosody></voice></speak>"
    }
}
