package pl.malcerz.ebookaudioreader;
import android.app.job.*;
import android.os.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class UpdateJobService extends JobService {
    private final java.util.Map<JobParameters,AtomicBoolean> active=new java.util.HashMap<>();
    @Override public boolean onStartJob(JobParameters params){
        if(!GitHubAutoUpdater.running.compareAndSet(false,true)){jobFinished(params,true);return false;}
        AtomicBoolean stop=new AtomicBoolean();active.put(params,stop);
        String mode=params.getExtras().getString("mode",GitHubAutoUpdater.AUTO);
        new Thread(()->{
            boolean retry=false;
            try{GitHubAutoUpdater.run(getApplicationContext(),mode,stop);}
            catch(Exception e){
                if(!stop.get()){
                    GitHubAutoUpdater.status(this,UiLanguage.tr("Błąd aktualizacji: ","Update error: ")+e.getMessage());
                    retry=params.getJobId()==GitHubAutoUpdater.NOW&&GitHubAutoUpdater.AUTO.equals(mode)&&e instanceof java.io.IOException;
                }
            }finally{
                GitHubAutoUpdater.running.set(false);boolean reschedule=retry;
                new Handler(Looper.getMainLooper()).post(()->{if(active.remove(params)!=null)jobFinished(params,reschedule);});
            }
        },"github-update").start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){
        AtomicBoolean stop=active.remove(params);if(stop!=null)stop.set(true);
        return true;
    }
}
