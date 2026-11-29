package pl.malcerz.ebookaudioreader;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.whispercpp.java.whisper.WhisperLib;
final class WhisperJobs {
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static AtomicBoolean active;
    static void submit(AtomicBoolean stop,Runnable job){
        worker.execute(()->{
            synchronized(WhisperJobs.class){active=stop;}
            try{if(!stop.get())job.run();}
            finally{synchronized(WhisperJobs.class){active=null;}}
        });
    }
    static synchronized void cancel(AtomicBoolean stop){
        stop.set(true);
        if(active==stop)try{WhisperLib.setAbortRequested(true);}catch(Throwable ignored){}
    }
}
