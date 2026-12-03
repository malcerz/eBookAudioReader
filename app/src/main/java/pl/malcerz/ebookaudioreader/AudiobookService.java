package pl.malcerz.ebookaudioreader;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

public final class AudiobookService extends Service {
    private static final String CHANNEL="audiobook";
    private static AudiobookService activeService;
    static boolean isPlayingForUpdate(){return activeService!=null&&activeService.playing();}
    private static final int NOTICE=408;
    private static final String PLAY="ebook.audio.play",PAUSE="ebook.audio.pause",NEXT="ebook.audio.next",PREV="ebook.audio.prev";
    record Track(String name,Uri uri){}
    final class LocalBinder extends Binder { AudiobookService service(){return AudiobookService.this;} }
    private final IBinder binder=new LocalBinder();
    private final ExecutorService scanner=Executors.newSingleThreadExecutor();
    private final ExecutorService coverWorker=Executors.newSingleThreadExecutor();
    private android.graphics.Bitmap cover;
    private String coverKey="";
    private int coverGeneration;
    private boolean destroyed;
    android.graphics.Bitmap cover(){return cover;}
    String currentTitle(){return tracks.isEmpty()?"":tracks.get(index).name();}
    private void requestCover(){
        if(destroyed)return;
        if(tracks.isEmpty()){cover=null;coverKey="";coverGeneration++;return;}
        Uri uri=tracks.get(index).uri(),first=tracks.get(0).uri();String dir=folder;
        String key=book+"|"+uri+"|"+first+"|"+dir;
        if(key.equals(coverKey))return;
        coverKey=key;cover=null;int generation=++coverGeneration;
        coverWorker.execute(()->{
            android.graphics.Bitmap found=AudioCover.load(this,uri,first,dir);
            ui.post(()->{if(destroyed||generation!=coverGeneration)return;cover=found;state();refreshNotification();notifyListener();});
        });
    }
    private final Handler ui=new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private MediaPlayer player;
    private MediaSession session;
    private AudioManager manager;
    private AudioFocusRequest focus;
    private Runnable listener;
    private String book="",folder="",status="";
    private List<Track> tracks=Collections.emptyList();
    private int index,serial;
    private long position;
    private float speed=1f;
    private boolean ready,preparing,wantsPlay,scanning,foreground,completed,initialSeek;
    private final Runnable tick=new Runnable(){
        public void run(){if(player!=null&&ready){save();state();notifyListener();}ui.postDelayed(this,1000);}
    };
    @Override public void onCreate(){
        super.onCreate();activeService=this;prefs=getSharedPreferences("audio",MODE_PRIVATE);
        manager=(AudioManager)getSystemService(AUDIO_SERVICE);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)pause();},ui).build();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Audiobook",NotificationManager.IMPORTANCE_LOW));
        session=new MediaSession(this,"eBookAudioReader");
        session.setCallback(new MediaSession.Callback(){
            @Override public void onPlay(){play();}
            @Override public void onPause(){pause();}
            @Override public void onStop(){pause();}
            @Override public void onSeekTo(long ms){seek(ms);}
            @Override public void onSkipToNext(){skip(1);}
            @Override public void onSkipToPrevious(){skip(-1);}
        });
        session.setActive(true);ui.post(tick);
    }
    @Override public IBinder onBind(Intent intent){return binder;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent!=null){
            String a=intent.getAction();
            if(PLAY.equals(a))play();else if(PAUSE.equals(a))pause();
            else if(NEXT.equals(a))skip(1);else if(PREV.equals(a))skip(-1);
        }
        return START_NOT_STICKY;
    }
    void setListener(Runnable callback){listener=callback;notifyListener();}
    private void notifyListener(){requestCover();if(listener!=null)listener.run();}
    boolean playing(){if(wantsPlay)return true;try{return ready&&player!=null&&player.isPlaying();}catch(IllegalStateException e){return false;}}
    boolean scanning(){return scanning;}
    String folder(){return folder;}
    String status(){return status;}
    List<Track> tracks(){return tracks;}
    int index(){return index;}
    float speed(){return speed;}
    long duration(){try{return ready&&player!=null?Math.max(0,player.getDuration()):0;}catch(IllegalStateException e){return 0;}}
    long position(){try{return ready&&player!=null&&!initialSeek?Math.max(0,player.getCurrentPosition()):position;}catch(IllegalStateException e){return position;}}
    void selectBook(String key){
        if(key==null||key.equals(book))return;
        save();pause();releasePlayer();serial++;book=key;
        folder=prefs.getString(book+".folder","");index=prefs.getInt(book+".index",0);
        position=prefs.getLong(book+".position",0);speed=prefs.getFloat(book+".speed",1f);
        tracks=Collections.emptyList();completed=false;status="";
        if(!folder.isEmpty())scan(Uri.parse(folder),prefs.getString(book+".track",""),false);
        else{scanning=false;notifyListener();}
    }
    void chooseFolder(Uri uri){
        if(book.isEmpty())return;
        pause();releasePlayer();serial++;folder=uri.toString();index=0;position=0;completed=false;
        tracks=Collections.emptyList();prefs.edit().putString(book+".folder",folder).putInt(book+".index",0)
            .putLong(book+".position",0).remove(book+".track").apply();
        scan(uri,"",true);
    }
    private void scan(Uri tree,String oldTrack,boolean reset){
        int token=++serial;scanning=true;status=tr("Odczyt folderu…","Reading folder…");notifyListener();
        scanner.execute(()->{
            try{
                List<Track> list=scanTracks(this,tree);
                ui.post(()->{
                    if(token!=serial)return;
                    scanning=false;tracks=list;
                    if(!oldTrack.isEmpty()){boolean found=false;for(int k=0;k<list.size();k++)if(list.get(k).uri().toString().equals(oldTrack)){index=k;found=true;break;}if(!found){index=0;position=0;}}
                    index=Math.max(0,Math.min(index,Math.max(0,list.size()-1)));
                    status=list.isEmpty()?tr("Brak obsługiwanych plików audio.","No supported audio files."):"";
                    if(reset||list.isEmpty())position=0;
                    save();notifyListener();
                });
            }catch(Exception e){ui.post(()->{if(token==serial){scanning=false;status=tr("Nie można odczytać folderu: ","Cannot read folder: ")+e.getMessage();notifyListener();}});}
        });
    }
    static List<Track> scanTracks(Context context,Uri tree)throws IOException{
        ArrayList<Track> list=new ArrayList<>();
        collect(context,tree,DocumentsContract.getTreeDocumentId(tree),"",list,new HashSet<>(),0);
        list.sort((a,b)->AudioOrder.compare(a.name(),b.name()));return list;
    }
    private static void collect(Context context,Uri tree,String id,String prefix,List<Track> out,Set<String> seen,int depth)throws IOException{
        if(depth>12||!seen.add(id)||out.size()>=10000)return;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor c=context.getContentResolver().query(children,columns,null,null,null)){
            if(c==null)throw new IOException(tr("Brak dostępu","Access denied"));
            while(c.moveToNext()&&out.size()<10000){
                String child=c.getString(0),name=c.getString(1),mime=c.getString(2);
                if(name==null)name=child;
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime))collect(context,tree,child,prefix+name+"/",out,seen,depth+1);
                else if(AudioOrder.supported(name,mime))out.add(new Track(prefix+name,DocumentsContract.buildDocumentUriUsingTree(tree,child)));
            }
        }
    }
    void toggle(){if(playing())pause();else play();}
    void play(){
        ReaderTts.stop(this);
        if(scanning||tracks.isEmpty()){notifyListener();return;}
        if(completed){index=0;position=0;completed=false;releasePlayer();}
        wantsPlay=true;
        try{
            startService(new Intent(this,AudiobookService.class));
            startForeground(NOTICE,notification());foreground=true;
            if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){status=tr("Brak dostępu do odtwarzania dźwięku","Audio playback access denied");pause();return;}
            if(ready)startPrepared();else if(!preparing)prepare();
        }catch(Exception e){failure(tr("Nie można rozpocząć odtwarzania","Cannot start playback"),e);}
        notifyListener();
    }
    private void prepare(){
        releasePlayer();preparing=true;ready=false;
        try{
            MediaPlayer m=new MediaPlayer();player=m;
            m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            m.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            m.setDataSource(this,tracks.get(index).uri());
            m.setOnPreparedListener(mp->{
                if(player!=mp)return;
                preparing=false;ready=true;
                if(position>0){
                    initialSeek=true;
                    mp.setOnSeekCompleteListener(seeked->{
                        if(player!=seeked)return;
                        initialSeek=false;seeked.setOnSeekCompleteListener(null);
                        if(wantsPlay)startPrepared();else{state();notifyListener();}
                    });
                    mp.seekTo(Math.min(position,Math.max(0,mp.getDuration()-1)),MediaPlayer.SEEK_CLOSEST);
                }else if(wantsPlay)startPrepared();else{state();notifyListener();}
            });
            m.setOnCompletionListener(mp->{
                if(player!=mp)return;
                if(index+1<tracks.size()){index++;position=0;savePosition();prepare();refreshNotification();}
                else {position=Math.max(0,mp.getDuration());completed=true;pause();}
            });
            m.setOnErrorListener((mp,what,extra)->{if(player==mp)failure(tr("Błąd odtwarzania (","Playback error (")+what+"/"+extra+")",null);return true;});
            m.prepareAsync();state();
        }catch(Exception e){failure(tr("Nie można otworzyć pliku audio","Cannot open audio file"),e);}
    }
    private void startPrepared(){
        if(!ready||player==null||!wantsPlay||initialSeek)return;
        try{
            player.setPlaybackParams(new PlaybackParams().setSpeed(speed).setPitch(1f));
            player.start();status="";state();refreshNotification();notifyListener();
        }catch(Exception e){failure(tr("Błąd uruchamiania audio","Audio startup error"),e);}
    }
    void pause(){
        wantsPlay=false;
        if(ready&&player!=null){try{if(player.isPlaying())player.pause();}catch(IllegalStateException ignored){}}
        save();manager.abandonAudioFocusRequest(focus);
        if(foreground){stopForeground(STOP_FOREGROUND_REMOVE);foreground=false;}
        stopSelf();state();notifyListener();
    }
    void skip(int delta){
        int target=index+delta;if(target<0||target>=tracks.size())return;
        selectTrack(target);
    }
    void selectTrack(int target){
        if(target<0||target>=tracks.size())return;
        boolean resume=playing();releasePlayer();index=target;position=0;completed=false;savePosition();
        if(resume){wantsPlay=true;prepare();refreshNotification();}else{state();notifyListener();}
    }
    void jumpToAudio(int target,long ms){
        if(target<0||target>=tracks.size())return;
        pause();releasePlayer();index=target;position=Math.max(0,ms);completed=false;
        savePosition();state();notifyListener();
    }
    void seek(long ms){
        if(!ready||player==null)return;
        position=Math.max(0,Math.min(ms,duration()));
        try{player.seekTo(position,MediaPlayer.SEEK_CLOSEST);savePosition();state();notifyListener();}catch(IllegalStateException e){failure(tr("Błąd przewijania audio","Audio seeking error"),e);}
    }
    void setSpeed(float v){
        speed=Math.max(1f,Math.min(2f,v));
        if(!book.isEmpty())prefs.edit().putFloat(book+".speed",speed).apply();
        // setPlaybackParams starts playback on some devices: only touch a playing player.
        if(ready&&player!=null&&wantsPlay){try{player.setPlaybackParams(new PlaybackParams().setSpeed(speed).setPitch(1f));}catch(Exception e){status=tr("Prędkość nieobsługiwana przez dekoder","Speed not supported by decoder");}}
        state();notifyListener();
    }
    private void failure(String message,Exception e){
        status=message+(e==null||e.getMessage()==null?"":": "+e.getMessage());
        releasePlayer();pause();notifyListener();
    }
    private void releasePlayer(){
        if(player!=null){player.release();player=null;}
        ready=false;preparing=false;initialSeek=false;
    }
    private void save(){if(ready&&player!=null&&!initialSeek){try{position=player.getCurrentPosition();}catch(Exception ignored){}}savePosition();}
    private void savePosition(){
        if(book.isEmpty())return;
        SharedPreferences.Editor e=prefs.edit().putInt(book+".index",index).putLong(book+".position",position);
        if(index>=0&&index<tracks.size())e.putString(book+".track",tracks.get(index).uri().toString());
        e.apply();
    }
    private void state(){
        if(session==null)return;
        requestCover();
        int s=preparing&&wantsPlay?PlaybackState.STATE_BUFFERING:playing()?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED;
        session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|
            PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_STOP)
            .setState(s,position(),s==PlaybackState.STATE_PLAYING?speed:0).build());
        if(!tracks.isEmpty()){
            MediaMetadata.Builder metadata=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,currentTitle())
                .putLong(MediaMetadata.METADATA_KEY_DURATION,duration());
            if(cover!=null)metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,cover).putBitmap(MediaMetadata.METADATA_KEY_ART,cover);
            session.setMetadata(metadata.build());
        }else session.setMetadata(new MediaMetadata.Builder().build());
    }
    private PendingIntent action(String action,int request){
        return PendingIntent.getService(this,request,new Intent(this,AudiobookService.class).setAction(action),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private Notification notification(){
        String title=tracks.isEmpty()?"Audiobook":tracks.get(index).name();
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_audio_menu).setContentTitle(title).setContentText("eBookAudioReader")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,tr("Poprzedni","Previous"),action(PREV,1)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,tr("Pauza","Pause"),action(PAUSE,2)).build())
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,tr("Następny","Next"),action(NEXT,3)).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2));
        if(cover!=null)builder.setLargeIcon(cover);
        return builder.build();
    }
    private void refreshNotification(){if(foreground)getSystemService(NotificationManager.class).notify(NOTICE,notification());}
    @Override public void onDestroy(){
        if(activeService==this)activeService=null;
        destroyed=true;coverGeneration++;coverWorker.shutdownNow();cover=null;
        save();ui.removeCallbacksAndMessages(null);serial++;scanner.shutdownNow();
        manager.abandonAudioFocusRequest(focus);releasePlayer();session.release();listener=null;super.onDestroy();
    }
}
