package pl.malcerz.ebookaudioreader;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;
import android.content.Context;
import android.net.Uri;
import com.whispercpp.java.whisper.WhisperContext;
import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native context owned exclusively by the serialized WhisperJobs worker. */
final class WhisperResident {
    private static WhisperContext context;
    private static String identity="";
    private static volatile String status=tr("Nie wybrano modelu","No model selected");
    private WhisperResident(){}
    static String status(){return status;}
    static void report(String value){status=value;}
    static String identity(Context c,Uri uri){return uri.toString()+":"+ModelCache.metadata(c,uri);}
    static WhisperContext acquire(Context c,Uri uri,AtomicBoolean stop,BookSync.Update update)throws Exception{
        if(stop.get())throw new InterruptedException(tr("Anulowano","Cancelled"));
        String key=identity(c,uri);
        if(context!=null&&identity.equals(key)){report(tr("Model gotowy w RAM","Model ready in RAM"));return context;}
        close();
        try{
            report(tr("Przygotowanie modelu…","Preparing model…"));update.report(status);
            File file=ModelCache.ensure(c,uri,stop,(percent,message)->{report(message);update.report(message);});
            if(stop.get())throw new InterruptedException(tr("Anulowano","Cancelled"));
            report(tr("Wczytywanie modelu Whisper…","Loading Whisper model…"));update.report(status);
            context=WhisperContext.create(file.getAbsolutePath());identity=key;
            report(tr("Model gotowy w RAM","Model ready in RAM"));
            if(stop.get())throw new InterruptedException(tr("Anulowano","Cancelled"));
            return context;
        }catch(Exception|LinkageError e){
            if(context==null)report(tr("Błąd modelu: ","Model error: ")+e.getMessage());
            throw e;
        }
    }
    static void close(){
        if(context!=null){context.close();context=null;}
        identity="";report(tr("Model niezaładowany","Model not loaded"));
    }
}
