package pl.reverb.npu.nativebridge
import android.content.Context
object ReverbNative {
    private var initialized=false
    @Synchronized fun ensureInitialized(context:Context) {
        if(initialized)return
        val dir=context.applicationInfo.nativeLibraryDir
        System.loadLibrary("fbjni")
        System.loadLibrary("reverb_preloader")
        nativePreloadGlobal(dir)
        System.loadLibrary("executorch_vulkan_runtime")
        System.loadLibrary("reverb_jni")
        nativeInitBackends(dir)
        initialized=true
    }
    private external fun nativePreloadGlobal(nativeLibDir:String)
    private external fun nativeInitBackends(nativeLibDir:String)
    external fun nativeVerbalize(text:String,language:String):String
    external fun nativeLoadTokenizer(tokenizerPath:String)
    external fun nativeEncodePrompt(prompt:String):IntArray
    external fun nativeLoadPipeline(backbonePath:String,decoderPath:String,encoderPath:String):String
    external fun nativeSynthesizeChunk(promptIds:IntArray,refCodes:LongArray,targetFrames:Int,steps:Int,remaskRatio:Float,seed:Int):FloatArray
    external fun nativeGetLastPerfSummary():String
    external fun nativeClose()
}
