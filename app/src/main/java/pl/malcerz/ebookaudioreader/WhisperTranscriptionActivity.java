package pl.malcerz.ebookaudioreader;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.whispercpp.java.whisper.WhisperLib;

public final class WhisperTranscriptionActivity extends Activity {
    private static final ExecutorService WORKER=Executors.newSingleThreadExecutor();
    private final AtomicBoolean stop=new AtomicBoolean();
    private boolean running;
    private Button current,all,cancel,model;
    private TextView status,preview,modelLabel;
    private ProgressBar progress;
    private String key,folder,uri,name;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        key=getIntent().getStringExtra("book");folder=getIntent().getStringExtra("folder");
        uri=getIntent().getStringExtra("uri");name=getIntent().getStringExtra("name");
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int p=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(p,p,p,p);scroll.addView(panel);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
            });scroll.requestApplyInsets();
        }
        TextView title=new TextView(this);title.setText("Whisper – transkrypcja audiobooka");title.setTextSize(22);panel.addView(title);
        modelLabel=new TextView(this);panel.addView(modelLabel);
        model=button(panel,"Wybierz model",()->startActivity(new Intent(this,WhisperSettingsActivity.class)));
        current=button(panel,"Transkrybuj aktualny plik",()->start(false));
        all=button(panel,"Transkrybuj cały folder",()->start(true));
        cancel=button(panel,"Anuluj",this::cancel);cancel.setEnabled(false);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);panel.addView(progress);
        status=new TextView(this);status.setText("Gotowy. Plik: "+name+"\nTranskrypcja lokalna, język polski. Zostaw ekran otwarty.");panel.addView(status);
        preview=new TextView(this);preview.setTextIsSelectable(true);panel.addView(preview);refresh();
    }
    private Button button(LinearLayout panel,String label,Runnable action){
        Button b=new Button(this);b.setText(label);b.setOnClickListener(v->action.run());panel.addView(b);return b;
    }
    @Override protected void onResume(){super.onResume();if(modelLabel!=null)refresh();}
    private void refresh(){
        android.content.SharedPreferences prefs=getSharedPreferences("whisper",MODE_PRIVATE);
        boolean has=!prefs.getString("model_uri","").isEmpty();
        modelLabel.setText("Model: "+prefs.getString("model_name","nie wybrano"));
        model.setEnabled(!running);current.setEnabled(!running&&has&&uri!=null&&!uri.isEmpty());
        all.setEnabled(!running&&has&&folder!=null&&!folder.isEmpty());cancel.setEnabled(running);
    }
    private void start(boolean entire){
        if(running)return;
        String m=getSharedPreferences("whisper",MODE_PRIVATE).getString("model_uri","");
        if(m.isEmpty()||key==null)return;
        running=true;stop.set(false);refresh();preview.setText("");progress.setProgress(0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);status.setText("Przygotowanie…");
        WORKER.execute(()->{
            try{
                if(stop.get())return;
                List<AudiobookService.Track> tracks=entire?AudiobookService.scanTracks(getApplicationContext(),Uri.parse(folder)):
                    Collections.singletonList(new AudiobookService.Track(name,Uri.parse(uri)));
                if(tracks.isEmpty())throw new java.io.IOException("Brak plików audio");
                WhisperEngine.run(getApplicationContext(),key,Uri.parse(m),tracks,stop,(message,p,text)->runOnUiThread(()->{
                    if(isDestroyed())return;status.setText(message);progress.setIndeterminate(p<0);
                    if(p>=0)progress.setProgress(p);if(text!=null)preview.setText(text);
                }));
            }catch(Throwable e){runOnUiThread(()->{if(!isDestroyed())status.setText(stop.get()?"Anulowano. Ukończone pliki zachowane.":"Błąd Whisper: "+e.getMessage());});}
            finally{runOnUiThread(()->{if(!isDestroyed()){running=false;progress.setIndeterminate(false);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);refresh();}});}
        });
    }
    private void cancel(){stop.set(true);try{WhisperLib.setAbortRequested(true);}catch(Throwable ignored){}status.setText("Anulowanie…");cancel.setEnabled(false);}
    @Override public void onBackPressed(){if(running)new AlertDialog.Builder(this).setMessage("Przerwać transkrypcję? Ukończone pliki pozostaną zapisane.")
        .setNegativeButton("Kontynuuj",null).setPositiveButton("Przerwij",(d,i)->{cancel();finish();}).show();else super.onBackPressed();}
    @Override protected void onDestroy(){if(running){stop.set(true);try{WhisperLib.setAbortRequested(true);}catch(Throwable ignored){}}super.onDestroy();}
}
