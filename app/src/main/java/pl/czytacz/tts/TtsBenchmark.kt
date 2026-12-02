package pl.czytacz.tts
import pl.malcerz.ebookaudioreader.UiLanguage.tr

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CancellationException

data class BenchmarkResult(val label: String, val seconds: Double, val audioSeconds: Double,
                           val powerW: Double?, val energyMwh: Double?, val energyCounterMwh: Double?,
                           val cpuMs: Long, val tempStart: Double?, val tempEnd: Double?,
                           val runs: Int, val powerSamples: Int, val threads: Int = 0, val idlePowerW: Double? = null) {
    val realtime get() = audioSeconds / seconds
    val netEnergyMwh get() = energyMwh?.let { gross -> idlePowerW?.let { idle -> gross - idle*seconds/3.6 } }
    val netCycleMwh get() = netEnergyMwh?.div(runs)
    fun report(): String {
        fun n(x: Double?) = x?.let { String.format(Locale.US, "%.2f",it) } ?: "n/d"
        val energyPerMinute = energyMwh?.let { it * 60 / audioSeconds }
        return tr("$label · wątki: ","$label · threads: ")+(if (threads > 0) threads.toString() else "auto")+" · ET " + pl.malcerz.ebookaudioreader.BuildConfig.ET_VERSION +
            tr("\nSynteza: ","\nSynthesis: ") + n(seconds) + " s, audio: " + n(audioSeconds) + " s, " + n(audioSeconds/seconds) + "× realtime (" + runs + tr(" cykli)"," cycles)") +
            tr("\nŚrednia moc telefonu: ","\nAverage phone power: ") + n(powerW) + tr(" W; energia: "," W; energy: ") + n(energyMwh) + " mWh" +
            tr("\nEnergia/min audio: ","\nEnergy/audio min: ") + n(energyPerMinute) + tr(" mWh (próbki prądu: $powerSamples)"," mWh (current samples: $powerSamples)") +
            tr("\nMoc spoczynkowa: ","\nIdle power: ")+n(idlePowerW)+tr(" W; energia ponad spoczynek: "," W; net energy: ")+n(netEnergyMwh)+" mWh" +
            tr("\nEnergia/cykl: ","\nEnergy/cycle: ")+n(energyMwh?.div(runs))+tr(" mWh; ponad spoczynek/cykl: "," mWh; net/cycle: ")+n(netCycleMwh)+tr(" mWh; ponad spoczynek/min audio: "," mWh; net/audio min: ")+n(netEnergyMwh?.let{it*60/audioSeconds})+" mWh" +
            tr("\nLicznik energii baterii: ","\nBattery energy counter: ") + n(energyCounterMwh) + tr(" mWh; CPU procesu/procesów: "," mWh; process CPU time: ") + n(cpuMs/1000.0) + " s" +
            tr("\nTemperatura baterii: ","\nBattery temperature: ") + n(tempStart) + " → " + n(tempEnd) + " °C"
    }
}

internal object TtsBenchmark {
    private val texts = listOf(
        "Wczesnym rankiem miasto budziło się powoli. Nad dachami pojawiło się pierwsze światło.",
        "Przez otwarte okno wpadał chłodny wiatr, a w oddali słychać było śpiew ptaków.",
        "Podróżnik zatrzymał się na chwilę, spojrzał na mapę i ruszył dalej w stronę lasu."
    )
    private data class Battery(val voltage: Double?, val temp: Double?, val plugged: Boolean)
    private fun battery(c: Context): Battery {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val v = i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val t = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        return Battery(v.takeIf { it in 2000..6000 }?.div(1000.0), t.takeIf { it in -300..900 }?.div(10.0),
            (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1) != 0)
    }
    private fun energy(bm: BatteryManager): Long? = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER).takeIf { it > 0 }
    fun run(c: Context, label: String, threads: Int, cancelled: () -> Boolean,
            generate: (String, () -> Boolean) -> Synthesized?): BenchmarkResult {
        require(!battery(c).plugged) { tr("Odłącz ładowarkę przed benchmarkiem","Unplug the charger before benchmarking") }
        fun checkCancelled() { if (cancelled()) throw CancellationException() }
        fun render(text: String): Synthesized {
            checkCancelled()
            val a = generate(text,cancelled)
            checkCancelled()
            require(a != null && a.samples.isNotEmpty() && a.sampleRate > 0) { tr("Silnik nie wygenerował dźwięku","Engine did not generate audio") }
            return a
        }
        // Warm up outside the measured interval (model initialization is also excluded).
        render(texts.first())
        val bm = c.getSystemService(BatteryManager::class.java)
        // Idle baseline with initialized model, after warmup and a short settling interval.
        val settleUntil=SystemClock.elapsedRealtime()+3000
        while(SystemClock.elapsedRealtime()<settleUntil){checkCancelled();Thread.sleep(100)}
        val idleSamples=mutableListOf<Pair<Long,Double>>()
        val idleStart=SystemClock.elapsedRealtimeNanos()
        while(SystemClock.elapsedRealtimeNanos()-idleStart<10_000_000_000L){
            checkCancelled()
            val bat=battery(c)
            require(!bat.plugged){tr("Odłącz ładowarkę","Unplug charger")}
            val ua=bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            if(ua in -20_000_000L..-1L&&bat.voltage!=null)
                idleSamples.add(SystemClock.elapsedRealtimeNanos() to (-ua/1_000_000.0*bat.voltage))
            Thread.sleep(500)
        }
        val idleCoverage=if(idleSamples.size>=2)(idleSamples.last().first-idleSamples.first().first)/1e9 else 0.0
        val idleWatts=if(idleSamples.size>=3&&idleCoverage>=7.5&&idleSamples.zipWithNext().all{(a,b)->b.first-a.first<=2_000_000_000L})
            idleSamples.zipWithNext().sumOf{(a,b)->(a.second+b.second)*0.5*(b.first-a.first)/1e9}/idleCoverage else null
        val startBat = battery(c)
        require(!startBat.plugged) { tr("Odłącz ładowarkę","Unplug charger") }
        val e0 = energy(bm)
        val stop = AtomicBoolean(false)
        val samples = mutableListOf<Pair<Long,Double>>()
        var connected = false
        val sampler = Thread {
            while (!stop.get()) {
                val b = battery(c)
                if (b.plugged) connected = true
                val ua = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                if (!b.plugged && ua in -20_000_000L..-1L && b.voltage != null) {
                    samples.add(SystemClock.elapsedRealtimeNanos() to (-ua/1_000_000.0*b.voltage))
                }
                try { Thread.sleep(500) } catch (_: InterruptedException) { break }
            }
        }
        var audioSeconds = 0.0
        var workerCpu = 0L
        var runs = 0
        val start = SystemClock.elapsedRealtimeNanos()
        val cpu0 = Process.getElapsedCpuTime()
        sampler.start()
        val end: Long
        val cpuEnd: Long
        try {
            // Fixed corpus; repeat complete cycles for >=45 s, at most 30 cycles.
            do {
                for (text in texts) {
                    val a = render(text)
                    audioSeconds += a.samples.size.toDouble()/a.sampleRate
                    workerCpu += a.workerCpuMs
                }
                runs++
            } while (runs < 30 && (SystemClock.elapsedRealtimeNanos()-start) < 45_000_000_000L)
            end = SystemClock.elapsedRealtimeNanos()
            cpuEnd = Process.getElapsedCpuTime()
        } finally {
            stop.set(true)
            sampler.interrupt()
            sampler.join()
        }
        val last = battery(c)
        require(!connected && !last.plugged) { tr("Podczas benchmarku podłączono ładowarkę","Charger connected during benchmark") }
        val duration = (end-start)/1e9
        val s = samples.filter { it.first in start..end }
        val coverage = if (s.size >= 2) (s.last().first-s.first().first)/1e9 else 0.0
        val watts = if (s.size >= 3 && coverage >= duration*0.75 && s.zipWithNext().all { (a,b) -> b.first-a.first <= 2_000_000_000L }) {
            s.zipWithNext().sumOf { (a,b) -> (a.second+b.second)*0.5*(b.first-a.first)/1e9 }/coverage
        } else null
        val e1 = energy(bm)
        val counter = if (e0 != null && e1 != null && e0 > e1) (e0-e1)/1_000_000.0 else null
        return BenchmarkResult(label,duration,audioSeconds,watts,watts?.let { it*duration/3.6 },counter,
            cpuEnd-cpu0+workerCpu,startBat.temp,last.temp,runs,s.size,threads,idleWatts)
    }
}
