package pl.malcerz.ebookaudioreader;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.button.MaterialButton;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class MainActivity extends AppCompatActivity implements ReaderView.Listener {
    private static final int OPEN=42, AUDIO_FOLDER=43, LIMIT=BookImporter.MAX_FILE;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private ReaderView reader;
    private LinearLayout root, toolbar,coverPanel;
    private ImageView coverImage;
    private TextView coverTitle;
    private boolean coverSuppressed,coverVisible;
    private android.graphics.Bitmap shownCover;
    private TextView progressLabel,pageLabel;
    private ImageView playIcon,ttsIcon;
    private LinearLayout fontGroup;
    private LinearLayout settingsPanel;
    private FrameLayout settingsBody;
    private int settingsTab=1;
    private int restoreSettings=-1;
    private androidx.compose.ui.platform.ComposeView ttsSettingsView;
    private final java.util.List<ImageView> toolbarImages=new java.util.ArrayList<>();
    private int barColor,barInk,groupColor,ttsColor,ttsInk;
    private AudiobookService audio;
    private final android.os.Handler ttsUi=new android.os.Handler(android.os.Looper.getMainLooper());
    private int spokenOffset=-1;
    private final Runnable ttsTick=new Runnable(){public void run(){refreshTts();ttsUi.postDelayed(this,150);}};
    private boolean audioBound;
    private String audioBookKey;
    private Runnable audioDialogRefresh;
    private java.util.concurrent.atomic.AtomicBoolean syncStop;
    private AlertDialog syncDialog;
    private final android.content.ServiceConnection audioConnection=new android.content.ServiceConnection(){
        public void onServiceConnected(android.content.ComponentName name,android.os.IBinder binder){
            audio=((AudiobookService.LocalBinder)binder).service();
            if(audioBookKey!=null)audio.selectBook(audioBookKey);
            audio.setListener(MainActivity.this::updateAudioUi);
            if(settingsPanel!=null&&settingsTab==2)selectSettingsTab(2);
        }
        public void onServiceDisconnected(android.content.ComponentName name){audio=null;updateAudioUi();}
    };
    private String lastSearch="";
    private int searchOffset=-1;
    private boolean controlsVisible;
    private int active;
    private boolean simulate, loading;
    private boolean showingGuide;
    private static MainActivity currentActivity;
    private boolean resumed,openUpdates;
    static boolean updateAllowed(android.content.Context c,boolean manual,boolean idle){
        MainActivity a=currentActivity;
        if(a!=null&&(a.loading||a.syncStop!=null||(!manual&&a.resumed)))return false;
        pl.czytacz.CzytaczApp app=(pl.czytacz.CzytaczApp)c.getApplicationContext();
        if(app.getSpeech().getBench().getValue().getRunning()||app.getModels().getProgress().getValue()!=null||app.getVoices().getStatus().getValue().getBusy())return false;
        if(idle&&(AudiobookService.isPlayingForUpdate()||ReaderTts.busy(c)))return false;
        return !manual||a!=null&&a.resumed;
    }
    static boolean openUpdateConfirmation(Intent intent){
        MainActivity a=currentActivity;
        if(a==null||!a.resumed)return false;
        try{a.startActivity(intent);return true;}catch(Exception e){return false;}
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        currentActivity=this;
        openUpdates="pl.malcerz.ebookaudioreader.OPEN_UPDATES".equals(getIntent().getAction());
        restoreSettings=state==null?-1:state.getInt("settingsTab",-1);
        DynamicColors.applyToActivityIfAvailable(this);
        prefs=getSharedPreferences("reader",MODE_PRIVATE);
        active=Math.max(0,Math.min(2,prefs.getInt("active",0)));
        simulate=prefs.getBoolean("simulate",false);
        WindowManager.LayoutParams params=getWindow().getAttributes();
        params.layoutInDisplayCutoutMode=Build.VERSION.SDK_INT>=30
            ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(params);
        if(Build.VERSION.SDK_INT>=30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        reader=new ReaderView(this,this);
        controlsVisible=state!=null && state.getBoolean("controlsVisible",false);
        root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MaterialColors.getColor(this,com.google.android.material.R.attr.colorSurface,0xffeeeeee));
        root.addView(reader,new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,0,1f));
        coverPanel=new LinearLayout(this);coverPanel.setOrientation(LinearLayout.VERTICAL);coverPanel.setGravity(android.view.Gravity.CENTER);
        int cp=Math.round(reader.dp(16));coverPanel.setPadding(cp,cp,cp,cp);
        coverImage=new ImageView(this);coverImage.setScaleType(ImageView.ScaleType.FIT_CENTER);coverImage.setAdjustViewBounds(true);
        coverImage.setContentDescription(tr("Okładka audiobooka","Audiobook cover"));
        coverPanel.addView(coverImage,new LinearLayout.LayoutParams(-1,0,1f));
        coverTitle=new TextView(this);coverTitle.setGravity(android.view.Gravity.CENTER);coverTitle.setTextSize(15);
        coverTitle.setMaxLines(2);coverPanel.addView(coverTitle,new LinearLayout.LayoutParams(-1,-2));
        TextView backToText=new TextView(this);backToText.setText(tr("Dotknij okładki, aby wrócić do tekstu","Tap the cover to return to the text"));
        backToText.setGravity(android.view.Gravity.CENTER);backToText.setTextSize(12);backToText.setTextColor(0xff999999);
        coverPanel.addView(backToText,new LinearLayout.LayoutParams(-1,-2));
        coverPanel.setOnClickListener(v->{coverSuppressed=true;applyScreenMode();});
        coverPanel.setVisibility(View.GONE);
        root.addView(coverPanel,new LinearLayout.LayoutParams(-1,0,1f));
        toolbar=new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        toolbar.setPadding(Math.round(reader.dp(4)),0,Math.round(reader.dp(4)),0);
        toolbar.setElevation(0);
        pageLabel=toolbarText("…",tr("Numer strony","Page number"),1.45f);
        ttsIcon=toolbarIcon(R.drawable.ic_tts_play,tr("Czytaj na głos (TTS)","Read aloud (TTS)"),this::toggleTts,this::ttsMenu);
        toolbarIcon(R.drawable.ic_open,tr("Otwórz książkę","Open book"),this::openBook,null);
        toolbarIcon(R.drawable.ic_profile,tr("Zmień profil","Switch profile"),this::chooseProfile,this::editProfile);
        toolbarIcon(R.drawable.ic_settings,tr("Ustawienia","Settings"),()->openSettings(1),null);
        toolbarIcon(R.drawable.ic_search,tr("Szukaj w tekście","Search text"),this::searchDialog,null);
        toolbarIcon(R.drawable.ic_audio_menu,tr("Menu audiobooka","Audiobook menu"),this::audioMenu,null);
        playIcon=toolbarIcon(R.drawable.ic_audio_play,tr("Odtwarzaj audiobook","Play audiobook"),this::toggleAudio,null);
        progressLabel=toolbarText("0,0%",tr("Procent czytania","Reading percentage"),1.25f);
        root.addView(toolbar,new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,Math.round(reader.dp(48))));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            applyInsets(insets);
            root.post(this::updatePageReference);
            return insets;
        });
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) getWindow().setNavigationBarContrastEnforced(true);
        root.addOnLayoutChangeListener((v,l,t,rr,b,ol,ot,orr,ob)->updatePageReference());
        setContentView(root);
        reader.setProfile(Profile.load(prefs,active));
        reader.setSimulate(simulate);
        File file=new File(getFilesDir(),"book.txt");
        if(file.exists()) {reader.setBook("",0);loadSaved(file);}
        else {showingGuide=true;controlsVisible=true;reader.setBook(UserGuide.load(this),0);setAudioBook("guide");}
        applyScreenMode();
        audioBound=bindService(new Intent(this,AudiobookService.class),audioConnection,BIND_AUTO_CREATE);
        if(!loading)restoreSettingsIfNeeded();
    }
    private void selectable(View v){
        android.util.TypedValue value=new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground,value,true);
        if(value.resourceId!=0)v.setBackgroundResource(value.resourceId);
        v.setClickable(true);v.setFocusable(true);
    }
    private TextView toolbarText(String text,String description,float weight){
        TextView label=new TextView(this);label.setText(text);label.setTextColor(MaterialColors.getColor(this,com.google.android.material.R.attr.colorOnSurface,0xff222222));
        label.setGravity(android.view.Gravity.CENTER);label.setSingleLine(true);label.setIncludeFontPadding(false);
        label.setAutoSizeTextTypeUniformWithConfiguration(8,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        label.setContentDescription(description);selectable(label);
        label.setOnClickListener(v->positionDialog());label.setOnLongClickListener(v->{moreMenu();return true;});
        toolbar.addView(label,new LinearLayout.LayoutParams(0,-1,weight));return label;
    }
    private ImageView toolbarIcon(int res,String description,Runnable action,Runnable longAction){
        return addToolbarIcon(toolbar,res,description,action,longAction);
    }
    private ImageView addToolbarIcon(LinearLayout parent,int res,String description,Runnable action,Runnable longAction){
        ImageView image=new ImageView(this);image.setImageResource(res);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);image.setPadding(0,0,0,0);
        image.setContentDescription(description);image.setTooltipText(description);selectable(image);
        image.setOnClickListener(v->action.run());
        if(longAction!=null)image.setOnLongClickListener(v->{longAction.run();return true;});
        parent.addView(image,new LinearLayout.LayoutParams(0,-1,1f));toolbarImages.add(image);return image;
    }
    private void updateProgress(){
        if(progressLabel==null||pageLabel==null||reader==null)return;
        String value=String.format(UiLanguage.locale(),"%.1f%%",reader.progressPercent());
        String page=reader.pageLabel();
        pageLabel.setText(page);pageLabel.setContentDescription(tr("Strona ","Page ")+page);
        progressLabel.setText(value);progressLabel.setContentDescription(tr("Postęp ","Progress ")+value);
    }
    private void setAudioBook(String key){
        if(audioBookKey!=null&&!audioBookKey.equals(key))ReaderTts.stop(this);
        audioBookKey=key;if(audio!=null)audio.selectBook(key);
    }
    private static String bookKey(String text,java.util.List<BookImages.Image> images){
        if(!text.isEmpty())return audioKey(text);
        // Image-only books have no textual identity: distinguish them by their contents.
        try{
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            for(BookImages.Image image:images)digest.update(image.bytes());
            return "images-"+java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest());
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private static String audioKey(String text){
        try{
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder b=new StringBuilder();for(byte v:hash)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private boolean updateCoverUi(){
        if(coverPanel==null)return false;
        boolean playing=audio!=null&&audio.playing();
        if(!playing)coverSuppressed=false;
        android.graphics.Bitmap art=playing?audio.cover():null;
        boolean show=playing&&art!=null&&!coverSuppressed&&settingsPanel==null;
        boolean changed=coverVisible!=show;
        if(show&&changed)controlsVisible=true;
        coverVisible=show;
        if(shownCover!=art){shownCover=art;coverImage.setImageBitmap(art);}
        if(show){coverPanel.setBackgroundColor(barColor);coverTitle.setTextColor(barInk);coverTitle.setText(audio.currentTitle());}
        coverPanel.setVisibility(show?View.VISIBLE:View.GONE);
        reader.setVisibility(!show&&settingsPanel==null?View.VISIBLE:View.GONE);
        return changed;
    }
    private void updateTransport(){
        if(playIcon!=null){
            boolean playing=audio!=null&&audio.playing();
            playIcon.setImageResource(playing?R.drawable.ic_audio_pause:R.drawable.ic_audio_play);
            playIcon.setContentDescription(playing?tr("Wstrzymaj audiobook","Pause audiobook"):tr("Odtwarzaj audiobook","Play audiobook"));
        }
        if(ttsIcon!=null){
            boolean speaking=ReaderTts.busy(this);
            ttsIcon.setImageResource(speaking?R.drawable.ic_tts_stop:R.drawable.ic_tts_play);
            ttsIcon.setContentDescription(speaking?tr("Zatrzymaj TTS","Stop TTS"):tr("Czytaj na głos (TTS); przytrzymaj, aby otworzyć ustawienia","Read aloud (TTS); hold to open settings"));
        }
    }
    private void updateAudioUi(){
        updateTransport();
        if(updateCoverUi())applyScreenMode();
        if(audioDialogRefresh!=null)audioDialogRefresh.run();
    }
    private void stopTts(){
        boolean wasBook=ReaderTts.isBook(this,audioBookKey)&&ReaderTts.busy(this);
        ReaderTts.stop(this);
        if(wasBook&&spokenOffset>=0)reader.jumpToSync(spokenOffset);
        updateTransport();
    }
    private void toggleTts(){
        if(loading||syncStop!=null)return;
        if(ReaderTts.busy(this)){stopTts();return;}
        if(audio!=null)audio.pause();
        spokenOffset=-1;
        ReaderTts.start(this,reader.syncText(),reader.getAnchor(),audioBookKey==null?"demo":audioBookKey);
        updateTransport();
    }
    private void toggleAudio(){
        if(audio==null||loading||audioBookKey==null||syncStop!=null)return;
        if(audio.tracks().isEmpty()){audioMenu();return;}
        if(!audio.playing()&&ReaderTts.busy(this))stopTts();
        audio.toggle();updateTransport();
    }
    private void refreshTts(){
        if(reader==null)return;
        if(!loading&&ReaderTts.isBook(this,audioBookKey)&&ReaderTts.busy(this)){
            int a=ReaderTts.wordStart(this),b=ReaderTts.wordEnd(this);
            if(a>=0&&b>a&&a!=spokenOffset){spokenOffset=a;reader.showSpeech(a,b);if(!showingGuide)prefs.edit().putInt("offset",a).remove("visualOffset").apply();}
        }
        String error=ReaderTts.error(this);
        if(error!=null&&(settingsPanel==null||settingsTab!=0)){ReaderTts.clearError(this);new MaterialAlertDialogBuilder(this).setTitle(tr("Czytanie na głos","Read aloud")).setMessage(error).setPositiveButton("OK",null).show();}
        updateTransport();
        if(updateCoverUi())applyScreenMode();
        if(audioDialogRefresh!=null)audioDialogRefresh.run();
    }
    private void ttsMenu(){
        if(loading)return;
        String[] items={tr("Czytaj e-book od bieżącego miejsca","Read e-book from current position"),tr("Wstrzymaj czytanie","Stop reading"),tr("Czytaj własny tekst","Read your own text"),tr("Głosy i ustawienia TTS","Voices and TTS settings")};
        new MaterialAlertDialogBuilder(this).setTitle(tr("Czytanie na głos","Read aloud")).setItems(items,(d,i)->{
            switch(i){
                case 0 -> {if(audio!=null)audio.pause();spokenOffset=-1;ReaderTts.start(this,reader.syncText(),reader.getAnchor(),audioBookKey==null?"demo":audioBookKey);}
                case 1 -> stopTts();
                case 2 -> {android.widget.EditText input=new androidx.appcompat.widget.AppCompatEditText(this);input.setHint(tr("Wpisz lub wklej tekst","Type or paste text"));input.setMinLines(5);input.setGravity(android.view.Gravity.TOP);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    new MaterialAlertDialogBuilder(this).setTitle(tr("Czytaj tekst","Read text")).setView(input).setNegativeButton(tr("Anuluj","Cancel"),null).setPositiveButton(tr("Czytaj","Read"),(a,b)->{String text=input.getText().toString();if(!text.trim().isEmpty()){if(audio!=null)audio.pause();spokenOffset=-1;ReaderTts.startText(this,text);}}).show();}
                case 3 -> openSettings(0);
            }
        }).setNegativeButton(tr("Zamknij","Close"),null).show();
    }
    private void chooseAudioFolder(){
        if(loading||audioBookKey==null)return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent,AUDIO_FOLDER);
    }
    private static String audioTime(long ms){
        long s=Math.max(0,ms/1000);return String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,(s/60)%60,s%60);
    }
    private void audioMenu(){
        if(loading||audioBookKey==null||audio==null){Toast.makeText(this,tr("Wczytywanie audiobooka","Loading audiobook"),Toast.LENGTH_SHORT).show();return;}
        final AlertDialog[] holder=new AlertDialog[1];
        View content=audioSettingsContent(()->{if(holder[0]!=null)holder[0].dismiss();});
        AlertDialog d=new MaterialAlertDialogBuilder(this).setTitle("Audiobook").setView(content).setPositiveButton(tr("Zamknij","Close"),null).create();
        holder[0]=d;d.setOnDismissListener(v->audioDialogRefresh=null);d.show();
        if(audioDialogRefresh!=null)audioDialogRefresh.run();
    }
    private View audioSettingsContent(Runnable close){
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(reader.dp(16));panel.setPadding(pad,pad,pad,pad);scroll.addView(panel);
        ImageView art=new ImageView(this);art.setScaleType(ImageView.ScaleType.FIT_CENTER);
        art.setContentDescription(tr("Okładka audiobooka","Audiobook cover"));
        panel.addView(art,new LinearLayout.LayoutParams(-1,Math.round(reader.dp(180))));
        Button showArt=new MaterialButton(this);showArt.setText(tr("Pokaż okładkę podczas słuchania","Show cover while listening"));panel.addView(showArt);
        showArt.setOnClickListener(v->{coverSuppressed=false;close.run();applyScreenMode();});
        TextView folder=new TextView(this);panel.addView(folder);
        Button pick=new MaterialButton(this);pick.setText(tr("Wybierz folder z plikami audio","Choose audio folder"));panel.addView(pick);
        TextView track=new TextView(this);panel.addView(track);
        Button tracks=new MaterialButton(this);tracks.setText(tr("Wybierz plik / rozdział","Choose file / chapter"));panel.addView(tracks);
        LinearLayout transport=new LinearLayout(this);panel.addView(transport);
        Button prev=new MaterialButton(this),play=new MaterialButton(this),next=new MaterialButton(this);
        prev.setText(tr("Poprz.","Prev."));next.setText(tr("Nast.","Next"));
        for(Button b:new Button[]{prev,play,next})transport.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        prev.setOnClickListener(v->audio.skip(-1));play.setOnClickListener(v->toggleAudio());next.setOnClickListener(v->audio.skip(1));
        TextView time=new TextView(this);panel.addView(time);
        SeekBar seek=new androidx.appcompat.widget.AppCompatSeekBar(this);seek.setMax(1000);panel.addView(seek);final boolean[] seeking={false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){if(user&&audio!=null)time.setText(audioTime(audio.duration()*progress/1000)+" / "+audioTime(audio.duration()));}
            public void onStartTrackingTouch(SeekBar s){seeking[0]=true;}
            public void onStopTrackingTouch(SeekBar s){if(audio!=null)audio.seek(audio.duration()*s.getProgress()/1000);seeking[0]=false;}
        });
        TextView speedLabel=new TextView(this);panel.addView(speedLabel);
        SeekBar speed=new androidx.appcompat.widget.AppCompatSeekBar(this);speed.setMax(20);speed.setProgress(Math.round((audio.speed()-1)*20));panel.addView(speed);
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){if(user&&audio!=null)audio.setSpeed(1+progress*.05f);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        TextView whisper=new TextView(this);whisper.setText("Whisper – "+WhisperResident.status());panel.addView(whisper);
        Button model=new MaterialButton(this);model.setText(tr("Wybór modelu","Choose model"));panel.addView(model);
        Button toAudio=new MaterialButton(this);toAudio.setText(tr("Czytanie → słuchanie (ustaw audiobook)","Reading → listening (set audiobook)"));panel.addView(toAudio);
        Button toText=new MaterialButton(this);toText.setText(tr("Słuchanie → czytanie (ustaw e-book)","Listening → reading (set e-book)"));panel.addView(toText);
        Button calibrate=new MaterialButton(this);calibrate.setText(tr("Kalibracja audiobooka (⅓ i ⅔)","Audiobook calibration (⅓ and ⅔)"));panel.addView(calibrate);
        pick.setOnClickListener(v->{if(settingsPanel==null)close.run();chooseAudioFolder();});
        model.setOnClickListener(v->{if(settingsPanel==null)close.run();startActivity(new Intent(this,WhisperSettingsActivity.class));});
        toAudio.setOnClickListener(v->{close.run();sync(true);});
        toText.setOnClickListener(v->{close.run();sync(false);});
        calibrate.setOnClickListener(v->{close.run();sync(false,true);});
        tracks.setOnClickListener(v->{
            if(audio==null||audio.tracks().isEmpty())return;
            String[] names=new String[audio.tracks().size()];
            for(int i=0;i<names.length;i++)names[i]=audio.tracks().get(i).name();
            new MaterialAlertDialogBuilder(this).setTitle(tr("Plik audio","Audio file")).setSingleChoiceItems(names,audio.index(),(dlg,i)->{audio.selectTrack(i);dlg.dismiss();}).setNegativeButton(tr("Anuluj","Cancel"),null).show();
        });
        audioDialogRefresh=()->{
            if(audio==null)return;
            android.graphics.Bitmap artwork=audio.cover();art.setImageBitmap(artwork);
            art.setVisibility(artwork!=null?View.VISIBLE:View.GONE);
            showArt.setVisibility(artwork!=null&&audio.playing()?View.VISIBLE:View.GONE);
            whisper.setText("Whisper – "+WhisperResident.status());
            String uri=audio.folder();
            String path=uri.isEmpty()?tr("Nie wybrano folderu","No folder selected"):android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(uri));
            folder.setText("Folder: "+path);
            java.util.List<AudiobookService.Track> list=audio.tracks();
            track.setText(list.isEmpty()?audio.status():(audio.index()+1)+"/"+list.size()+"  "+list.get(audio.index()).name()+(audio.status().isEmpty()?"":"\n"+audio.status()));
            play.setText(audio.playing()?tr("Pauza","Pause"):"Play");play.setEnabled(!list.isEmpty());tracks.setEnabled(!list.isEmpty());calibrate.setEnabled(!list.isEmpty());toAudio.setEnabled(!list.isEmpty());toText.setEnabled(!list.isEmpty());
            prev.setEnabled(audio.index()>0);next.setEnabled(audio.index()+1<list.size());
            if(!seeking[0]){long total=audio.duration();seek.setEnabled(total>0);seek.setProgress(total>0?(int)(1000*audio.position()/total):0);time.setText(audioTime(audio.position())+" / "+audioTime(total));}
            speedLabel.setText(String.format(UiLanguage.locale(),tr("Prędkość odtwarzania: %.2f× (1–2×)","Playback speed: %.2f× (1–2×)"),audio.speed()));
        };
        return scroll;
    }
    private void sync(boolean toAudio){sync(toAudio,false);}
    private void sync(boolean toAudio,boolean calibration){
        if(syncStop!=null||audio==null||audio.tracks().isEmpty()||loading)return;
        String model=getSharedPreferences("whisper",MODE_PRIVATE).getString("model_uri","");
        if(model.isEmpty()){Toast.makeText(this,tr("Wybierz model Whisper","Select Whisper model"),Toast.LENGTH_LONG).show();startActivity(new Intent(this,WhisperSettingsActivity.class));return;}
        ReaderTts.stop(this);audio.pause();
        final String key=audioBookKey,book=reader.syncText();
        final int offset=reader.getAnchor(),pageEnd=reader.visibleEnd(),track=audio.index();
        final long time=audio.position();
        final java.util.List<AudiobookService.Track> tracks=new java.util.ArrayList<>(audio.tracks());
        final java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
        syncStop=stop;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(reader.dp(20));panel.setPadding(pad,pad,pad,pad);
        TextView status=new TextView(this);status.setText(tr("Przygotowanie…","Preparing…"));panel.addView(status);
        ProgressBar busy=new ProgressBar(this);panel.addView(busy,new LinearLayout.LayoutParams(-1,Math.round(reader.dp(36))));
        AlertDialog d=new MaterialAlertDialogBuilder(this).setTitle(calibration?tr("Kalibracja audiobooka","Audiobook calibration"):toAudio?tr("Czytanie → słuchanie","Reading → listening"):tr("Słuchanie → czytanie","Listening → reading"))
            .setView(panel).setCancelable(false).setNegativeButton(tr("Anuluj","Cancel"),null).create();
        syncDialog=d;d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(b->{
            WhisperJobs.cancel(stop);status.setText(tr("Anulowanie…","Cancelling…"));b.setEnabled(false);
        }));d.show();
        WhisperJobs.submit(stop,()->{
            BookSync.Result result=null;BookSync.Calibration calibrated=null;String error=null;
            try{
                BookSync.Update update=message->runOnUiThread(()->{if(!isDestroyed()&&syncStop==stop)status.setText(message);});
                if(calibration)calibrated=BookSync.calibrate(getApplicationContext(),key,book,tracks,Uri.parse(model),stop,update);
                else result=BookSync.run(getApplicationContext(),key,book,offset,pageEnd,tracks,track,time,Uri.parse(model),toAudio,stop,update);
            }
            catch(Throwable e){error=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();}
            final BookSync.Result found=result;final BookSync.Calibration calibrationResult=calibrated;final String failure=error;
            runOnUiThread(()->{
                if(isDestroyed()||syncStop!=stop)return;
                syncStop=null;syncDialog=null;d.dismiss();
                if(stop.get())return;
                if(calibrationResult!=null){
                    new MaterialAlertDialogBuilder(this).setTitle(tr("Kalibracja audiobooka","Audiobook calibration")).setMessage(calibrationResult.summary())
                        .setPositiveButton("OK",null).show();return;
                }
                if(found==null){new MaterialAlertDialogBuilder(this).setTitle(tr("Synchronizacja","Synchronization")).setMessage(failure)
                    .setPositiveButton("OK",null).show();return;}
                if(!java.util.Objects.equals(key,audioBookKey)||audio==null||!audio.tracks().equals(tracks))return;
                if(toAudio)audio.jumpToAudio(found.track(),found.ms());else reader.jumpToSync(found.offset());
                controlsVisible=false;applyScreenMode();
                new MaterialAlertDialogBuilder(this).setTitle(tr("Zsynchronizowano","Synchronized"))
                    .setMessage(found.phrase()+"\n\n"+(toAudio?tracks.get(found.track()).name()+" · "+audioTime(found.ms()):tr("Pozycja tekstu: ","Text position: ")+reader.pageLabel()))
                    .setPositiveButton("OK",null).show();
            });
        });
    }
    @Override public void paginationChanged(){updateProgress();}
    private void updatePageReference(){
        if(root==null||reader==null)return;
        android.view.WindowInsets insets=root.getRootWindowInsets();
        java.util.ArrayList<Slots.Hole> holes=new java.util.ArrayList<>();
        android.view.DisplayCutout cutout=insets==null?null:insets.getDisplayCutout();
        int[] loc=new int[2];root.getLocationOnScreen(loc);
        if(cutout!=null)for(android.graphics.Rect rect:cutout.getBoundingRects()){
            boolean round=rect.width()>0&&rect.height()>0
              &&rect.width()<=rect.height()*1.7f&&rect.height()<=rect.width()*1.7f
              &&(rect.left>0&&rect.right<getResources().getDisplayMetrics().widthPixels
                ||rect.top>0&&rect.bottom<getResources().getDisplayMetrics().heightPixels);
            holes.add(new Slots.Hole(rect.left-loc[0],rect.top-loc[1],rect.right-loc[0],rect.bottom-loc[1],round));
        }
        reader.setPageReference(root.getWidth(),root.getHeight(),holes);
    }
    @Override public void fontGrayChanged(int gray){
        prefs.edit().putInt("profile."+active+".gray",gray).apply();
    }
    @Override public void fontSizeChanged(float size){
        Profile p=Profile.load(prefs,active);p.size=size;p.save(prefs,active);updateProgress();
    }
    private void restoreSettingsIfNeeded(){if(restoreSettings>=0){int tab=restoreSettings;restoreSettings=-1;root.post(()->{if(!isDestroyed())openSettings(tab);});}}
    private void openSettings(int tab){
        if(loading||syncStop!=null)return;
        if(settingsPanel!=null){selectSettingsTab(tab);return;}
        controlsVisible=true;
        settingsPanel=new LinearLayout(this);settingsPanel.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(this);header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageButton back=new ImageButton(this);back.setImageResource(android.R.drawable.ic_menu_revert);back.setContentDescription(tr("Wróć do książki","Back to book"));selectable(back);back.setOnClickListener(v->closeSettings());
        header.addView(back,new LinearLayout.LayoutParams(Math.round(reader.dp(48)),Math.round(reader.dp(48))));
        TextView title=new TextView(this);title.setText(tr("Ustawienia","Settings"));title.setTextSize(23);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Spinner language=new Spinner(this);
        ArrayAdapter<String> languages=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,new String[]{"Polski","English"});
        languages.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        language.setAdapter(languages);language.setSelection(UiLanguage.english()?1:0,false);
        language.setContentDescription(UiLanguage.tr("Język interfejsu","Interface language"));
        header.addView(language,new LinearLayout.LayoutParams(-2,-2));
        language.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){
                if((pos==1)==UiLanguage.english())return;
                if(showingGuide)ReaderTts.stop(MainActivity.this);
                UiLanguage.select(MainActivity.this,pos==1);
                recreate();
            }
            public void onNothingSelected(AdapterView<?> p){}
        });
        settingsPanel.addView(header);
        com.google.android.material.tabs.TabLayout tabs=new com.google.android.material.tabs.TabLayout(this);
        for(String name:new String[]{"TTS",tr("Czytanie","Reading"),"Audiobook"})tabs.addTab(tabs.newTab().setText(name));
        settingsPanel.addView(tabs);
        settingsBody=new FrameLayout(this);settingsPanel.addView(settingsBody,new LinearLayout.LayoutParams(-1,0,1));
        TextView coffee=new TextView(this);coffee.setText(tr("☕  Postaw mi kawę","☕  Buy me a coffee"));coffee.setGravity(android.view.Gravity.CENTER);coffee.setTextSize(14);
        coffee.setTextColor(MaterialColors.getColor(this,androidx.appcompat.R.attr.colorPrimary,0xff6650a4));
        selectable(coffee);coffee.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://buycoffee.to/malcerz")));}catch(Exception e){Toast.makeText(this,tr("Brak przeglądarki","No browser available"),Toast.LENGTH_SHORT).show();}});
        TextView help=new TextView(this);help.setText(UiLanguage.tr("Instrukcja obsługi","User guide"));help.setGravity(android.view.Gravity.CENTER);selectable(help);help.setOnClickListener(v->showGuide());
        TextView updates=new TextView(this);updates.setText(tr("Aktualizacje aplikacji","App updates"));updates.setGravity(android.view.Gravity.CENTER);selectable(updates);updates.setOnClickListener(v->UpdateSettings.show(this));
        settingsPanel.addView(updates,new LinearLayout.LayoutParams(-1,Math.round(reader.dp(40))));
        settingsPanel.addView(help,new LinearLayout.LayoutParams(-1,Math.round(reader.dp(40))));
        settingsPanel.addView(coffee,new LinearLayout.LayoutParams(-1,Math.round(reader.dp(48))));
        root.addView(settingsPanel,new LinearLayout.LayoutParams(-1,0,1));
        reader.setVisibility(View.GONE);coverPanel.setVisibility(View.GONE);toolbar.setVisibility(View.GONE);
        tabs.addOnTabSelectedListener(new com.google.android.material.tabs.TabLayout.OnTabSelectedListener(){
            public void onTabSelected(com.google.android.material.tabs.TabLayout.Tab t){selectSettingsTab(t.getPosition());}
            public void onTabUnselected(com.google.android.material.tabs.TabLayout.Tab t){}
            public void onTabReselected(com.google.android.material.tabs.TabLayout.Tab t){}
        });
        tabs.selectTab(tabs.getTabAt(tab));if(settingsBody.getChildCount()==0)selectSettingsTab(tab);
        applyScreenMode();
    }
    private void clearSettingsBody(){
        audioDialogRefresh=null;
        if(ttsSettingsView!=null){
            SettingsTtsHost.close(this);ttsSettingsView.disposeComposition();ttsSettingsView=null;
        }
        if(settingsBody!=null)settingsBody.removeAllViews();
    }
    private void selectSettingsTab(int tab){
        clearSettingsBody();settingsTab=tab;
        View content;
        if(tab==0){
            if(audio!=null)audio.pause();ReaderTts.stop(this);
            ttsSettingsView=SettingsTtsHost.create(this,()->closeSettings());content=ttsSettingsView;
        }else if(tab==1)content=readingSettingsContent();
        else if(audio!=null&&audioBookKey!=null){content=audioSettingsContent(this::closeSettings);}
        else {TextView wait=new TextView(this);wait.setText(tr("Wczytywanie audiobooka…","Loading audiobook…"));content=wait;}
        settingsBody.addView(content,new FrameLayout.LayoutParams(-1,-1));
        if(audioDialogRefresh!=null)audioDialogRefresh.run();
    }
    private void closeSettings(){
        if(settingsPanel==null)return;
        clearSettingsBody();root.removeView(settingsPanel);settingsPanel=null;settingsBody=null;
        reader.setVisibility(View.VISIBLE);applyScreenMode();
    }
    private void changeFont(int delta) {
        if(loading) return;
        Profile p=Profile.load(prefs,active);
        p.size=Math.max(12,Math.min(40,p.size+delta));
        p.save(prefs,active);
        reader.setProfile(p);
        updateProgress();
    }
    private void positionDialog() {
        if(loading||!reader.hasContent()) return;
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(reader.dp(16));panel.setPadding(pad,pad,pad,pad);
        TextView hint=new TextView(this); hint.setText(tr("Pozycja w książce (0–100%)","Book position (0–100%)"));
        panel.addView(hint);
        EditText input=new androidx.appcompat.widget.AppCompatEditText(this);
        input.setSingleLine(true); input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(String.format(Locale.ROOT,"%.1f",reader.progressPercent()));
        panel.addView(input);
        SeekBar seek=new androidx.appcompat.widget.AppCompatSeekBar(this);seek.setMax(1000);
        seek.setProgress((int)Math.round(reader.progressPercent()*10));
        panel.addView(seek);
        TextView pageHint=new TextView(this);pageHint.setText(reader.pageHint());panel.addView(pageHint);
        EditText pageInput=new androidx.appcompat.widget.AppCompatEditText(this);pageInput.setSingleLine(true);pageInput.setHint(tr("Numer strony","Page number"));
        pageInput.setInputType(reader.hasPublisherPages()?android.text.InputType.TYPE_CLASS_TEXT:android.text.InputType.TYPE_CLASS_NUMBER);
        String current=reader.pageLabel().split("/")[0];if(!current.equals("…")&&!current.equals("—"))pageInput.setText(current);
        panel.addView(pageInput);
        final boolean[] syncing={false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user) {
                if(!user||syncing[0])return;
                syncing[0]=true;input.setText(String.format(Locale.ROOT,"%.1f",progress/10.0));syncing[0]=false;
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                if(syncing[0])return;
                try { double v=Double.parseDouble(s.toString().replace(',','.')); if(v>=0&&v<=100)seek.setProgress((int)Math.round(v*10)); }catch(NumberFormatException ignored){}
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        AlertDialog d=new MaterialAlertDialogBuilder(this).setTitle(tr("Przejdź do pozycji","Go to position")).setView(panel)
                .setNegativeButton(tr("Anuluj","Cancel"),null).setNeutralButton(tr("Strona","Page"),null).setPositiveButton("%",null).create();
        d.setOnShowListener(v->{
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->{
                if(!reader.jumpPage(pageInput.getText().toString())){pageInput.setError(tr("Brak strony lub indeks jeszcze się oblicza","Page unavailable or index still being calculated"));pageHint.setText(reader.pageHint());return;}
                searchOffset=-1;controlsVisible=false;applyScreenMode();d.dismiss();
            });
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try {
                double percent=Double.parseDouble(input.getText().toString().trim().replace(',','.'));
                if(!Double.isFinite(percent)||percent<0||percent>100)throw new NumberFormatException();
                searchOffset=-1;reader.jumpPercent(percent);
                controlsVisible=false;applyScreenMode();d.dismiss();
            } catch(NumberFormatException ex){input.setError(tr("Podaj liczbę od 0 do 100","Enter a number from 0 to 100"));}
        });});
        d.show();
    }
    private void searchDialog() {
        if(loading||reader.length()==0)return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(reader.dp(16));panel.setPadding(pad,pad,pad,pad);
        EditText input=new androidx.appcompat.widget.AppCompatEditText(this);input.setSingleLine(true);
        input.setHint(tr("Słowo lub fraza","Word or phrase"));input.setText(lastSearch);panel.addView(input);
        TextView result=new TextView(this);panel.addView(result);
        AlertDialog d=new MaterialAlertDialogBuilder(this).setTitle(tr("Szukaj w książce","Search in book")).setView(panel)
                .setNegativeButton(tr("Zamknij","Close"),null).setNeutralButton(tr("Wstecz","Back"),null)
                .setPositiveButton(tr("Dalej","Next"),null).create();
        java.util.function.Consumer<Boolean> find=forward->{
            String query=input.getText().toString().trim();
            if(query.isEmpty()){input.setError(tr("Wpisz szukaną frazę","Enter search phrase"));return;}
            if(!query.equals(lastSearch)){searchOffset=-1;lastSearch=query;}
            int from=searchOffset<0?reader.getAnchor():searchOffset+(forward?1:-1);
            int found=reader.findText(query,from,forward);
            if(found<0){result.setText(tr("Nie znaleziono frazy w książce.","Phrase not found in book."));return;}
            searchOffset=found;
            reader.showMatch(found,query.length());
            // Reflow the reader immediately; the dialog can be reopened for the next match.
            controlsVisible=false;applyScreenMode();d.dismiss();
        };
        d.setOnShowListener(v->{
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->find.accept(true));
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->find.accept(false));
        });
        d.show();
    }
    private void applyInsets(WindowInsets insets) {
        if(root==null) return;
        int left=0,top=0,right=0,bottom=0;
        if(controlsVisible && insets!=null) {
            if(Build.VERSION.SDK_INT>=30) {
                android.graphics.Insets bars=insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                left=bars.left; top=bars.top; right=bars.right; bottom=bars.bottom;
            } else {
                left=insets.getStableInsetLeft(); top=insets.getStableInsetTop();
                right=insets.getStableInsetRight(); bottom=insets.getStableInsetBottom();
                android.view.DisplayCutout c=insets.getDisplayCutout();
                if(c!=null) {
                    left=Math.max(left,c.getSafeInsetLeft());
                    top=Math.max(top,c.getSafeInsetTop());
                    right=Math.max(right,c.getSafeInsetRight());
                    bottom=Math.max(bottom,c.getSafeInsetBottom());
                }
            }
        }
        if(root.getPaddingLeft()!=left||root.getPaddingTop()!=top||
                root.getPaddingRight()!=right||root.getPaddingBottom()!=bottom)
            root.setPadding(left,top,right,bottom);
    }
    private android.graphics.drawable.Drawable rounded(int color,float radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);d.setCornerRadius(reader.dp(radius));return d;
    }
    private void applyReaderChrome(){
        if(root==null||toolbar==null)return;
        Profile p=Profile.load(prefs,active);
        boolean dark=androidx.core.graphics.ColorUtils.calculateLuminance(p.bg)<.30;
        boolean themeDark=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int surface=MaterialColors.getColor(this,com.google.android.material.R.attr.colorSurface,0xffeeeeee);
        int onSurface=MaterialColors.getColor(this,com.google.android.material.R.attr.colorOnSurface,0xff222222);
        int container=MaterialColors.getColor(this,com.google.android.material.R.attr.colorSecondaryContainer,0xffdce2f5);
        int primary=MaterialColors.getColor(this,com.google.android.material.R.attr.colorPrimaryContainer,0xffdce2f5);
        int onPrimary=MaterialColors.getColor(this,com.google.android.material.R.attr.colorOnPrimaryContainer,0xff182349);
        if(dark!=themeDark){
            if(Build.VERSION.SDK_INT>=31){
                surface=getColor(dark?android.R.color.system_neutral1_900:android.R.color.system_neutral1_50);
                onSurface=getColor(dark?android.R.color.system_neutral1_100:android.R.color.system_neutral1_900);
                container=getColor(dark?android.R.color.system_neutral2_800:android.R.color.system_neutral2_100);
                primary=getColor(dark?android.R.color.system_accent1_700:android.R.color.system_accent1_100);
                onPrimary=getColor(dark?android.R.color.system_accent1_100:android.R.color.system_accent1_900);
            }else{
                surface=dark?0xff202124:0xfff3f0f7;onSurface=dark?0xffe6e1e5:0xff25232a;
                container=dark?0xff37343c:0xffe4deea;primary=dark?0xff4b3b71:0xffe9ddff;onPrimary=dark?0xfff2e7ff:0xff24133f;
            }
        }
        barColor=surface;barInk=onSurface;groupColor=container;ttsColor=primary;ttsInk=onPrimary;
        root.setBackgroundColor(barColor);toolbar.setBackgroundColor(barColor);
        if(pageLabel!=null)pageLabel.setTextColor(barInk);if(progressLabel!=null)progressLabel.setTextColor(barInk);
        for(ImageView icon:toolbarImages)icon.setColorFilter(icon==ttsIcon?ttsInk:barInk);
        if(fontGroup!=null)fontGroup.setBackground(rounded(groupColor,18));
        if(ttsIcon!=null){
            android.graphics.drawable.InsetDrawable inset=new android.graphics.drawable.InsetDrawable(rounded(ttsColor,18),Math.round(reader.dp(2)),Math.round(reader.dp(6)),Math.round(reader.dp(2)),Math.round(reader.dp(6)));
            ttsIcon.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000),inset,null));
        }
    }
    private void applyScreenMode() {
        if(root==null) return;
        applyReaderChrome();
        updateCoverUi();
        if(settingsPanel!=null){barColor=MaterialColors.getColor(this,com.google.android.material.R.attr.colorSurface,0xffeeeeee);root.setBackgroundColor(barColor);}
        boolean lightBars=androidx.core.graphics.ColorUtils.calculateLuminance(barColor)>.45;
        toolbar.setVisibility(controlsVisible&&settingsPanel==null?View.VISIBLE:View.GONE);
        updateProgress();
        if(Build.VERSION.SDK_INT>=30) {
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null) {
                c.setSystemBarsBehavior(controlsVisible
                        ?WindowInsetsController.BEHAVIOR_DEFAULT
                        :WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if(controlsVisible) {
                    c.setSystemBarsAppearance(
                        lightBars?(WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS):0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                    c.show(WindowInsets.Type.systemBars());
                } else c.hide(WindowInsets.Type.systemBars());
            }
        } else {
            int layout=View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            getWindow().getDecorView().setSystemUiVisibility(controlsVisible
                ?layout|(lightBars?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0)
                :layout|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
        applyInsets(root.getRootWindowInsets());
        root.requestApplyInsets();
        root.post(this::updatePageReference);
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus && root!=null) applyScreenMode();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("controlsVisible",controlsVisible);
        state.putInt("settingsTab",settingsPanel==null?-1:settingsTab);
        super.onSaveInstanceState(state);
    }
    @Override protected void onResume(){super.onResume();resumed=true;GitHubAutoUpdater.startup(this);WhisperJobs.preload(this);ttsUi.removeCallbacks(ttsTick);ttsUi.post(ttsTick);if(openUpdates){openUpdates=false;UpdateSettings.show(this);}}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if("pl.malcerz.ebookaudioreader.OPEN_UPDATES".equals(intent.getAction())){if(resumed)UpdateSettings.show(this);else openUpdates=true;}}
    @Override protected void onPause(){resumed=false;ttsUi.removeCallbacks(ttsTick);super.onPause();}
    @Override public void onBackPressed() {
        if(settingsPanel!=null){closeSettings();return;}
        if(controlsVisible) { controlsVisible=false; applyScreenMode(); }
        else super.onBackPressed();
    }
    @Override public void position(int offset) { if(!showingGuide)prefs.edit().putInt("offset",offset).putInt("visualOffset",reader.visualAnchor()).apply(); updateProgress(); }
    @Override public void word(String word,int start,int end) {
        Toast.makeText(this,word+" ["+start+"–"+end+")",Toast.LENGTH_SHORT).show();
    }
    private void loadSaved(File file) {
        loading=true;
        int pos=prefs.getInt("offset",0),visual=prefs.getInt("visualOffset",-1);
        io.execute(() -> {
            try {
                String s=decode(Files.readAllBytes(file.toPath()));
                java.util.List<BookPages.Mark> marks=BookPages.load(new File(getFilesDir(),"book.pages"),s);
                java.util.List<BookImages.Image> images=BookImages.load(new File(getFilesDir(),"book.images"),s);
                if(s.isEmpty()&&images.isEmpty())throw new IOException(tr("Książka nie zawiera treści.","Book has no content."));
                String key=bookKey(s,images);
                runOnUiThread(() -> { if(!isDestroyed()){ showingGuide=false; reader.setBook(s,pos,marks,images,visual); setAudioBook(key); loading=false; updateProgress(); restoreSettingsIfNeeded(); } });
            } catch(Exception e) { error(e); }
        });
    }
    private static String decode(byte[] bytes) throws Exception {
        String s=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        if(s.startsWith("\ufeff")) s=s.substring(1);
        s=s.replace("\r\n","\n").replace('\r','\n');

        return s;
    }
    private void error(Exception e) {
        runOnUiThread(() -> {
            if(!isDestroyed()) {
                loading=false;
                new MaterialAlertDialogBuilder(this).setTitle(tr("Nie można otworzyć pliku","Cannot open file"))
                    .setMessage(e.getMessage()).setPositiveButton("OK",null).show();
            }
        });
    }
    @Override public void menu() {
        if(loading) { Toast.makeText(this,tr("Wczytywanie tekstu","Loading text"),Toast.LENGTH_SHORT).show(); return; }
        controlsVisible=!controlsVisible;
        applyScreenMode();
    }
    private void openBook() {
        if(loading) return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent,OPEN);
    }
    private void showGuide(){
        TextView text=new TextView(this);text.setText(UserGuide.load(this));text.setTextSize(16);int pad=Math.round(reader.dp(16));text.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.addView(text);
        new MaterialAlertDialogBuilder(this).setTitle(UiLanguage.tr("Instrukcja obsługi","User guide")).setView(scroll).setPositiveButton(tr("Zamknij","Close"),null).show();
    }
    private void moreMenu() {
        if(loading) return;
        String[] items={simulate?tr("Wyłącz symulację aparatu","Disable camera cutout simulation"):tr("Włącz symulację aparatu","Enable camera cutout simulation"),
                tr("Instrukcja obsługi","User guide"),tr("Pozycja: ","Position: ")+reader.getAnchor()+" / "+reader.length(),
                tr("Pełny ekran","Full screen")};
        new MaterialAlertDialogBuilder(this).setTitle("eBookAudioReader "+BuildConfig.VERSION_NAME).setItems(items,(d,i)-> {
            switch(i) {
                case 0 -> { simulate=!simulate; prefs.edit().putBoolean("simulate",simulate).apply();
                    reader.setSimulate(simulate); }
                case 1 -> showGuide();
                case 3 -> { controlsVisible=false; applyScreenMode(); }
                default -> {}
            }
        }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==AUDIO_FOLDER){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&audio!=null){
                try{Uri folder=data.getData();getContentResolver().takePersistableUriPermission(folder,Intent.FLAG_GRANT_READ_URI_PERMISSION);audio.chooseFolder(folder);if(settingsPanel==null)audioMenu();else if(audioDialogRefresh!=null)audioDialogRefresh.run();}
                catch(Exception e){Toast.makeText(this,tr("Nie można otworzyć folderu: ","Cannot open folder: ")+e.getMessage(),Toast.LENGTH_LONG).show();}
            }
            return;
        }
        if(request!=OPEN || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData(); loading=true;
        String name=displayName(uri);
        if(name.isEmpty() && "text/plain".equals(getContentResolver().getType(uri))) name="book.txt";
        final String filename=name;
        final String previousKey=audioBookKey;
        final int previousPosition=reader.getAnchor();
        io.execute(() -> {
            File tmp=new File(getFilesDir(),"book.tmp");
            File source=new File(getCacheDir(),"import.tmp");
            try(InputStream in=getContentResolver().openInputStream(uri);
                OutputStream out=new FileOutputStream(source)) {
                if(in==null) throw new IOException(tr("Brak dostępu do pliku.","Cannot access file."));
                byte[] buf=new byte[32768]; int n,total=0;
                while((n=in.read(buf))!=-1) {
                    if(total+n>LIMIT) throw new IOException(tr("Limit pliku: 64 MiB.","File limit: 64 MiB."));
                    total+=n;
                    out.write(buf,0,n);
                }
                out.flush();
                BookPages.Book book=BookImporter.readBook(source,filename);
                String s=book.text();
                String key=bookKey(s,book.images());
                int resume=key.equals(previousKey)?previousPosition:0;
                File pageTmp=new File(getFilesDir(),"book.pages.tmp");
                BookPages.save(pageTmp,book);
                File imageTmp=new File(getFilesDir(),"book.images.tmp");
                BookImages.save(imageTmp,s,book.images());
                Files.write(tmp.toPath(),s.getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(),new File(getFilesDir(),"book.txt").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.move(pageTmp.toPath(),new File(getFilesDir(),"book.pages").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.move(imageTmp.toPath(),new File(getFilesDir(),"book.images").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                runOnUiThread(() -> { if(!isDestroyed()) {
                    searchOffset=-1; lastSearch=""; showingGuide=false;reader.setBook(s,resume,book.marks(),book.images(),-1); setAudioBook(key); position(reader.getAnchor()); loading=false; controlsVisible=false; applyScreenMode();
                }});
            } catch(Exception e) { tmp.delete(); error(e); }
            finally { source.delete(); }
        });
    }
    private String displayName(Uri uri) {
        try(android.database.Cursor c=getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)) {
            if(c!=null&&c.moveToFirst()&&!c.isNull(0)) return c.getString(0);
        } catch(Exception ignored) {}
        String path=uri.getLastPathSegment();
        return path==null?"":path;
    }
    private void graySlider(LinearLayout panel,Profile p) {
        TextView label=new TextView(this);
        TextView sample=new TextView(this);
        sample.setText(tr("Zażółć gęślą jaźń – przykładowy tekst","The quick brown fox – sample text"));
        sample.setTextSize(20);
        sample.setPadding(12,12,12,12);
        sample.setBackgroundColor(p.bg);
        SeekBar bar=new androidx.appcompat.widget.AppCompatSeekBar(this);
        bar.setMax(255); bar.setProgress(p.gray);
        bar.setContentDescription(tr("Odcień szarości tekstu od 0 do 255","Text grayscale from 0 to 255"));
        Runnable update=()->{
            label.setText(tr("Szarość tekstu: ","Text grayscale: ")+p.gray+tr(" / 255 (0 czarny, 255 biały)"," / 255 (0 black, 255 white)"));
            sample.setTextColor(Color.rgb(p.gray,p.gray,p.gray));
        };
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int progress,boolean user) { p.gray=progress;update.run(); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        update.run(); panel.addView(label); panel.addView(bar); panel.addView(sample);
    }
    private void chooseProfile() {
        String[] names=new String[3];
        for(int i=0;i<3;i++) names[i]=Profile.load(prefs,i).name;
        new MaterialAlertDialogBuilder(this).setTitle(tr("Profil","Profile")).setSingleChoiceItems(names,active,(d,i)-> {
            active=i; prefs.edit().putInt("active",active).apply();
            reader.setProfile(Profile.load(prefs,active)); applyScreenMode(); d.dismiss();
        }).setNeutralButton(tr("Edytuj profil","Edit profile"),(d,i)->editProfile()).setNegativeButton(tr("Anuluj","Cancel"),null).show();
    }
    private interface FloatSetter { void set(float value); }
    private void slider(LinearLayout panel,String name,float value,float min,float max,float step,FloatSetter setter) {
        TextView label=new TextView(this);
        label.setText(String.format(Locale.ROOT,"%s: %.2f",name,value));
        panel.addView(label);
        SeekBar bar=new androidx.appcompat.widget.AppCompatSeekBar(this);
        bar.setMax(Math.round((max-min)/step)); bar.setProgress(Math.round((value-min)/step));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s,int progress,boolean user) {
                float v=min+progress*step; setter.set(v);
                label.setText(String.format(Locale.ROOT,"%s: %.2f",name,v));
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        panel.addView(bar);
    }
    private void editProfile() {openSettings(1);}
    private View readingSettingsContent() {
        Profile p=Profile.load(prefs,active);
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)reader.dp(16); panel.setPadding(pad,pad,pad,pad);
        scroll.addView(panel);
        EditText name=new androidx.appcompat.widget.AppCompatEditText(this); name.setSingleLine(true); name.setText(p.name); panel.addView(name);
        TextView colorLabel=new TextView(this); colorLabel.setText(tr("Jednolity kolor tła (#RRGGBB)","Solid background color (#RRGGBB)")); panel.addView(colorLabel);
        EditText color=new androidx.appcompat.widget.AppCompatEditText(this); color.setSingleLine(true);
        color.setText(String.format(Locale.ROOT,"#%06X",p.bg & 0xffffff)); panel.addView(color);
        LinearLayout colors=new LinearLayout(this);
        for(int c:new int[]{Color.WHITE,0xffe7d9b8,0xffafc3b0,0xff777777,Color.BLACK}) {
            Button button=new MaterialButton(this); button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(c));
            button.setContentDescription(String.format(Locale.ROOT,"#%06X",c & 0xffffff));
            button.setOnClickListener(v->color.setText(String.format(Locale.ROOT,"#%06X",c & 0xffffff)));
            colors.addView(button,new LinearLayout.LayoutParams(0,(int)reader.dp(42),1));
        }
        panel.addView(colors);
        TextView familyLabel=new TextView(this);familyLabel.setText(UiLanguage.tr("Krój czcionki","Font family"));panel.addView(familyLabel);
        Spinner family=new Spinner(this);
        ArrayAdapter<String> families=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,ReaderFonts.labels());
        families.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        family.setAdapter(families);family.setSelection(ReaderFonts.index(p.font),false);panel.addView(family);
        TextView fontSample=new TextView(this);fontSample.setText(tr("Aa Bb Cc — Zażółć gęślą jaźń","Aa Bb Cc — The quick brown fox"));fontSample.setTextSize(p.size);fontSample.setTypeface(ReaderFonts.face(p.font));panel.addView(fontSample);
        family.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){p.font=ReaderFonts.IDS[pos];fontSample.setTypeface(ReaderFonts.face(p.font));}
            public void onNothingSelected(AdapterView<?> parent){}
        });
        graySlider(panel,p);
        slider(panel,tr("Wielkość fontu (sp)","Font size (sp)"),p.size,12,40,.25f,v->p.size=v);
        slider(panel,tr("Odstęp słów (dp)","Word spacing (dp)"),p.words,-2,12,.5f,v->p.words=v);
        slider(panel,tr("Kerning / odstęp liter (% em)","Kerning / letter spacing (% em)"),p.letters,-4,12,1,v->p.letters=v);
        slider(panel,tr("Interlinia (×)","Line spacing (×)"),p.line,1,2.5f,.05f,v->p.line=v);
        slider(panel,tr("Dodatkowy odstęp akapitów (%)","Extra paragraph spacing (%)"),p.paragraph,0,100,5,v->p.paragraph=v);
        slider(panel,tr("Margines lewy (dp)","Left margin (dp)"),p.left,0,48,1,v->p.left=v);
        slider(panel,tr("Margines prawy (dp)","Right margin (dp)"),p.right,0,48,1,v->p.right=v);
        slider(panel,tr("Margines górny (dp)","Top margin (dp)"),p.top,0,48,1,v->p.top=v);
        slider(panel,tr("Margines dolny (dp)","Bottom margin (dp)"),p.bottom,0,48,1,v->p.bottom=v);
        slider(panel,tr("Odstęp od aparatu (dp)","Camera cutout clearance (dp)"),p.clearance,0,20,.5f,v->p.clearance=v);
        slider(panel,tr("Rozmiar otworu aparatu (%)","Camera cutout size (%)"),p.cutoutScale,50,100,1,v->p.cutoutScale=v);
        CheckBox justify=new CheckBox(this); justify.setText(tr("Justowanie","Justify")); justify.setChecked(p.justify); panel.addView(justify);
        CheckBox sim=new CheckBox(this);sim.setText(tr("Symulacja wycięcia aparatu","Camera cutout simulation"));sim.setChecked(simulate);panel.addView(sim);
        Button save=new MaterialButton(this);save.setText(tr("Zapisz ustawienia profilu","Save profile settings"));panel.addView(save);
        save.setOnClickListener(v->{
            String rgb=color.getText().toString().trim();
            if(!rgb.matches("#[0-9a-fA-F]{6}")) { color.setError(tr("Wpisz #RRGGBB","Enter #RRGGBB")); return; }
            p.bg=Color.parseColor(rgb);p.name=name.getText().toString().trim();
            if(p.name.isEmpty())p.name=tr("Profil ","Profile ")+(active+1);
            p.justify=justify.isChecked();p.save(prefs,active);
            simulate=sim.isChecked();prefs.edit().putBoolean("simulate",simulate).apply();
            reader.setProfile(p);reader.setSimulate(simulate);
            Toast.makeText(this,tr("Zapisano profil","Profile saved"),Toast.LENGTH_SHORT).show();
        });
        return scroll;
    }
    @Override protected void onDestroy() {
        if(currentActivity==this)currentActivity=null;
        ttsUi.removeCallbacks(ttsTick);
        clearSettingsBody();
        audioDialogRefresh=null;
        if(syncStop!=null)WhisperJobs.cancel(syncStop);
        if(syncDialog!=null)syncDialog.dismiss();
        if(isFinishing()&&!isChangingConfigurations())WhisperJobs.shutdownModel();
        if(audio!=null)audio.setListener(null);
        if(audioBound)unbindService(audioConnection);
        io.shutdown();super.onDestroy();
    }
}
