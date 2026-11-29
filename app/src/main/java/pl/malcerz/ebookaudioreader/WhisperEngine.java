package pl.malcerz.ebookaudioreader;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;
import com.whispercpp.java.whisper.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** Single offline transcription worker. Times are milliseconds relative to each audio file. */
final class WhisperEngine {
    interface Update { void report(String status,int percent,String preview); }
    private static final int RATE=16000, CHUNK=30*RATE, OVERLAP=2*RATE;
    static String hash(String value)throws Exception{
        return hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }
    private static String hex(byte[] value){
        StringBuilder s=new StringBuilder();for(byte b:value)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
    private static String fileHash(File file,AtomicBoolean stop)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
            byte[] buf=new byte[1024*1024];int n;while((n=in.read(buf))!=-1){check(stop);md.update(buf,0,n);}
        }return hex(md.digest());
    }
    private static void check(AtomicBoolean stop)throws InterruptedException{
        if(stop.get())throw new InterruptedException("Anulowano");
    }
    static void run(Context context,String key,Uri model,List<AudiobookService.Track> tracks,AtomicBoolean stop,Update update)throws Exception{
        check(stop);update.report("Przygotowanie modelu…",0,"");
        File modelFile=ModelCache.ensure(context,model,stop,(p,s)->update.report(s,p,""));
        String modelHash=fileHash(modelFile,stop);
        File directory=new File(context.getFilesDir(),"transcripts/"+hash(key)+"/"+modelHash);
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Nie można utworzyć katalogu transkrypcji");
        check(stop);update.report("Wczytywanie Whisper…",0,"");
        try(WhisperContext whisper=WhisperContext.create(modelFile.getAbsolutePath())){
            check(stop);int done=0;
            for(AudiobookService.Track track:tracks){
                check(stop);
                String fileKey=hash(track.uri().toString()+":"+audioMetadata(context,track.uri()));
                File target=new File(directory,fileKey+".jsonl");
                String prefix=(done+1)+"/"+tracks.size()+"  "+track.name();
                if(target.isFile()&&target.length()>0){
                    done++;update.report("Zapisana transkrypcja: "+prefix,100*done/tracks.size(),preview(target));continue;
                }
                File temp=new File(directory,fileKey+".tmp");
                long started=SystemClock.elapsedRealtime();
                final int completed=done;
                try{
                    try(BufferedWriter writer=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(temp),StandardCharsets.UTF_8))){
                        JSONObject header=new JSONObject().put("type","header").put("version",1).put("language","pl")
                            .put("audioUri",track.uri().toString()).put("audioName",track.name()).put("modelSha256",modelHash)
                            .put("timeUnit","ms").put("timestampPrecision","estimated");
                        writer.write(header.toString());writer.newLine();
                        Chunker chunker=new Chunker(whisper,stop,writer,(status,percent,preview)->{
                            int overall=percent<0?-1:(completed*100+percent)/tracks.size();
                            update.report(prefix+"\n"+status,overall,preview);
                        },started);
                        long samples=ImportedAudioDecoder.stream(context,track.uri(),stop,chunker::feed);
                        chunker.finish();check(stop);
                        writer.write(new JSONObject().put("type","end").put("durationMs",samples*1000/RATE).put("words",chunker.count).toString());writer.newLine();
                    }
                    check(stop);Files.move(temp.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
                }finally{temp.delete();}
                done++;update.report("Zapisano: "+prefix,100*done/tracks.size(),preview(target));
            }
        }
        check(stop);update.report("Gotowe. Zapisano lokalne transkrypcje: "+tracks.size(),100,null);
    }
    private static String audioMetadata(Context context,Uri uri){
        try(android.database.Cursor c=context.getContentResolver().query(uri,new String[]{
            android.provider.OpenableColumns.SIZE,android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED},null,null,null)){
            if(c!=null&&c.moveToFirst())return c.getLong(0)+":"+c.getLong(1);
        }catch(Exception ignored){}
        return "unknown";
    }
    private static String preview(File f)throws Exception{
        StringBuilder tail=new StringBuilder();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(f),StandardCharsets.UTF_8))){
            String line;while((line=in.readLine())!=null){
                JSONObject obj=new JSONObject(line);if(!"word".equals(obj.optString("type")))continue;
                if(tail.length()>0)tail.append(' ');tail.append(obj.optString("text"));
                if(tail.length()>3000)tail.delete(0,tail.length()-3000);
            }
        }return tail.toString();
    }
    private static final class Chunker{
        final WhisperContext whisper;final AtomicBoolean stop;final BufferedWriter writer;final Update update;final long started;
        final float[] buffer=new float[CHUNK];final StringBuilder tail=new StringBuilder();
        int filled,count;long start,duration=-1,lastEnd;boolean first=true;
        Chunker(WhisperContext w,AtomicBoolean s,BufferedWriter out,Update u,long started){
            whisper=w;stop=s;writer=out;update=u;this.started=started;
        }
        void feed(float[] data,int n,long durationUs)throws Exception{
            duration=durationUs;
            int pos=0;
            while(pos<n){
                check(stop);int take=Math.min(n-pos,CHUNK-filled);
                System.arraycopy(data,pos,buffer,filled,take);filled+=take;pos+=take;
                if(filled==CHUNK){
                    process(buffer);
                    System.arraycopy(buffer,CHUNK-OVERLAP,buffer,0,OVERLAP);
                    start+=CHUNK-OVERLAP;filled=OVERLAP;
                }
            }
        }
        void finish()throws Exception{
            if(filled>(first?0:OVERLAP))process(Arrays.copyOf(buffer,filled));
        }
        void process(float[] audio)throws Exception{
            check(stop);
            long base=start*1000/RATE,limit=base+audio.length*1000L/RATE;
            long boundary=base+(first?0:2000);first=false;
            List<WhisperSegment> segments=whisper.transcribe(audio,"pl");
            check(stop);
            for(WhisperSegment s:segments){
                for(WhisperWord w:s.getWords()){
                    String text=w.getText().trim();if(text.isEmpty())continue;
                    long a=Math.max(0,base+w.getStart()*10),b=Math.min(limit,base+w.getEnd()*10);
                    if(b<=boundary||b<=lastEnd)continue;
                    a=Math.max(Math.max(a,boundary),lastEnd);
                    if(a>=b)continue;
                    writer.write(new JSONObject().put("type","word").put("startMs",a).put("endMs",b).put("text",text).toString());
                    writer.newLine();count++;lastEnd=b;
                    if(tail.length()>0)tail.append(' ');tail.append(text);
                    if(tail.length()>3000)tail.delete(0,tail.length()-3000);
                }
            }
            writer.flush();
            long elapsed=Math.max(1,SystemClock.elapsedRealtime()-started);
            int p=duration>0?(int)Math.min(99,100*limit/(duration/1000+1)):-1;
            update.report(String.format(Locale.ROOT,"Audio: %.1f min · %.2f× czasu rzeczywistego · %d słów",limit/60000.0,limit/(double)elapsed,count),p,tail.toString());
        }
    }
}
