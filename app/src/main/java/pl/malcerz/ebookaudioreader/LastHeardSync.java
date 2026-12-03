package pl.malcerz.ebookaudioreader;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;
import com.whispercpp.java.whisper.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;

/** Recognition of already heard audio. No playlist-wide timeline or percentage prior. */
final class LastHeardSync {
    private static final long[] WINDOWS={12000,24000,30000};
    private record Slice(int track,long start,float[] pcm){}
    private record Word(String text,int track,long start){}
    private static void check(AtomicBoolean stop)throws InterruptedException{
        if(stop.get())throw new InterruptedException(tr("Anulowano","Cancelled"));
    }
    static File anchorFile(Context c,String key,Uri model,Uri track)throws Exception{
        String id=WhisperEngine.hash(key+":"+model+":"+BookSync.modelMetadata(c,model)+":"+track+":"+BookSync.modelMetadata(c,track));
        return new File(c.getFilesDir(),"sync-direct/"+id+".json");
    }
    private static long duration(Context c,Uri uri)throws Exception{
        try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
            r.setDataSource(c,uri);
            String v=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return v==null?0:Math.max(0,Long.parseLong(v));
        }
    }
    private static Slice decode(Context c,List<AudiobookService.Track> tracks,int track,long from,long end,AtomicBoolean stop)throws Exception{
        if(end<=from)return null;
        ImportedAudioDecoder.Window w=ImportedAudioDecoder.window(c,tracks.get(track).uri(),from,end-from,stop);
        // Enforce the stop boundary even if the decoder delivers extra resampled frames.
        int max=(int)Math.max(0,Math.min(w.samples().length,(end-w.startMs())*16));
        return max==0?null:new Slice(track,w.startMs(),Arrays.copyOf(w.samples(),max));
    }
    static BookSync.Result run(Context c,String key,String text,List<AudiobookService.Track> tracks,
           int track,long ms,Uri model,AtomicBoolean stop,BookSync.Update update)throws Exception{
        check(stop);
        if(track<0||track>=tracks.size())throw new IOException(tr("Brak bieżącego pliku audio","No current audio file"));
        SyncMatcher matcher=new SyncMatcher(text);
        if(matcher.book.isEmpty())throw new IOException(tr("Brak tekstu książki","No book text"));
        long end=Math.max(0,ms);
        if(end==0&&track==0)throw new IOException(tr("Nie odsłuchano jeszcze fragmentu audiobooka.","No audiobook passage has been listened to yet."));
        long prevDuration=-1;
        Set<String> tried=new HashSet<>();
        WhisperContext whisper=null;
        int attempts=0;
        for(long length:WINDOWS){
            check(stop);
            long start=Math.max(0,end-length);
            long missing=Math.max(0,length-(end-start));
            // At a chapter boundary include the tail of the preceding track.
            // Never inspect the next track or any samples after the paused position.
            if(missing>0&&track>0&&prevDuration<0)prevDuration=duration(c,tracks.get(track-1).uri());
            long prevStart=prevDuration>0?Math.max(0,prevDuration-missing):0;
            boolean previous=missing>0&&track>0&&prevDuration>0;
            String id=start+":"+end+":"+(previous?prevStart:-1);
            if(!tried.add(id))continue;
            attempts++;
            update.report(String.format(Locale.ROOT,tr("Słuchanie → czytanie: rozpoznawanie ostatnich %d s · próba %d","Listening → reading: recognizing last %d s · attempt %d"),length/1000,attempts));
            ArrayList<Slice> slices=new ArrayList<>();
            if(previous){
                Slice a=decode(c,tracks,track-1,prevStart,prevDuration,stop);
                if(a!=null)slices.add(a);
            }
            Slice b=decode(c,tracks,track,start,end,stop);
            if(b!=null)slices.add(b);
            int size=0;for(Slice a:slices)size+=a.pcm().length;
            if(size<1600)continue;
            float[] pcm=new float[size];int at=0;
            for(Slice a:slices){System.arraycopy(a.pcm(),0,pcm,at,a.pcm().length);at+=a.pcm().length;}
            if(whisper==null)whisper=WhisperResident.acquire(c,model,stop,update);
            check(stop);
            List<WhisperSegment> segments=whisper.transcribe(pcm,"pl");check(stop);
            ArrayList<Word> words=new ArrayList<>();
            ArrayList<String> tokens=new ArrayList<>();
            for(WhisperSegment segment:segments)for(WhisperWord w:segment.getWords()){
                long a=Math.max(0,w.getStart()*10L),z=Math.min(size/16L,w.getEnd()*10L);
                if(z<=a||a>=size/16L)continue;
                long sample=Math.min(size-1,a*16);
                for(Slice slice:slices){
                    if(sample<slice.pcm().length){
                        for(SyncMatcher.Word token:SyncMatcher.tokenize(w.getText())){
                            words.add(new Word(token.text(),slice.track(),slice.start()+sample/16));
                            tokens.add(token.text());
                        }
                        break;
                    }
                    sample-=slice.pcm().length;
                }
            }
            update.report(tr("Wyszukiwanie rozpoznanych słów w całej książce…","Searching recognized words throughout the book…"));
            SyncMatcher.Hit hit=matcher.findLastHeard(tokens);
            check(stop);
            if(hit==null)continue;
            int last=hit.length()-1;
            Word word=words.get(hit.audioWord()+last);
            int offset=matcher.book.get(hit.bookWord()+last).offset();
            // Store confirmed anchors for the reverse direction, but do not use
            // any saved point as a substitute for recognition in this direction.
            try{remember(c,key,model,tracks,matcher,hit,words);}
            catch(Exception ex){Log.w("LastHeardSync","Could not save optional anchors",ex);}
            StringBuilder phrase=new StringBuilder();
            for(int j=Math.max(0,hit.length()-10);j<hit.length();j++){
                if(phrase.length()>0)phrase.append(' ');phrase.append(words.get(hit.audioWord()+j).text());
            }
            return new BookSync.Result(offset,word.track(),word.start(),phrase+String.format(Locale.ROOT,
                tr("\n\nOstatnie odsłuchane słowa · bez procentu i kalibracji\nPróby Whisper: %d","\n\nLast heard words · no percentage or calibration\nWhisper attempts: %d"),attempts));
        }
        throw new IOException(tr("Nie znaleziono jednoznacznego dopasowania ostatnich odsłuchanych słów. Sprawdź zgodność tekstu i nagrania.","No unambiguous match for the last heard words. Check that the text and recording match."));
    }
    private static void remember(Context c,String key,Uri model,List<AudiobookService.Track> tracks,SyncMatcher matcher,SyncMatcher.Hit hit,List<Word> words)throws Exception{
        Map<Integer,TreeMap<Integer,Long>> byTrack=new HashMap<>();
        for(int j=0;j<hit.length();j++){
            Word w=words.get(hit.audioWord()+j);
            byTrack.computeIfAbsent(w.track(),i->new TreeMap<>()).put(matcher.book.get(hit.bookWord()+j).offset(),w.start());
        }
        for(var entry:byTrack.entrySet()){
            File f=anchorFile(c,key,model,tracks.get(entry.getKey()).uri());
            File dir=f.getParentFile();if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create sync-direct directory");
            TreeMap<Integer,Long> points=new TreeMap<>();
            if(f.isFile())try{
                JSONArray old=new JSONArray(new String(java.nio.file.Files.readAllBytes(f.toPath()),java.nio.charset.StandardCharsets.UTF_8));
                for(int i=0;i<old.length();i++){JSONArray row=old.getJSONArray(i);points.put(row.getInt(0),row.getLong(1));}
            }catch(Exception ignored){}
            for(var pt:entry.getValue().entrySet()){
                var lo=points.floorEntry(pt.getKey());var hi=points.ceilingEntry(pt.getKey());
                if(lo!=null&&pt.getValue()<lo.getValue()||hi!=null&&pt.getValue()>hi.getValue())continue;
                points.putIfAbsent(pt.getKey(),pt.getValue());
            }
            JSONArray out=new JSONArray();
            for(var pt:points.entrySet())out.put(new JSONArray().put(pt.getKey()).put(pt.getValue()));
            BookSync.atomic(f,out.toString());
        }
    }
}
