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
    private TextView progressLabel;
    private String lastSearch="";
    private int searchOffset=-1;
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
        toolbarIcon(R.drawable.ic_open,"Otwórz książkę",this::openBook,null,false);
        toolbarIcon(R.drawable.ic_profile,"Zmień profil",this::chooseProfile,this::editProfile,false);
        toolbarIcon(R.drawable.ic_smaller,"Mniejsza czcionka",()->changeFont(-1),null,false);
        toolbarIcon(R.drawable.ic_larger,"Większa czcionka",()->changeFont(1),null,false);
        toolbarIcon(R.drawable.ic_search,"Szukaj w tekście",this::searchDialog,null,false);
        toolbarIcon(R.drawable.ic_position,"Przejdź do pozycji",this::positionDialog,this::moreMenu,true);
        root.addView(toolbar,new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,Math.round(reader.dp(56))));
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
        reader.setBook(DEMO,0);
        applyScreenMode();
        File file=new File(getFilesDir(),"book.txt");
        if(file.exists()) loadSaved(file);
        else reader.setBook(DEMO,prefs.getInt("offset",0));
    }
    private void toolbarIcon(int res,String description,Runnable action,Runnable longAction,boolean progress) {
        LinearLayout cell=new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(android.view.Gravity.CENTER);
        cell.setContentDescription(description);
        cell.setTooltipText(description);
        android.util.TypedValue selectable=new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground,selectable,true);
        cell.setBackgroundResource(selectable.resourceId);
        cell.setClickable(true); cell.setFocusable(true);
        ImageView image=new ImageView(this);
        image.setImageResource(res);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(image,new LinearLayout.LayoutParams(Math.round(reader.dp(24)),Math.round(reader.dp(24))));
        if(progress) {
            progressLabel=new TextView(this);
            progressLabel.setTextColor(0xff222222);
            progressLabel.setTextSize(10);
            progressLabel.setMaxLines(2);
            progressLabel.setGravity(android.view.Gravity.CENTER);
            progressLabel.setIncludeFontPadding(false);
            progressLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(progressLabel,new LinearLayout.LayoutParams(-1,-2));
            progressLabel.setText("0,0%\nstr. …");
        }
        cell.setOnClickListener(v->action.run());
        if(longAction!=null) cell.setOnLongClickListener(v->{longAction.run();return true;});
        toolbar.addView(cell,new LinearLayout.LayoutParams(0,-1,1f));
    }
    private void updateProgress() {
        if(progressLabel==null||reader==null) return;
        String value=String.format(new Locale("pl"),"%.1f%%",reader.progressPercent());
        String page=reader.pageLabel();
        progressLabel.setText(value+"\nstr. "+page);
        ((View)progressLabel.getParent()).setContentDescription("Przejdź do pozycji. Postęp "+value+", strona "+page);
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
    private void changeFont(int delta) {
        if(loading) return;
        Profile p=Profile.load(prefs,active);
        p.size=Math.max(12,Math.min(40,p.size+delta));
        p.save(prefs,active);
        reader.setProfile(p);
        updateProgress();
    }
    private void positionDialog() {
        if(loading||reader.length()==0) return;
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(reader.dp(16));panel.setPadding(pad,pad,pad,pad);
        TextView hint=new TextView(this); hint.setText("Pozycja w książce (0–100%)");
        panel.addView(hint);
        EditText input=new EditText(this);
        input.setSingleLine(true); input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER|android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setText(String.format(Locale.ROOT,"%.1f",reader.progressPercent()));
        panel.addView(input);
        SeekBar seek=new SeekBar(this);seek.setMax(1000);
        seek.setProgress((int)Math.round(reader.progressPercent()*10));
        panel.addView(seek);
        TextView pageHint=new TextView(this);pageHint.setText(reader.pageHint());panel.addView(pageHint);
        EditText pageInput=new EditText(this);pageInput.setSingleLine(true);pageInput.setHint("Numer strony");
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
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Przejdź do pozycji").setView(panel)
                .setNegativeButton("Anuluj",null).setNeutralButton("Strona",null).setPositiveButton("%",null).create();
        d.setOnShowListener(v->{
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->{
                if(!reader.jumpPage(pageInput.getText().toString())){pageInput.setError("Brak strony lub indeks jeszcze się oblicza");pageHint.setText(reader.pageHint());return;}
                searchOffset=-1;controlsVisible=false;applyScreenMode();d.dismiss();
            });
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
            try {
                double percent=Double.parseDouble(input.getText().toString().trim().replace(',','.'));
                if(!Double.isFinite(percent)||percent<0||percent>100)throw new NumberFormatException();
                searchOffset=-1;reader.jumpPercent(percent);
                controlsVisible=false;applyScreenMode();d.dismiss();
            } catch(NumberFormatException ex){input.setError("Podaj liczbę od 0 do 100");}
        });});
        d.show();
    }
    private void searchDialog() {
        if(loading||reader.length()==0)return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(reader.dp(16));panel.setPadding(pad,pad,pad,pad);
        EditText input=new EditText(this);input.setSingleLine(true);
        input.setHint("Słowo lub fraza");input.setText(lastSearch);panel.addView(input);
        TextView result=new TextView(this);panel.addView(result);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Szukaj w książce").setView(panel)
                .setNegativeButton("Zamknij",null).setNeutralButton("Wstecz",null)
                .setPositiveButton("Dalej",null).create();
        java.util.function.Consumer<Boolean> find=forward->{
            String query=input.getText().toString().trim();
            if(query.isEmpty()){input.setError("Wpisz szukaną frazę");return;}
            if(!query.equals(lastSearch)){searchOffset=-1;lastSearch=query;}
            int from=searchOffset<0?reader.getAnchor():searchOffset+(forward?1:-1);
            int found=reader.findText(query,from,forward);
            if(found<0){result.setText("Nie znaleziono frazy w książce.");return;}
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
    private void applyScreenMode() {
        if(root==null) return;
        toolbar.setVisibility(controlsVisible?View.VISIBLE:View.GONE);
        updateProgress();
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
        root.post(this::updatePageReference);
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
    @Override public void position(int offset) { prefs.edit().putInt("offset",offset).apply(); updateProgress(); }
    @Override public void word(String word,int start,int end) {
        Toast.makeText(this,word+" ["+start+"–"+end+")",Toast.LENGTH_SHORT).show();
    }
    private void loadSaved(File file) {
        loading=true;
        int pos=prefs.getInt("offset",0);
        io.execute(() -> {
            try {
                String s=decode(Files.readAllBytes(file.toPath()));
                java.util.List<BookPages.Mark> marks=BookPages.load(new File(getFilesDir(),"book.pages"),s);
                runOnUiThread(() -> { if(!isDestroyed()){ reader.setBook(s,pos,marks); loading=false; updateProgress(); } });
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
        new AlertDialog.Builder(this).setTitle("eBookAudioReader 0.3.2").setItems(items,(d,i)-> {
            switch(i) {
                case 0 -> { simulate=!simulate; prefs.edit().putBoolean("simulate",simulate).apply();
                    reader.setSimulate(simulate); }
                case 1 -> new AlertDialog.Builder(this).setMessage("Zastąpić aktualny tekst przykładem?")
                    .setNegativeButton("Anuluj",null).setPositiveButton("Tak",(a,b)->{
                        new File(getFilesDir(),"book.txt").delete(); new File(getFilesDir(),"book.pages").delete(); searchOffset=-1; lastSearch=""; reader.setBook(DEMO,0); position(0);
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
                BookPages.Book book=BookImporter.readBook(source,filename);
                String s=book.text();
                File pageTmp=new File(getFilesDir(),"book.pages.tmp");
                BookPages.save(pageTmp,book);
                Files.write(tmp.toPath(),s.getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(),new File(getFilesDir(),"book.txt").toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Files.move(pageTmp.toPath(),new File(getFilesDir(),"book.pages").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                runOnUiThread(() -> { if(!isDestroyed()) {
                    searchOffset=-1; lastSearch=""; reader.setBook(s,0,book.marks()); position(0); loading=false; controlsVisible=false; applyScreenMode();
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
        }).setNeutralButton("Edytuj profil",(d,i)->editProfile()).setNegativeButton("Anuluj",null).show();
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
        slider(panel,"Odstęp od aparatu (dp)",p.clearance,0,20,.5f,v->p.clearance=v);
        slider(panel,"Rozmiar otworu aparatu (%)",p.cutoutScale,50,100,1,v->p.cutoutScale=v);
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
