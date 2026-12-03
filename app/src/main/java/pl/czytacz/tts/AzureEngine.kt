package pl.czytacz.tts

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import pl.malcerz.ebookaudioreader.UiLanguage.tr

/** Standard Azure Speech REST endpoint; reuses the bounded synthesis/playback queue. */
class AzureEngine(private val context:Context,private val settings:TtsSettings):NeuralEngine(){
    override val label="Azure Neural · "+settings.azureVoice.removePrefix("pl-PL-").removeSuffix("Neural")
    private var apiKey:String?=null
    private var region=""
    @Volatile private var connection:HttpsURLConnection?=null
    override suspend fun init(){
        apiKey=AzureCredentials.load(context)?:error(tr("Zapisz klucz API Azure w ustawieniach TTS.","Save the Azure API key in TTS settings."))
        region=AzureConfig.region(settings.azureRegion)
        require(settings.azureVoice in AzureConfig.voices)
    }
    override fun synthesize(text:String,isCancelled:()->Boolean):Synthesized? {
        if(isCancelled())return null
        val key=apiKey?:return null
        val data=AzureConfig.ssml(text,settings.azureVoice,speed,pitch).toByteArray(Charsets.UTF_8)
        val c=URL("https://$region.tts.speech.microsoft.com/cognitiveservices/v1").openConnection() as HttpsURLConnection
        connection=c
        try{
            if(isCancelled())return null
            c.instanceFollowRedirects=false
            c.connectTimeout=15000;c.readTimeout=25000
            c.requestMethod="POST";c.doOutput=true
            c.setRequestProperty("Ocp-Apim-Subscription-Key",key)
            c.setRequestProperty("Content-Type","application/ssml+xml")
            c.setRequestProperty("X-Microsoft-OutputFormat","raw-24khz-16bit-mono-pcm")
            c.setRequestProperty("User-Agent","eBookAudioReader")
            c.setFixedLengthStreamingMode(data.size)
            AzureUsage.reserve(context,text.codePointCount(0,text.length),settings.azureLimit)
            if(isCancelled())return null
            c.outputStream.use{it.write(data)}
            val code=c.responseCode
            if(code!=200)throw IOException(when(code){
                401,403->tr("Azure odrzuciło klucz lub region (HTTP $code).","Azure rejected the key or region (HTTP $code).")
                429->tr("Azure: limit lub zbyt wiele żądań (HTTP 429).","Azure: quota or rate limit (HTTP 429).")
                400->tr("Azure: niepoprawne żądanie (HTTP 400).","Azure: invalid request (HTTP 400).")
                else->"Azure HTTP $code"
            })
            val out=ByteArrayOutputStream()
            c.inputStream.use{input->
                val buf=ByteArray(16384)
                while(true){
                    if(isCancelled())return null
                    val n=input.read(buf);if(n<0)break
                    if(out.size()+n>16*1024*1024)throw IOException("Azure audio too large")
                    out.write(buf,0,n)
                }
            }
            if(isCancelled())return null
            val bytes=out.toByteArray()
            require(bytes.isNotEmpty()&&bytes.size%2==0){"Invalid Azure PCM"}
            val samples=FloatArray(bytes.size/2){i->((bytes[i*2].toInt() and 255) or (bytes[i*2+1].toInt() shl 8)).toShort()/32768f}
            return Synthesized(samples,24000)
        }catch(e:Exception){
            if(isCancelled())return null
            throw e
        }finally{connection=null;c.disconnect()}
    }
    override fun stop(){super.stop();val c=connection;if(c!=null)Thread{runCatching{c.disconnect()}}.start()}
    override fun releaseModel(){apiKey=null;connection?.disconnect()}
}
