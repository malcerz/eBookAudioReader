package pl.malcerz.ebookaudioreader;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;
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
    record Calibration(int count,int firstOffset,long firstMs,int secondOffset,long secondMs,String summary){}
    private Anchor calibrationFirst,calibrationSecond;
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
        update.report(tr("Odczyt długości wszystkich plików audio…","Reading duration of all audio files…"));timeline=new SyncTimeline(c,tracks,stop);
        dir=new File(c.getFilesDir(),"sync/"+WhisperEngine.hash(key+":"+timeline.identity+":"+model+":"+modelMetadata(c,model)));
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException(tr("Nie można zapisać synchronizacji","Cannot save synchronization"));
        loadAnchors();loadCalibration();
    }
    static Result run(Context c,String key,String text,int offset,int pageEnd,List<AudiobookService.Track> tracks,
                      int track,long ms,Uri model,boolean toAudio,AtomicBoolean stop,Update update)throws Exception{
        BookSync s=new BookSync(c,key,text,tracks,model,stop,update);
        return toAudio?s.toAudio(offset,pageEnd):s.toText(s.timeline.absolute(track,ms));
    }
    static Calibration calibrate(Context c,String key,String text,List<AudiobookService.Track> tracks,Uri model,
                      AtomicBoolean stop,Update update)throws Exception{
        return new BookSync(c,key,text,tracks,model,stop,update).calibrate();
    }
    private Calibration calibrate()throws Exception{
        Anchor[] points=new Anchor[2];
        String[] phrases=new String[2];
        long total=timeline.total();
        for(int i=0;i<2;i++){
            long center=total*(i+1)/3;
            long percent=Math.max(12000,total/100);
            long[] offsets={0,12000,-12000,24000,-24000,percent,-percent};
            for(int k=0;k<offsets.length;k++){
                check();
                long at=clamp(center+offsets[k]-4000);
                update.report(String.format(Locale.ROOT,tr("Kalibracja %d/2 · próba %d/%d\nAudio: %.2f%%","Calibration %d/2 · attempt %d/%d\nAudio: %.2f%%"),i+1,k+1,offsets.length,100.0*at/total));
                List<Spoken> words=probe(at);
                SyncMatcher.Hit hit=match(words,expectedText(at));
                if(hit==null)continue;
                int middle=hit.length()/2;
                Anchor candidate=new Anchor(matcher.book.get(hit.bookWord()+middle).offset(),words.get(hit.audioWord()+middle).start());
                if(i==1&&points[0]!=null&&!CalibrationMath.valid(points[0].offset(),points[0].time(),candidate.offset(),candidate.time()))continue;
                // Only commit a calibration point if the existing monotonic map permits it.
                Anchor lo=lower(candidate.offset()),hi=upper(candidate.offset());
                if(lo!=null&&lo.offset()==candidate.offset())candidate=lo;
                else if(lo!=null&&candidate.time()<lo.time()||hi!=null&&candidate.time()>hi.time())continue;
                if(i==1&&points[0]!=null&&!CalibrationMath.valid(points[0].offset(),points[0].time(),candidate.offset(),candidate.time()))continue;
                remember(hit,words);
                points[i]=candidate;phrases[i]=phrase(words,hit);break;
            }
        }
        check();
        int count=(points[0]==null?0:1)+(points[1]==null?0:1);
        if(count==0)throw new IOException(tr("Nie znaleziono żadnego punktu kalibracji. Sprawdź zgodność wydań.","No calibration points found. Check that the editions match."));
        if(count==2){
            calibrationFirst=points[0];calibrationSecond=points[1];
            JSONArray arr=new JSONArray();
            for(Anchor a:points)arr.put(new JSONArray().put(a.offset()).put(a.time()));
            atomic(new File(dir,"calibration.json"),arr.toString());
        }
        StringBuilder summary=new StringBuilder(count==2?tr("Kalibracja zakończona: 2/2 punkty.","Calibration complete: 2/2 points."):tr("Kalibracja częściowa: 1/2 punktów. Zapisano odnaleziony punkt.","Partial calibration: 1/2 points. The matching point was saved."));
        for(int i=0;i<2;i++)if(points[i]!=null)summary.append(String.format(Locale.ROOT,
            tr("\n\nPunkt %d: audio %.2f%% → tekst %.2f%%\n%s","\n\nPoint %d: audio %.2f%% → text %.2f%%\n%s"),i+1,100.0*points[i].time()/total,
            100.0*points[i].offset()/Math.max(1,matcher.textLength),phrases[i]));
        return new Calibration(count,points[0]==null?-1:points[0].offset(),points[0]==null?-1:points[0].time(),
            points[1]==null?-1:points[1].offset(),points[1]==null?-1:points[1].time(),summary.toString());
    }
    private void loadCalibration(){
        File f=new File(dir,"calibration.json");if(!f.isFile())return;
        try{
            JSONArray a=new JSONArray(new String(java.nio.file.Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));
            JSONArray x=a.getJSONArray(0),y=a.getJSONArray(1);
            Anchor first=new Anchor(x.getInt(0),x.getLong(1)),second=new Anchor(y.getInt(0),y.getLong(1));
            if(CalibrationMath.valid(first.offset(),first.time(),second.offset(),second.time())
              &&second.offset()<matcher.textLength&&second.time()<timeline.total()){
                calibrationFirst=first;calibrationSecond=second;
                if(anchors.stream().noneMatch(p->p.offset()==first.offset()))anchors.add(first);
                if(anchors.stream().noneMatch(p->p.offset()==second.offset()))anchors.add(second);
            }
        }catch(Exception ignored){}
    }
    private double globalSlope(){
        if(calibrationFirst!=null&&calibrationSecond!=null)
            return CalibrationMath.slope(calibrationFirst.offset(),calibrationFirst.time(),calibrationSecond.offset(),calibrationSecond.time());
        return timeline.total()/(double)Math.max(1,matcher.textLength);
    }
    private int expectedText(long time){
        Anchor lo=null,hi=null;
        for(Anchor a:anchors){
            if(a.time()<=time&&(lo==null||a.time()>lo.time()))lo=a;
            if(a.time()>=time&&(hi==null||a.time()<hi.time()))hi=a;
        }
        double slope=globalSlope();
        int offset;
        if(lo!=null&&hi!=null&&hi.time()>lo.time()&&hi.offset()>lo.offset())
            offset=CalibrationMath.inverse(time,lo.offset(),lo.time(),CalibrationMath.slope(lo.offset(),lo.time(),hi.offset(),hi.time()));
        else if(lo!=null||hi!=null){Anchor near=lo!=null?lo:hi;offset=CalibrationMath.inverse(time,near.offset(),near.time(),slope);}
        else if(calibrationFirst!=null)offset=CalibrationMath.inverse(time,calibrationFirst.offset(),calibrationFirst.time(),slope);
        else offset=(int)Math.round(time/slope);
        return Math.max(0,Math.min(matcher.textLength,offset));
    }
    private void check()throws InterruptedException{if(stop.get())throw new InterruptedException(tr("Anulowano","Cancelled"));}
    private void ensureModel()throws Exception{
        if(whisper!=null)return;
        check();whisper=WhisperResident.acquire(context,model,stop,update);check();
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
    private String priorLabel(){return calibrationFirst!=null&&calibrationSecond!=null?tr("Kalibracja 2/2 + mapa","Calibration 2/2 + map"):anchors.isEmpty()?tr("Bez kalibracji (procent)","No calibration (percentage)"):tr("Mapa punktów (bez pełnej kalibracji)","Anchor map (no full calibration)");}
    private String textDiagnostic(String prior,int predicted,int actual,int attempts){
        return String.format(Locale.ROOT,tr("\n\n%s\nPrzewidywany tekst: %.2f%% · znaleziony: %.2f%%\nPróby audio: %d","\n\n%s\nPredicted text: %.2f%% · found: %.2f%%\nAudio attempts: %d"),
            prior,100.0*predicted/Math.max(1,matcher.textLength),100.0*actual/Math.max(1,matcher.textLength),attempts);
    }
    private long wordDistance(Spoken word,long absolute){
        return absolute<word.start()?word.start()-absolute:absolute>word.end()?absolute-word.end():0;
    }
    private Result toText(long absolute)throws Exception{
        int predicted=expectedText(absolute);
        String initialPrior=priorLabel();
        // Reuse a very close pair of already verified words when they bound this instant.
        Anchor lo=null,hi=null;
        for(Anchor a:anchors){
            if(a.time()<=absolute&&(lo==null||a.time()>lo.time()))lo=a;
            if(a.time()>=absolute&&(hi==null||a.time()<hi.time()))hi=a;
        }
        if(lo!=null&&hi!=null&&hi.time()-lo.time()<=1200&&hi.offset()>=lo.offset()){
            Anchor near=absolute-lo.time()<=hi.time()-absolute?lo:hi;
            int word=matcher.wordAt(near.offset());
            if(!matcher.book.isEmpty()&&matcher.book.get(word).offset()==near.offset())
                return result(word,near.time(),tr("Zapisana pozycja","Saved position")+textDiagnostic(initialPrior,predicted,near.offset(),0));
        }
        long[] offsets={-6000,-2000,-10000,2000,-14000,6000};
        Result fallback=null;long fallbackDistance=Long.MAX_VALUE;
        int attempts=0;
        for(int i=0;i<offsets.length;i++){
            check();
            long at=clamp(absolute+offsets[i]);
            if(tried.contains(probeId(at)))continue;
            attempts++;
            update.report(String.format(Locale.ROOT,tr("Słuchanie → czytanie: próba %d/%d\n%s\nPrzewidywany tekst: %.2f%%","Listening → reading: attempt %d/%d\n%s\nPredicted text: %.2f%%"),attempts,offsets.length,initialPrior,100.0*predicted/Math.max(1,matcher.textLength)));
            List<Spoken> words=probe(at);
            if(words.isEmpty())continue;
            ArrayList<String> tokens=new ArrayList<>();
            int nearest=0;
            for(int j=0;j<words.size();j++){
                tokens.add(words.get(j).text());
                if(wordDistance(words.get(j),absolute)<wordDistance(words.get(nearest),absolute))nearest=j;
            }
            // The globally unique alignment is chosen first, then its verified word
            // nearest playback is used. Keep all corroborated runs in the map.
            SyncMatcher.Hit h=matcher.find(tokens,expectedText(at));
            if(h==null)continue;
            remember(h,words);
            SyncMatcher.Hit local=matcher.nearVerifiedRun(h,tokens,nearest);
            if(local.audioWord()!=h.audioWord())remember(local,words);
            for(int j=0;j<local.length();j++){
                Spoken w=words.get(local.audioWord()+j);
                long distance=wordDistance(w,absolute);
                if(distance>=fallbackDistance)continue;
                int word=local.bookWord()+j;
                fallbackDistance=distance;
                fallback=result(word,w.start(),phrase(words,h));
            }
            if(fallback!=null&&fallbackDistance<=750)
                return new Result(fallback.offset(),fallback.track(),fallback.ms(),fallback.phrase()+textDiagnostic(initialPrior,predicted,fallback.offset(),attempts));
        }
        if(fallback!=null&&fallbackDistance<=3000)
            return new Result(fallback.offset(),fallback.track(),fallback.ms(),fallback.phrase()+tr("\nDopasowanie najbliższego potwierdzonego słowa","\nClosest verified word match")+textDiagnostic(initialPrior,predicted,fallback.offset(),attempts));
        throw new IOException(tr("Nie znaleziono jednoznacznego tekstu w pobliżu aktualnej pozycji audio.","No unambiguous text match near the current audio position."));
    }
    private Result toAudio(int offset,int pageEnd)throws Exception{
        if(matcher.book.isEmpty())throw new IOException(tr("Brak tekstu książki","No book text"));
        int target=matcher.wordAt(offset),targetOffset=matcher.book.get(target).offset();
        // Reuse a confirmed exact word position without loading Whisper.
        for(Anchor a:anchors)if(a.offset()==targetOffset)return result(target,a.time(),tr("Zapisany punkt synchronizacji","Saved synchronization point"));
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
            update.report(String.format(Locale.ROOT,tr("Czytanie → słuchanie: próba %d/%d\n%s\nPrzewidywany start: %.2f%% · próbka: %.2f%%","Reading → listening: attempt %d/%d\n%s\nPredicted start: %.2f%% · sample: %.2f%%"),attempt+1,MAX_ATTEMPTS,priorLabel(),100.0*guess/timeline.total(),100.0*at/timeline.total()));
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
                        tr("Dopasowano fragment bieżącej strony: ","Matched passage on current page: ")+phrase(words,h));
                }
            }
            if(pageFallback!=null&&attempt>=5&&pageFallbackOffset-targetOffset<100)return pageFallback;
        }
        if(pageFallback!=null)return pageFallback;
        throw new IOException(tr("Nie znaleziono początku bieżącego tekstu po ","Start of current text not found after ")+MAX_ATTEMPTS+tr(" próbach. Zapisane punkty pozwolą kontynuować wyszukiwanie. Sprawdź zgodność wydania audio i e-booka."," attempts. Saved anchors will help continue the search. Check that audiobook and e-book editions match."));
    }
    private String phrase(List<Spoken> w,SyncMatcher.Hit h){
        StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(h.length(),10);i++){if(i>0)b.append(' ');b.append(w.get(h.audioWord()+i).text());}return b.toString();
    }
    private Anchor lower(int offset){Anchor best=null;for(Anchor a:anchors)if(a.offset()<=offset&&(best==null||a.offset()>best.offset()))best=a;return best;}
    private Anchor upper(int offset){Anchor best=null;for(Anchor a:anchors)if(a.offset()>=offset&&(best==null||a.offset()<best.offset()))best=a;return best;}
    private long estimate(int offset){
        Anchor a=lower(offset),b=upper(offset);
        double slope=globalSlope();
        if(a!=null&&b!=null&&b.offset()>a.offset()&&b.time()>a.time())return a.time()+Math.round((offset-a.offset())*(b.time()-a.time())/(double)(b.offset()-a.offset()));
        Anchor near=a!=null?a:b;
        if(near==null)near=calibrationFirst;
        return near==null?Math.round(offset*slope):CalibrationMath.estimate(offset,near.offset(),near.time(),slope);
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
