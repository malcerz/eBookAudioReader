package pl.czytacz.tts

import android.content.Context

data class TtsSettings(
    val engine: EngineType = EngineType.SYSTEM,
    val systemEngine: String? = null,
    val systemVoice: String? = null,
    val piperModel: String = "piper-darkman-medium-int8",
    val supertonicSpeaker: Int = 0,
    val supertonicSteps: Int = 5,
    val reverbModel: String = "reverb-xnnpack-int8a8",
    val reverbVoice: String? = null,
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val piperThreads: Int = 4,
    val supertonicThreads: Int = 4,
    val reverbThreads: Int = 0,
    val azureRegion: String = "westeurope",
    val azureVoice: String = "pl-PL-MarekNeural",
    val azureLimit: Int = 500000,
) {
    companion object {
        private const val PREFS = "tts_settings"
        fun load(c: Context): TtsSettings {
            val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val d = TtsSettings()
            return TtsSettings(
                engine = EngineType.entries.firstOrNull { it.name == p.getString("engine", null) } ?: d.engine,
                systemEngine = p.getString("systemEngine", null),
                systemVoice = p.getString("systemVoice", null),
                piperModel = p.getString("piperModel", d.piperModel)!!,
                supertonicSpeaker = p.getInt("supertonicSpeaker", d.supertonicSpeaker),
                supertonicSteps = p.getInt("supertonicSteps", d.supertonicSteps),
                reverbModel = p.getString("reverbModel",d.reverbModel)?.takeIf{ModelCatalog.reverb.any{v->v.id==it}} ?: d.reverbModel,
                reverbVoice = p.getString("reverbVoice", null),
                speed = p.getFloat("speed", d.speed),
                pitch = p.getFloat("pitch", d.pitch),
                piperThreads = p.getInt("piperThreads",4).coerceIn(1,8),
                supertonicThreads = p.getInt("supertonicThreads",4).coerceIn(1,8),
                reverbThreads = p.getInt("reverbThreads",0).coerceIn(0,8),
                azureRegion = p.getString("azureRegion",d.azureRegion) ?: d.azureRegion,
                azureVoice = p.getString("azureVoice",d.azureVoice)?.takeIf{it in AzureConfig.voices} ?: d.azureVoice,
                azureLimit = p.getInt("azureLimit",500000).coerceIn(0,100000000),
            )
        }
    }

    fun save(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("engine", engine.name)
            .putString("systemEngine", systemEngine)
            .putString("systemVoice", systemVoice)
            .putString("piperModel", piperModel)
            .putInt("supertonicSpeaker", supertonicSpeaker)
            .putInt("supertonicSteps", supertonicSteps)
            .putString("reverbModel", reverbModel)
            .putString("reverbVoice", reverbVoice)
            .putFloat("speed", speed)
            .putFloat("pitch", pitch)
            .putInt("piperThreads",piperThreads)
            .putInt("supertonicThreads",supertonicThreads)
            .putInt("reverbThreads",reverbThreads)
            .putString("azureRegion",azureRegion)
            .putString("azureVoice",azureVoice)
            .putInt("azureLimit",azureLimit)
            .apply()
    }

    fun isVulkan(): Boolean = engine==EngineType.REVERB && reverbModel=="reverb-vulkan-int4"
    fun threads(): Int = when(engine) { EngineType.PIPER -> piperThreads; EngineType.SUPERTONIC -> supertonicThreads; EngineType.REVERB -> if(isVulkan()) 0 else reverbThreads; else -> 0 }
    fun withThreads(n:Int): TtsSettings = when(engine) { EngineType.PIPER -> copy(piperThreads=n); EngineType.SUPERTONIC -> copy(supertonicThreads=n); EngineType.REVERB -> copy(reverbThreads=n); else -> this }

    /** Identifies the loaded voice, so a change of settings reloads the engine. */
    fun engineKey(): String = when (engine) {
        EngineType.AZURE -> "azure:$azureRegion:$azureVoice:$azureLimit"
        EngineType.SYSTEM -> "system:$systemEngine:$systemVoice"
        EngineType.PIPER -> "piper:$piperModel:$piperThreads"
        EngineType.SUPERTONIC -> "supertonic:$supertonicSpeaker:$supertonicSteps:$supertonicThreads"
        EngineType.REVERB -> "reverb:$reverbModel:$reverbVoice:$reverbThreads"
    }
}
