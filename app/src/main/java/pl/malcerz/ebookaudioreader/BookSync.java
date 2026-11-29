package pl.malcerz.ebookaudioreader;
import android.content.*;
import android.net.Uri;
import com.whispercpp.java.whisper.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

final class BookSync {
    interface Update {void report(String message);}
    record Result(int offset,int track,long ms,String phrase){}
    record Anchor(int offset,long time){}
    record Spoken(String text,long start,long end){}
    static final int MAX_ATTEMPTS=24;
    private static final long WINDOW=12000;
    private final Context context;private final SyncMatcher matcher;private final SyncTimeline timeline;
    private final AtomicBoolean stop;private final Update update;private final File dir;
    private final ArrayList<Anchor> anchors=new ArrayList<>();
    private final Set<String> tried=new HashSet<>();
    private final Uri model;private WhisperContext whisper;
    private BookSync(Context c,String key,String text,List<AudiobookService.Track> tracks,Uri model,AtomicBoolean stop,Update u)throws Exception{
        context=c;this.stop=stop;update=u;this.model=model;matcher=new SyncMatcher(text);
        update.report("Odczyt długości wszystkich plików audio…");timeline=new SyncTimeline(c,tracks,stop);
        dir=new File(c.getFilesDir(),"sync/"+WhisperEngine.hash(key+":"+timeline.identity+":"+model+":"+modelMetadata(c,model)));
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Nie można zapisać synchronizacji");
        loadAnchors();
    }
    static Result run(Context c,String key,String text,int offset,int pageEnd,List<AudiobookService.Track> tracks,
                      int track,long ms,Uri model,boolean toAudio,AtomicBoolean stop,Update update)throws Exception{
        BookSync s=new BookSync(c,key,text,tracks,model,stop,update);
        try{return toAudio?s.toAudio(offset,pageEnd):s.toText(s.timeline.absolute(track,ms));}
        finally{if(s.whisper!=null)s.whisper.close();}
    }
    private void check()throws InterruptedException{if(stop.get())throw new InterruptedException("Anulowano");}
    private void ensureModel()throws Exception{
        if(whisper!=null)return;
        check();File modelFile=ModelCache.ensure(context,model,stop,(p,s)->update.report(s));
        check();update.report("Wczytywanie modelu Whisper…");
        whisper=WhisperContext.create(modelFile.getAbsolutePath());check();
    }
    private static String modelMetadata(Context c,Uri uri){
        try(android.database.Cursor cur=c.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE,android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED},null,null,null)){
            if(cur!=null&&cur.moveToFirst())return cur.getLong(0)+":"+cur.getLong(1);
        }catch(Exception ignored){}
        return "unknown";
    }
    private long clamp(long at){return Math.max(0,Math.min(timeline.total()-1,at));}
    private long windowStart(SyncTimeline.Position p){
        long duration=timeline.starts[p.track()+1]-timeline.starts[p.track()];
        return Math.max(0,Math.min(p.ms(),Math.max(0,duration-WINDOW)))/1000*1000;
    }
    private String probeId(long absolute){
        SyncTimeline.Position p=timeline.locate(clamp(absolute));return p.track()+"-"+windowStart(p);
    }
    private List<Spoken> probe(long absolute)throws Exception{
        check();SyncTimeline.Position p=timeline.locate(absolute);
        long start=windowStart(p);
        String id=p.track()+"-"+start;
        if(!tried.add(id))return Collections.emptyList();
        File file=new File(dir,id+".json");
        if(file.isFile()){
            try{
                JSONArray a=new JSONArray(new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8));
                ArrayList<Spoken> list=new ArrayList<>();
                for(int i=0;i<a.length();i++){JSONArray row=a.getJSONArray(i);list.add(new Spoken(row.getString(0),row.getLong(1),row.getLong(2)));}
                return list;
            }catch(Exception e){file.delete();}
        }
        ensureModel();check();
        ImportedAudioDecoder.Window window=ImportedAudioDecoder.window(context,timeline.tracks.get(p.track()).uri(),start,WINDOW,stop);
        ArrayList<Spoken> words=new ArrayList<>();
        if(window.samples().length>=1600){
            long base=timeline.starts[p.track()]+window.startMs();
            long end=Math.min(timeline.starts[p.track()+1],base+window.samples().length/16);
            List<WhisperSegment> segments=whisper.transcribe(window.samples(),"pl");check();
            for(WhisperSegment segment:segments)for(WhisperWord w:segment.getWords()){
                long a=Math.max(base,base+w.getStart()*10),b=Math.min(end,base+w.getEnd()*10);
                if(b<=a)continue;
                for(SyncMatcher.Word token:SyncMatcher.tokenize(w.getText()))words.add(new Spoken(token.text(),a,b));
            }
        }
        JSONArray arr=new JSONArray();
        for(Spoken w:words)arr.put(new JSONArray().put(w.text()).put(w.start()).put(w.end()));
        check();atomic(file,arr.toString());return words;
    }
    private SyncMatcher.Hit match(List<Spoken> spoken,int expected){
        ArrayList<String> words=new ArrayList<>();for(Spoken w:spoken)words.add(w.text());
        return matcher.find(words,expected);
    }
    private Result result(int word,long time,String phrase){
        SyncTimeline.Position p=timeline.locate(time);
        return new Result(matcher.book.get(word).offset(),p.track(),p.ms(),phrase);
    }
    private Result toText(long absolute)throws Exception{
        int expected=(int)(matcher.textLength*(absolute/(double)timeline.total()));
        long[] offsets={-4000,0,-8000,4000,-12000,8000};
        for(int i=0;i<offsets.length;i++){
            check();update.report("Słuchanie → czytanie: próba "+(i+1)+"/"+offsets.length);
            List<Spoken> words=probe(Math.max(0,absolute+offsets[i]));
            SyncMatcher.Hit h=match(words,expected);if(h==null)continue;
            remember(h,words);
            // Do not jump to a remote phrase if the current time falls outside the verified run.
            int nearest=-1;long distance=Long.MAX_VALUE;
            for(int j=0;j<h.length();j++){
                Spoken w=words.get(h.audioWord()+j);
                long delta=absolute<w.start()?w.start()-absolute:absolute>w.end()?absolute-w.end():0;
                if(delta<distance){distance=delta;nearest=j;}
            }
            if(nearest>=0&&distance<=3000){
                Spoken w=words.get(h.audioWord()+nearest);
                return result(h.bookWord()+nearest,w.start(),phrase(words,h));
            }
        }
        throw new IOException("Nie znaleziono jednoznacznego tekstu w pobliżu aktualnej pozycji audio.");
    }
    private Result toAudio(int offset,int pageEnd)throws Exception{
        if(matcher.book.isEmpty())throw new IOException("Brak tekstu książki");
        int target=matcher.wordAt(offset),targetOffset=matcher.book.get(target).offset();
        // Reuse a confirmed exact word position without loading Whisper.
        for(Anchor a:anchors)if(a.offset()==targetOffset)return result(target,a.time(),"Zapisany punkt synchronizacji");
        long guess=estimate(targetOffset);
        long step=Math.max(1000,timeline.total()/100);
        int ring=0;
        Result pageFallback=null;
        int pageFallbackOffset=Integer.MAX_VALUE;
        for(int attempt=0;attempt<MAX_ATTEMPTS;attempt++){
            check();
            long at=Long.MIN_VALUE;
            Anchor lo=lower(targetOffset),hi=upper(targetOffset);
            ArrayList<Long> proposals=new ArrayList<>();
            long estimated=estimate(targetOffset);
            if(attempt==0)proposals.add(guess-4000);
            else if(lo!=null&&hi!=null&&hi.time()>lo.time()){
                long low=lo.time(),high=hi.time();
                long center=Math.max(low,Math.min(high,estimated));
                proposals.add(center-4000);
                proposals.add(low+(high-low)/2-4000);
                proposals.add(low+(high-low)/4-4000);
                proposals.add(low+3*(high-low)/4-4000);
                proposals.add(center-8000);proposals.add(center);proposals.add(low);proposals.add(high-10000);
            }else if(lo!=null||hi!=null){
                proposals.add(estimated-4000);proposals.add(estimated-8000);proposals.add(estimated);
                // After a single match, test predicted position before wider rings.
            }
            for(long candidate:proposals)if(!tried.contains(probeId(candidate))){at=clamp(candidate);break;}
            while(at==Long.MIN_VALUE&&ring<200){
                ring++;long candidate=guess+((ring%2==1)?1:-1)*((ring+1)/2)*step-4000;
                if(candidate>=0&&candidate<timeline.total()&&!tried.contains(probeId(candidate)))at=candidate;
            }
            if(at==Long.MIN_VALUE)break;
            update.report(String.format(Locale.ROOT,"Czytanie → słuchanie: próba %d/%d\nPozycja audio %.2f%%",attempt+1,MAX_ATTEMPTS,100.0*at/timeline.total()));
            List<Spoken> words=probe(at);
            SyncMatcher.Hit h=match(words,targetOffset);if(h==null)continue;
            remember(h,words);
            int relative=target-h.bookWord();
            if(relative>=0&&relative<h.length()){
                Spoken w=words.get(h.audioWord()+relative);return result(target,w.start(),phrase(words,h));
            }
            // If narration omits the page beginning, keep the earliest confirmed word
            // on this page as a clearly labelled fallback, not an estimated seek.
            int first=Math.max(target,h.bookWord());
            if(first<h.bookWord()+h.length()){
                int pos=matcher.book.get(first).offset();
                if(pos<pageEnd&&pos<pageFallbackOffset){
                    pageFallbackOffset=pos;
                    pageFallback=result(first,words.get(h.audioWord()+first-h.bookWord()).start(),
                        "Dopasowano fragment bieżącej strony: "+phrase(words,h));
                }
            }
            if(pageFallback!=null&&attempt>=5&&pageFallbackOffset-targetOffset<100)return pageFallback;
        }
        if(pageFallback!=null)return pageFallback;
        throw new IOException("Nie znaleziono początku bieżącego tekstu po "+MAX_ATTEMPTS+" próbach. Zapisane punkty pozwolą kontynuować wyszukiwanie. Sprawdź zgodność wydania audio i e-booka.");
    }
    private String phrase(List<Spoken> w,SyncMatcher.Hit h){
        StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(h.length(),10);i++){if(i>0)b.append(' ');b.append(w.get(h.audioWord()+i).text());}return b.toString();
    }
    private Anchor lower(int offset){Anchor best=null;for(Anchor a:anchors)if(a.offset()<=offset&&(best==null||a.offset()>best.offset()))best=a;return best;}
    private Anchor upper(int offset){Anchor best=null;for(Anchor a:anchors)if(a.offset()>=offset&&(best==null||a.offset()<best.offset()))best=a;return best;}
    private long estimate(int offset){
        Anchor a=lower(offset),b=upper(offset);
        double slope=timeline.total()/(double)Math.max(1,matcher.textLength);
        if(a!=null&&b!=null&&b.offset()>a.offset()&&b.time()>a.time())return a.time()+Math.round((offset-a.offset())*(b.time()-a.time())/(double)(b.offset()-a.offset()));
        Anchor near=a!=null?a:b;
        return near==null?Math.round(offset*slope):near.time()+Math.round((offset-near.offset())*slope);
    }
    private void remember(SyncMatcher.Hit h,List<Spoken> words)throws Exception{
        for(int i=0;i<h.length();i++){
            int offset=matcher.book.get(h.bookWord()+i).offset();long time=words.get(h.audioWord()+i).start();
            Anchor lo=lower(offset),hi=upper(offset);
            if(lo!=null&&lo.offset()==offset)continue;
            if(lo!=null&&time<lo.time()||hi!=null&&time>hi.time())continue;
            anchors.add(new Anchor(offset,time));
        }
        JSONArray a=new JSONArray();for(Anchor p:anchors)a.put(new JSONArray().put(p.offset()).put(p.time()));
        atomic(new File(dir,"anchors.json"),a.toString());
    }
    private void loadAnchors(){
        File f=new File(dir,"anchors.json");if(!f.isFile())return;
        try{
            JSONArray a=new JSONArray(new String(java.nio.file.Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));
            for(int i=0;i<a.length();i++){JSONArray row=a.getJSONArray(i);int offset=row.getInt(0);long time=row.getLong(1);if(offset>=0&&offset<matcher.textLength&&time>=0&&time<timeline.total())anchors.add(new Anchor(offset,time));}
        }catch(Exception e){anchors.clear();}
    }
    private static void atomic(File file,String value)throws Exception{
        File tmp=new File(file.getParentFile(),file.getName()+".tmp");
        try{
            java.nio.file.Files.write(tmp.toPath(),value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            java.nio.file.Files.move(tmp.toPath(),file.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }finally{tmp.delete();}
    }
}
