package pl.malcerz.ebookaudioreader;

import android.app.Activity;
import android.app.AlertDialog;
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

public final class MainActivity extends Activity implements ReaderView.Listener {
    private static final int OPEN=42, LIMIT=BookImporter.MAX_FILE;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private ReaderView reader;
    private LinearLayout root, toolbar;
    private boolean controlsVisible;
    private int active;
    private boolean simulate, loading;
    private static final String DEMO=repeatDemo("To jest przykładowy tekst, który powinien opływać wycięcie aparatu w ekranie. "
        +"Po lewej i po prawej stronie otworu pozostają niezależne fragmenty tego samego wiersza. "
        +"Kolejne wiersze wykorzystują całą dostępną szerokość. Zażółć gęślą jaźń.\n\n"
        +"Dotknij dolnych 20% ekranu, aby przejść dalej, lub górnych 20%, aby wrócić. Przesuń palcem pionowo, aby przewinąć tekst. Dotknij środka, aby pokazać lub schować pasek menu. "
        +"Przytrzymaj słowo, aby zobaczyć jego pozycję w tekście.\n\n");
    private static String repeatDemo(String sample) {
        StringBuilder b = new StringBuilder(sample.length()*35);
        for (int i=0; i<35; i++) b.append(sample);
        return b.toString();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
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
        root.setBackgroundColor(0xffeeeeee);
        root.addView(reader,new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,0,1f));
        toolbar=new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(0xffeeeeee);
        toolbar.setElevation(reader.dp(2));
        toolbarButton("Otwórz",this::openBook);
        toolbarButton("Profil",this::chooseProfile);
        toolbarButton("Ustawienia",this::editProfile);
        toolbarButton("Więcej",this::moreMenu);
        root.addView(toolbar,new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,Math.round(reader.dp(52))));
        root.setOnApplyWindowInsetsListener((v,insets)->{
            applyInsets(insets);
            return insets;
        });
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) getWindow().setNavigationBarContrastEnforced(true);
        setContentView(root);
        reader.setProfile(Profile.load(prefs,active));
        reader.setSimulate(simulate);
        reader.setBook(DEMO,0);
        applyScreenMode();
        File file=new File(getFilesDir(),"book.txt");
        if(file.exists()) loadSaved(file);
        else reader.setBook(DEMO,prefs.getInt("offset",0));
    }
    private void toolbarButton(String text,Runnable action) {
        Button b=new Button(this,null,android.R.attr.borderlessButtonStyle);
        b.setText(text); b.setTextColor(0xff222222); b.setAllCaps(false);
        b.setTextSize(13); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(0,0,0,0);
        b.setOnClickListener(v->action.run());
        toolbar.addView(b,new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT,1f));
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
    private void applyScreenMode() {
        if(root==null) return;
        toolbar.setVisibility(controlsVisible?View.VISIBLE:View.GONE);
        if(Build.VERSION.SDK_INT>=30) {
            WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null) {
                c.setSystemBarsBehavior(controlsVisible
                        ?WindowInsetsController.BEHAVIOR_DEFAULT
                        :WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if(controlsVisible) {
                    c.setSystemBarsAppearance(
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                    c.show(WindowInsets.Type.systemBars());
                } else c.hide(WindowInsets.Type.systemBars());
            }
        } else {
            int layout=View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            getWindow().getDecorView().setSystemUiVisibility(controlsVisible
                ?layout|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                :layout|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
        applyInsets(root.getRootWindowInsets());
        root.requestApplyInsets();
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus && root!=null) applyScreenMode();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("controlsVisible",controlsVisible);
        super.onSaveInstanceState(state);
    }
    @Override public void onBackPressed() {
        if(controlsVisible) { controlsVisible=false; applyScreenMode(); }
        else super.onBackPressed();
    }
    @Override public void position(int offset) { prefs.edit().putInt("offset",offset).apply(); }
    @Override public void word(String word,int start,int end) {
        Toast.makeText(this,word+" ["+start+"–"+end+")",Toast.LENGTH_SHORT).show();
    }
    private void loadSaved(File file) {
        loading=true;
        int pos=prefs.getInt("offset",0);
        io.execute(() -> {
            try {
                String s=decode(Files.readAllBytes(file.toPath()));
                runOnUiThread(() -> { if(!isDestroyed()){ reader.setBook(s,pos); loading=false; } });
            } catch(Exception e) { error(e); }
        });
    }
    private static String decode(byte[] bytes) throws Exception {
        String s=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        if(s.startsWith("\ufeff")) s=s.substring(1);
        s=s.replace("\r\n","\n").replace('\r','\n');
        if(s.trim().isEmpty()) throw new IOException("Plik nie zawiera tekstu.");
        return s;
    }
    private void error(Exception e) {
        runOnUiThread(() -> {
            if(!isDestroyed()) {
                loading=false;
                new AlertDialog.Builder(this).setTitle("Nie można otworzyć pliku")
                    .setMessage(e.getMessage()).setPositiveButton("OK",null).show();
            }
        });
    }
    @Override public void menu() {
        if(loading) { Toast.makeText(this,"Wczytywanie tekstu",Toast.LENGTH_SHORT).show(); return; }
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
    private void moreMenu() {
        if(loading) return;
        String[] items={simulate?"Wyłącz symulację aparatu":"Włącz symulację aparatu",
                "Wróć do tekstu testowego","Pozycja: "+reader.getAnchor()+" / "+reader.length(),
                "Pełny ekran"};
        new AlertDialog.Builder(this).setTitle("eBookAudioReader 0.3.0").setItems(items,(d,i)-> {
            switch(i) {
                case 0 -> { simulate=!simulate; prefs.edit().putBoolean("simulate",simulate).apply();
                    reader.setSimulate(simulate); }
                case 1 -> new AlertDialog.Builder(this).setMessage("Zastąpić aktualny tekst przykładem?")
                    .setNegativeButton("Anuluj",null).setPositiveButton("Tak",(a,b)->{
                        new File(getFilesDir(),"book.txt").delete(); reader.setBook(DEMO,0); position(0);
                        controlsVisible=false; applyScreenMode();
                    }).show();
                case 3 -> { controlsVisible=false; applyScreenMode(); }
                default -> {}
            }
        }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=OPEN || result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData(); loading=true;
        String name=displayName(uri);
        if(name.isEmpty() && "text/plain".equals(getContentResolver().getType(uri))) name="book.txt";
        final String filename=name;
        io.execute(() -> {
            File tmp=new File(getFilesDir(),"book.tmp");
            File source=new File(getCacheDir(),"import.tmp");
            try(InputStream in=getContentResolver().openInputStream(uri);
                OutputStream out=new FileOutputStream(source)) {
                if(in==null) throw new IOException("Brak dostępu do pliku.");
                byte[] buf=new byte[32768]; int n,total=0;
                while((n=in.read(buf))!=-1) {
                    if(total+n>LIMIT) throw new IOException("Limit pliku: 64 MiB.");
                    total+=n;
                    out.write(buf,0,n);
                }
                out.flush();
                String s=BookImporter.read(source,filename);
                Files.write(tmp.toPath(),s.getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(),new File(getFilesDir(),"book.txt").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                runOnUiThread(() -> { if(!isDestroyed()) {
                    reader.setBook(s,0); position(0); loading=false; controlsVisible=false; applyScreenMode();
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
        sample.setText("Zażółć gęślą jaźń – przykładowy tekst");
        sample.setTextSize(20);
        sample.setPadding(12,12,12,12);
        sample.setBackgroundColor(p.bg);
        SeekBar bar=new SeekBar(this);
        bar.setMax(255); bar.setProgress(p.gray);
        bar.setContentDescription("Odcień szarości tekstu od 0 do 255");
        Runnable update=()->{
            label.setText("Szarość tekstu: "+p.gray+" / 255 (0 czarny, 255 biały)");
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
        new AlertDialog.Builder(this).setTitle("Profil").setSingleChoiceItems(names,active,(d,i)-> {
            active=i; prefs.edit().putInt("active",active).apply();
            reader.setProfile(Profile.load(prefs,active)); d.dismiss();
        }).setNegativeButton("Anuluj",null).show();
    }
    private interface FloatSetter { void set(float value); }
    private void slider(LinearLayout panel,String name,float value,float min,float max,float step,FloatSetter setter) {
        TextView label=new TextView(this);
        label.setText(String.format(Locale.ROOT,"%s: %.2f",name,value));
        panel.addView(label);
        SeekBar bar=new SeekBar(this);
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
    private void editProfile() {
        Profile p=Profile.load(prefs,active);
        ScrollView scroll=new ScrollView(this);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)reader.dp(16); panel.setPadding(pad,pad,pad,pad);
        scroll.addView(panel);
        EditText name=new EditText(this); name.setSingleLine(true); name.setText(p.name); panel.addView(name);
        TextView colorLabel=new TextView(this); colorLabel.setText("Jednolity kolor tła (#RRGGBB)"); panel.addView(colorLabel);
        EditText color=new EditText(this); color.setSingleLine(true);
        color.setText(String.format(Locale.ROOT,"#%06X",p.bg & 0xffffff)); panel.addView(color);
        LinearLayout colors=new LinearLayout(this);
        for(int c:new int[]{Color.WHITE,0xffe7d9b8,0xffafc3b0,0xff777777,Color.BLACK}) {
            Button button=new Button(this); button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(c));
            button.setContentDescription(String.format(Locale.ROOT,"#%06X",c & 0xffffff));
            button.setOnClickListener(v->color.setText(String.format(Locale.ROOT,"#%06X",c & 0xffffff)));
            colors.addView(button,new LinearLayout.LayoutParams(0,(int)reader.dp(42),1));
        }
        panel.addView(colors);
        graySlider(panel,p);
        slider(panel,"Wielkość fontu (sp)",p.size,12,40,1,v->p.size=v);
        slider(panel,"Odstęp słów (dp)",p.words,-2,12,.5f,v->p.words=v);
        slider(panel,"Odstęp liter (% em)",p.letters,-4,12,1,v->p.letters=v);
        slider(panel,"Interlinia (×)",p.line,1,2.5f,.05f,v->p.line=v);
        slider(panel,"Margines lewy (dp)",p.left,0,48,1,v->p.left=v);
        slider(panel,"Margines prawy (dp)",p.right,0,48,1,v->p.right=v);
        slider(panel,"Margines górny (dp)",p.top,0,48,1,v->p.top=v);
        slider(panel,"Margines dolny (dp)",p.bottom,0,48,1,v->p.bottom=v);
        slider(panel,"Odstęp od aparatu (dp)",p.clearance,0,20,1,v->p.clearance=v);
        CheckBox justify=new CheckBox(this); justify.setText("Justowanie"); justify.setChecked(p.justify); panel.addView(justify);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Ustawienia profilu").setView(scroll)
                .setNegativeButton("Anuluj",null).setPositiveButton("Zapisz",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String rgb=color.getText().toString().trim();
            if(!rgb.matches("#[0-9a-fA-F]{6}")) { color.setError("Wpisz #RRGGBB"); return; }
            p.bg=Color.parseColor(rgb); p.name=name.getText().toString().trim();
            if(p.name.isEmpty()) p.name="Profil "+(active+1);
            p.justify=justify.isChecked(); p.save(prefs,active); reader.setProfile(p); dialog.dismiss();
        }));
        dialog.show();
    }
    @Override protected void onDestroy() { io.shutdown(); super.onDestroy(); }
}
