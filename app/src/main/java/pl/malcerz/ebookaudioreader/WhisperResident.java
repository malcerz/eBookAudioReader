package pl.malcerz.ebookaudioreader;
import android.content.Context;
import android.net.Uri;
import com.whispercpp.java.whisper.WhisperContext;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native context owned exclusively by the serialized WhisperJobs worker. */
final class WhisperResident {
    private static WhisperContext context;
    private static String identity="";
    private static volatile String status="Nie wybrano modelu";
    private WhisperResident(){}
    static String status(){return status;}
    static void report(String value){status=value;}
    static String identity(Context c,Uri uri){return uri.toString()+":"+ModelCache.metadata(c,uri);}
    static WhisperContext acquire(Context c,Uri uri,AtomicBoolean stop,BookSync.Update update)throws Exception{
        if(stop.get())throw new InterruptedException("Anulowano");
        String key=identity(c,uri);
        if(context!=null&&identity.equals(key)){report("Model gotowy w RAM");return context;}
        close();
        try{
            report("Przygotowanie modelu…");update.report(status);
            File file=ModelCache.ensure(c,uri,stop,(percent,message)->{report(message);update.report(message);});
            if(stop.get())throw new InterruptedException("Anulowano");
            report("Wczytywanie modelu Whisper…");update.report(status);
            context=WhisperContext.create(file.getAbsolutePath());identity=key;
            report("Model gotowy w RAM");
            if(stop.get())throw new InterruptedException("Anulowano");
            return context;
        }catch(Exception|LinkageError e){
            if(context==null)report("Błąd modelu: "+e.getMessage());
            throw e;
        }
    }
    static void close(){
        if(context!=null){context.close();context=null;}
        identity="";report("Model niezaładowany");
    }
}
