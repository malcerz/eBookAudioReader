package pl.malcerz.ebookaudioreader;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.whispercpp.java.whisper.WhisperLib;
final class WhisperJobs {
    private static final ExecutorService worker=Executors.newSingleThreadExecutor();
    private static AtomicBoolean active,preload;
    private static String requested=null;
    static void submit(AtomicBoolean stop,Runnable job){
        worker.execute(()->{
            synchronized(WhisperJobs.class){active=stop;try{WhisperLib.setAbortRequested(stop.get());}catch(Throwable ignored){}}
            try{job.run();}
            finally{synchronized(WhisperJobs.class){active=null;}}
        });
    }
    static synchronized void preload(android.content.Context context){
        android.content.Context app=context.getApplicationContext();
        String selected=app.getSharedPreferences("whisper",android.content.Context.MODE_PRIVATE).getString("model_uri","");
        if(selected.equals(requested)&&!WhisperResident.status().startsWith("Błąd"))return;
        if(preload!=null)cancel(preload);
        requested=selected;
        AtomicBoolean token=new AtomicBoolean();preload=token;
        WhisperResident.report(selected.isEmpty()?"Nie wybrano modelu":"Ładowanie modelu w tle…");
        submit(token,()->{
            if(token.get())return;
            try{
                if(selected.isEmpty()){WhisperResident.close();WhisperResident.report("Nie wybrano modelu");}
                else WhisperResident.acquire(app,android.net.Uri.parse(selected),token,message->{});
            }catch(Throwable e){if(!token.get())WhisperResident.report("Błąd modelu: "+e.getMessage());}
        });
    }
    static synchronized void shutdownModel(){
        requested=null;
        if(preload!=null)cancel(preload);
        worker.execute(WhisperResident::close);
    }
    static synchronized void cancel(AtomicBoolean stop){
        stop.set(true);
        if(active==stop)try{WhisperLib.setAbortRequested(true);}catch(Throwable ignored){}
    }
}
