package pl.malcerz.ebookaudioreader;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;
import android.app.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.button.MaterialButton;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.widget.*;
import java.io.*;

public final class WhisperSettingsActivity extends AppCompatActivity {
    private static final int PICK=91;
    private SharedPreferences prefs;
    private TextView current;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);DynamicColors.applyToActivityIfAvailable(this);prefs=getSharedPreferences("whisper",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);int p=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(p,p,p,p);
        scroll.addView(panel);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
            });scroll.requestApplyInsets();
        }
        TextView title=new TextView(this);title.setText(tr("Whisper – wybór modelu","Whisper – model selection"));title.setTextSize(22);panel.addView(title);
        current=new TextView(this);current.setTextSize(16);panel.addView(current);refresh();
        Button pick=new MaterialButton(this);pick.setText(tr("Wybierz lokalny model .bin","Choose local .bin model"));panel.addView(pick);
        pick.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,PICK);});
        TextView info=new TextView(this);
        info.setText(tr("Zalecany model: ggml-small-q8_0.bin (wielojęzyczny). Możesz wskazać plik używany w WhisperLive, jeżeli jest dostępny w pamięci współdzielonej. Model jest kopiowany do prywatnego cache aplikacji przy pierwszym użyciu (bez pobierania), a następnie ładowany w tle przy starcie czytnika i przechowywany w RAM do zamknięcia aplikacji.\n\nSynchronizacja i kalibracja korzystają ze wspólnego modelu.","Recommended model: ggml-small-q8_0.bin (multilingual). You can select the file used by WhisperLive if it is in shared storage. The model is copied to the private app cache on first use (without downloading), then loaded in the background when the reader starts and kept in RAM until the app closes.\n\nSynchronization and calibration share the model."));
        panel.addView(info);
        Button clear=new MaterialButton(this);clear.setText(tr("Usuń wybór modelu","Clear model selection"));panel.addView(clear);
        clear.setOnClickListener(v->{String old=prefs.getString("model_uri","");prefs.edit().remove("model_uri").remove("model_name").apply();release(old);refresh();WhisperJobs.preload(this);});
        Button back=new MaterialButton(this);back.setText(tr("Wróć","Back"));panel.addView(back);back.setOnClickListener(v->finish());
    }
    private void release(String old){
        if(old.isEmpty())return;
        try{getContentResolver().releasePersistableUriPermission(Uri.parse(old),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
    }
    private void refresh(){current.setText(tr("Wybrany model: ","Selected model: ")+prefs.getString("model_name",tr("nie wybrano","not selected")));}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();String name=uri.getLastPathSegment();
        try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);
        }catch(Exception ignored){}
        if(name==null||!name.toLowerCase(java.util.Locale.ROOT).endsWith(".bin")){
            Toast.makeText(this,tr("Wybierz plik modelu Whisper .bin","Select a Whisper .bin model file"),Toast.LENGTH_LONG).show();return;
        }
        try(InputStream in=getContentResolver().openInputStream(uri)){
            if(in==null)throw new IOException(tr("Brak dostępu","Access denied"));
            byte[] magic=new byte[4];new DataInputStream(in).readFully(magic);
            // whisper.cpp GGML models use the little-endian 0x67676d6c magic.
            if(!java.util.Arrays.equals(magic,new byte[]{0x6c,0x6d,0x67,0x67}))throw new IOException(tr("To nie jest model Whisper GGML (.bin)","This is not a Whisper GGML (.bin) model"));
            getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String old=prefs.getString("model_uri","");
            prefs.edit().putString("model_uri",uri.toString()).putString("model_name",name).apply();
            if(!old.equals(uri.toString()))release(old);refresh();WhisperJobs.preload(this);
        }catch(Exception e){Toast.makeText(this,tr("Nie można zapisać wyboru: ","Cannot save selection: ")+e.getMessage(),Toast.LENGTH_LONG).show();}
    }
}
