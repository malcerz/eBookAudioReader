package pl.malcerz.ebookaudioreader;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.net.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;

/** Reusable update engine; all APKs must be newer and signed by the installed app's signer. */
public final class GitHubAutoUpdater {
    static final int PERIODIC=8101, NOW=8102, NOTICE=8103, CONFIRM_NOTICE=8104;
    static final String CHANNEL="app_updates";
    static final String CHECK="check", DOWNLOAD="download", INSTALL="install", AUTO="auto";
    private static final long HOUR=3600000L;
    static final AtomicBoolean running=new AtomicBoolean();
    private static volatile Intent confirmation;
    private static volatile int confirmationSession=-1;
    private GitHubAutoUpdater(){}
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("github_updater",0);}
    static boolean enabled(Context c,String key){
        return prefs(c).getBoolean(key,!key.equals("install"));
    }
    static void status(Context c,String s){prefs(c).edit().putString("status",s).apply();}
    static String status(Context c){return prefs(c).getString("status",tr("Nie sprawdzano aktualizacji","Updates not checked yet"));}
    static void configure(Context c){
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(!enabled(c,"check")){js.cancel(PERIODIC);return;}
        if(js.getPendingJob(PERIODIC)==null)js.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,UpdateJobService.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(HOUR).setPersisted(true).build());
    }
    static void startup(Context c){
        configure(c);
        long now=System.currentTimeMillis(),last=prefs(c).getLong("lastAttempt",0);
        if(enabled(c,"check")&&(now-last>=300000L||now<last))enqueue(c,AUTO);
    }
    static void enqueue(Context c,String mode){
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(running.get()){if(!AUTO.equals(mode))status(c,tr("Sprawdzanie lub pobieranie już trwa","An update check or download is already running"));return;}
        if(AUTO.equals(mode)&&js.getPendingJob(NOW)!=null)return;
        PersistableBundle extras=new PersistableBundle();extras.putString("mode",mode);
        int result=js.schedule(new JobInfo.Builder(NOW,new ComponentName(c,UpdateJobService.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setExtras(extras).build());
        if(result==JobScheduler.RESULT_SUCCESS)status(c,tr("Oczekiwanie na połączenie…","Waiting for network…"));
        else status(c,tr("Nie udało się zaplanować aktualizacji","Could not schedule update"));
    }
    private static void cancelled(AtomicBoolean stop)throws InterruptedIOException{
        if(stop.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");
    }
    private static HttpsURLConnection connect(String url,AtomicBoolean stop)throws Exception{
        URI uri=new URI(url);
        for(int i=0;i<8;i++){
            cancelled(stop);
            if(!UpdateManifest.trusted(uri))throw new IOException("Untrusted update host");
            HttpsURLConnection con=(HttpsURLConnection)uri.toURL().openConnection();
            con.setInstanceFollowRedirects(false);con.setConnectTimeout(20000);con.setReadTimeout(20000);
            con.setRequestProperty("User-Agent","eBookAudioReader-Updater");con.setUseCaches(false);
            int code=con.getResponseCode();
            if(code>=300&&code<400){String loc=con.getHeaderField("Location");con.disconnect();if(loc==null)throw new IOException("Missing redirect");uri=uri.resolve(loc);continue;}
            if(code!=200){con.disconnect();throw new IOException("HTTP "+code);}
            return con;
        }
        throw new IOException("Too many redirects");
    }
    private static UpdateManifest fetch(Context c,AtomicBoolean stop)throws Exception{
        HttpsURLConnection con=connect(UpdateManifest.LATEST,stop);
        try(InputStream in=con.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;
            while((n=in.read(buf))!=-1){cancelled(stop);if(out.size()+n>65536)throw new IOException("Manifest too large");out.write(buf,0,n);}
            return new UpdateManifest(out.toString(StandardCharsets.UTF_8.name()),c.getPackageName());
        }finally{con.disconnect();}
    }
    private static boolean wifi(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities cap=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return cap!=null&&cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }
    private static String hex(byte[] bytes){
        StringBuilder b=new StringBuilder();for(byte x:bytes)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();
    }
    private static String hash(File file,AtomicBoolean stop)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){cancelled(stop);md.update(b,0,n);}}
        return hex(md.digest());
    }
    private static File apk(Context c,UpdateManifest m,boolean download,AtomicBoolean stop)throws Exception{
        File dir=new File(c.getFilesDir(),"app-update");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create update directory");
        File f=new File(dir,"update-"+m.code+".apk");
        if(f.isFile()){
            if(f.length()==m.size&&hash(f,stop).equals(m.sha256))return f;
            if(!f.delete())throw new IOException("Cannot remove invalid APK");
        }
        if(!download)return null;
        if(enabled(c,"wifi")&&!wifi(c)){status(c,tr("Nowa wersja "+m.name+" – oczekiwanie na Wi-Fi","New version "+m.name+" – waiting for Wi-Fi"));return null;}
        File[] old=dir.listFiles();if(old!=null)for(File x:old)if(!x.equals(f))x.delete();
        File tmp=new File(dir,"download.tmp");long total=0,last=0;
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        HttpsURLConnection con=connect(m.url,stop);
        try{
            try(InputStream in=con.getInputStream();FileOutputStream out=new FileOutputStream(tmp)){
                byte[] b=new byte[65536];int n;
                while((n=in.read(b))!=-1){
                    cancelled(stop);
                    if(enabled(c,"wifi")&&!wifi(c))throw new IOException(tr("Przerwano pobieranie: brak Wi-Fi","Download paused: Wi-Fi unavailable"));
                    total+=n;if(total>m.size)throw new IOException("APK size mismatch");
                    md.update(b,0,n);out.write(b,0,n);
                    long now=SystemClock.elapsedRealtime();
                    if(now-last>750){last=now;status(c,tr("Pobieranie aktualizacji ","Downloading update ")+(100*total/m.size)+"%");}
                }
                out.getFD().sync();
            }
            if(total!=m.size||!hex(md.digest()).equals(m.sha256))throw new IOException("APK SHA-256 or size mismatch");
            if(!tmp.renameTo(f))throw new IOException("Cannot finalize APK");
            return f;
        }finally{con.disconnect();tmp.delete();}
    }
    private static Set<String> signers(PackageInfo p)throws Exception{
        if(p.signingInfo==null)throw new IOException("Missing signing information");
        Set<String> s=new HashSet<>();
        for(Signature cert:p.signingInfo.getApkContentsSigners())s.add(hex(MessageDigest.getInstance("SHA-256").digest(cert.toByteArray())));
        return s;
    }
    private static void verify(Context c,File f,UpdateManifest m)throws Exception{
        PackageManager pm=c.getPackageManager();
        PackageInfo installed=pm.getPackageInfo(c.getPackageName(),PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo incoming=pm.getPackageArchiveInfo(f.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
        if(incoming==null||!c.getPackageName().equals(incoming.packageName)||incoming.getLongVersionCode()!=m.code
            ||incoming.getLongVersionCode()<=installed.getLongVersionCode()||!m.name.equals(incoming.versionName)
            ||!signers(installed).equals(signers(incoming)))throw new SecurityException("APK identity, version or signer mismatch");
    }
    private static <T> T main(Callable<T> call)throws Exception{
        FutureTask<T> task=new FutureTask<>(call);new Handler(Looper.getMainLooper()).post(task);
        try{return task.get(15,TimeUnit.SECONDS);}catch(Exception e){task.cancel(false);throw e;}
    }
    private static boolean safe(Context c,boolean manual)throws Exception{
        return main(()->MainActivity.updateAllowed(c,manual,enabled(c,"idle")));
    }
    private static void install(Context c,File file,UpdateManifest m,boolean manual,AtomicBoolean stop)throws Exception{
        if(!c.getPackageManager().canRequestPackageInstalls()){
            status(c,tr("APK gotowe. Zezwól na instalowanie aplikacji z tego źródła.","APK ready. Allow installation from this source."));
            notifyReady(c,m.name);return;
        }
        if(!safe(c,manual)){
            status(c,tr("APK gotowe – instalacja odłożona do zakończenia pracy aplikacji","APK ready – installation deferred until the app is idle"));
            notifyReady(c,m.name);return;
        }
        PackageInstaller pi=c.getPackageManager().getPackageInstaller();
        // Keep at most one installer session. A pending confirmation can be reopened
        // from the notification, or explicitly retried from settings.
        int pending=prefs(c).getInt("session",-1);
        if(pending>=0&&pi.getSessionInfo(pending)!=null){
            if(!manual){status(c,tr("Instalacja oczekuje na potwierdzenie systemu","Installation is awaiting system confirmation"));return;}
            if(confirmation!=null&&confirmationSession==pending){
                main(()->{MainActivity.openUpdateConfirmation(confirmation);return null;});return;
            }
            try{pi.abandonSession(pending);}catch(Exception ignored){}
        }
        PackageInstaller.SessionParams sp=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());sp.setSize(file.length());
        if(Build.VERSION.SDK_INT>=31)sp.setRequireUserAction(enabled(c,"install")?PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED:PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id=pi.createSession(sp);boolean committed=false;
        try(PackageInstaller.Session session=pi.openSession(id)){
            try(InputStream in=new FileInputStream(file);OutputStream out=session.openWrite("base.apk",0,file.length())){
                byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){cancelled(stop);out.write(buf,0,n);}session.fsync(out);
            }
            Intent callback=new Intent(c,UpdateResultReceiver.class).setAction("pl.malcerz.ebookaudioreader.UPDATE_RESULT").putExtra("update_session",id);
            int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
            PendingIntent piResult=PendingIntent.getBroadcast(c,id,callback,flags);
            committed=main(()->{
                if(stop.get()||(!manual&&(!enabled(c,"check")||!enabled(c,"install")))||!MainActivity.updateAllowed(c,manual,enabled(c,"idle")))return false;
                prefs(c).edit().putInt("session",id).putLong("pendingVersion",m.code).commit();
                status(c,tr("Instalowanie aktualizacji…","Installing update…"));
                session.commit(piResult.getIntentSender());return true;
            });
            if(!committed){status(c,tr("Instalacja odłożona – aplikacja jest zajęta","Installation deferred – app is busy"));notifyReady(c,m.name);}
        }finally{if(!committed){try{pi.abandonSession(id);}catch(Exception ignored){}}}
    }
    static void run(Context c,String mode,AtomicBoolean stop)throws Exception{
        boolean automatic=AUTO.equals(mode);
        if(automatic&&!enabled(c,"check"))return;
        prefs(c).edit().putLong("lastAttempt",System.currentTimeMillis()).apply();
        status(c,tr("Sprawdzanie aktualizacji…","Checking for updates…"));
        UpdateManifest m=fetch(c,stop);
        long installed=c.getPackageManager().getPackageInfo(c.getPackageName(),0).getLongVersionCode();
        prefs(c).edit().putLong("lastCheck",System.currentTimeMillis()).putLong("available",m.code).putString("availableName",m.name).apply();
        if(m.code<=installed){
            status(c,tr("Masz najnowszą wersję","You have the latest version"));
            prefs(c).edit().remove("session").remove("pendingVersion").apply();
            c.getSystemService(NotificationManager.class).cancel(NOTICE);return;
        }
        if(automatic&&!enabled(c,"check"))return;
        boolean wantsDownload=DOWNLOAD.equals(mode)||INSTALL.equals(mode)||(automatic&&enabled(c,"download"));
        File f=apk(c,m,wantsDownload,stop);
        if(f==null){
            if(!wantsDownload||!enabled(c,"wifi")||wifi(c))status(c,tr("Dostępna wersja ","Available version ")+m.name+" ("+m.code+")");
            notifyReady(c,m.name);return;
        }
        verify(c,f,m);
        status(c,tr("Pobrano i zweryfikowano wersję ","Downloaded and verified version ")+m.name);
        if(INSTALL.equals(mode)||(automatic&&enabled(c,"install")))install(c,f,m,INSTALL.equals(mode),stop);
        else notifyReady(c,m.name);
    }
    private static Notification.Builder notification(Context c){
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,tr("Aktualizacje aplikacji","App updates"),NotificationManager.IMPORTANCE_DEFAULT));
        return new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done).setAutoCancel(true).setOnlyAlertOnce(true);
    }
    private static void notifyReady(Context c,String name){
        if(prefs(c).getLong("notified",-1)==prefs(c).getLong("available",0))return;
        try{
            Intent i=new Intent(c,MainActivity.class).setAction("pl.malcerz.ebookaudioreader.OPEN_UPDATES").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent open=PendingIntent.getActivity(c,NOTICE,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            c.getSystemService(NotificationManager.class).notify(NOTICE,notification(c).setContentTitle(tr("Dostępna aktualizacja Czytacza","Reader update available")).setContentText(name+" · "+tr("Otwórz ustawienia aktualizacji","Open update settings")).setContentIntent(open).build());
            prefs(c).edit().putLong("notified",prefs(c).getLong("available",0)).apply();
        }catch(Exception ignored){}
    }
    static void result(Context c,Intent intent){
        int session=intent.getIntExtra("update_session",-1);
        if(session<0||session!=prefs(c).getInt("session",-2))return;
        int code=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
        if(code==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent action=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(Intent.EXTRA_INTENT,Intent.class):intent.getParcelableExtra(Intent.EXTRA_INTENT);
            status(c,tr("Android wymaga potwierdzenia instalacji","Android requires installation confirmation"));
            if(action!=null){
                confirmation=action;confirmationSession=session;
                if(MainActivity.updateAllowed(c,true,enabled(c,"idle"))&&MainActivity.openUpdateConfirmation(action))return;
                try{
                    PendingIntent open=PendingIntent.getActivity(c,session,action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                    c.getSystemService(NotificationManager.class).notify(CONFIRM_NOTICE,notification(c).setContentTitle(tr("Potwierdź aktualizację Czytacza","Confirm reader update")).setContentText(tr("Dotknij, aby zainstalować","Tap to install")).setContentIntent(open).build());
                }catch(Exception ignored){}
            }
            return;
        }
        confirmation=null;confirmationSession=-1;
        prefs(c).edit().remove("session").remove("pendingVersion").apply();
        c.getSystemService(NotificationManager.class).cancel(CONFIRM_NOTICE);
        if(code==PackageInstaller.STATUS_SUCCESS){
            status(c,tr("Aktualizacja zainstalowana","Update installed"));
            c.getSystemService(NotificationManager.class).cancel(NOTICE);
            File[] files=new File(c.getFilesDir(),"app-update").listFiles();if(files!=null)for(File f:files)f.delete();
        }else status(c,tr("Instalacja nie została zakończona: ","Installation did not complete: ")+intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
    }
}
