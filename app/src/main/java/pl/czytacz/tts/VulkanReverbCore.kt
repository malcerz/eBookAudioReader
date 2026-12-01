package pl.czytacz.tts
import android.content.Context
import java.io.File
import org.json.JSONObject
import pl.reverb.npu.nativebridge.ReverbNative
import pl.reverb.npu.engine.ReverbTextUtils as U
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/** Uses the native sampler and Vulkan codec from the pinned Reverb app.
 * Worker process only: no CPU ExecuTorch module is opened here. */
internal class VulkanReverbCore(
    private val context:Context, private val dir:File, private val voice:File?, private val stage:(String)->Unit
) {
    var speed=1f
    private lateinit var codes:LongArray
    private lateinit var transcript:String
    private var pace=0
    private var maxPrompt=512
    private var maxTarget=1024
    private var initialized=false
    fun init(){
        stage("Vulkan: inicjalizacja natywnego backendu")
        ReverbNative.ensureInitialized(context)
        initialized=true
        ReverbNative.nativeLoadTokenizer(File(dir,"tokenizer.json").absolutePath)
        stage("Vulkan: ładowanie INT4 i kodeka FP16")
        val info=JSONObject(ReverbNative.nativeLoadPipeline(File(dir,"reverb_vulkan_int4.pte").absolutePath,
            File(dir,"codec_decoder_vulkan_fp16.pte").absolutePath,""))
        require(!info.getBoolean("isQnnBucketed")&&info.getString("backboneBackend").contains("Vulkan")&&info.getString("codecBackend").contains("Vulkan")){"Model nie korzysta z Vulkan"}
        maxPrompt=info.getInt("maxPromptTokens");maxTarget=info.getInt("maxTargetFrames")
        val ref=JSONObject((voice?:File(dir,"pl_male_standard.json")).readText())
        val array=ref.getJSONArray("codes")
        val raw=LongArray(array.length()){array.getLong(it)}
        require(raw.isNotEmpty()&&raw.size%8==0&&raw.all{it in 0L..1023L}){"Nieprawidłowy głos Reverb"}
        val frames=raw.size/8
        val kept=min(frames,info.getInt("maxReferenceFrames"))
        require(kept>0)
        codes=LongArray(8*kept){i->raw[(i/kept)*frames+i%kept]}
        transcript=ref.getString("transcript");require(transcript.isNotBlank())
        pace=ref.optInt("speech_frames",kept).coerceIn(1,kept)
        stage("Vulkan: "+info.getString("backboneBackend")+" / "+info.getString("codecBackend"))
    }
    fun synthesize(text:String,cancelled:()->Boolean):Synthesized?{
        if(cancelled()||text.isBlank())return null
        val normalized=ReverbNative.nativeVerbalize(text.trim(),"pl")
        fun prompt(s:String)=ReverbNative.nativeEncodePrompt(U.buildPrompt("pl",transcript,s))
        fun frames(s:String)=U.estimateTargetFrames(s,transcript,pace)/speed
        val chunks=U.partitionReverbText(normalized,min(20.0,maxTarget.toDouble()/U.REVERB_FRAME_RATE),
            {frames(it)/U.REVERB_FRAME_RATE},{prompt(it).size<=maxPrompt})
        val parts=ArrayList<FloatArray>()
        val seed=Random.nextInt()
        for((i,chunk) in chunks.withIndex()){
            if(cancelled())return null
            stage("Vulkan: synteza "+(i+1)+"/"+chunks.size)
            val ids=prompt(chunk);require(ids.size<=maxPrompt){"Zbyt długi prompt Vulkan"}
            val audio=ReverbNative.nativeSynthesizeChunk(ids,codes,U.roundHalfEven(frames(chunk)).coerceIn(10,maxTarget),6,.25f,seed+i)
            val trimmed=U.trimSilence(audio,max(0,audio.size-4800),U.REVERB_SAMPLE_RATE,-50.0,.1)
            parts.add(trimmed.copyOf(trimmed.size+(U.pauseAfterSec(chunk)*U.REVERB_SAMPLE_RATE).roundToInt()))
        }
        val count=parts.sumOf{it.size};require(count in 1..(24000*60)){"Nieprawidłowa długość audio Vulkan"}
        val merged=FloatArray(count);var offset=0
        for(part in parts){part.copyInto(merged,offset);offset+=part.size}
        return Synthesized(merged,24000)
    }
    fun close(){if(initialized){ReverbNative.nativeClose();initialized=false}}
}
