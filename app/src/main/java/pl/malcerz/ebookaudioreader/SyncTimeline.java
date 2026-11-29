package pl.malcerz.ebookaudioreader;
import android.content.Context;
import android.media.MediaMetadataRetriever;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class SyncTimeline {
    record Position(int track,long ms){}
    final List<AudiobookService.Track> tracks;
    final long[] starts;
    final String identity;
    SyncTimeline(Context context,List<AudiobookService.Track> list,AtomicBoolean stop)throws Exception{
        tracks=new ArrayList<>(list);starts=new long[list.size()+1];StringBuilder id=new StringBuilder();
        for(int i=0;i<list.size();i++){
            if(stop.get())throw new InterruptedException("Anulowano");
            AudiobookService.Track t=list.get(i);long duration;
            try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
                r.setDataSource(context,t.uri());
                String v=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                duration=v==null?0:Long.parseLong(v);
            }
            if(duration<=0)throw new IOException("Nie można ustalić długości: "+t.name());
            starts[i+1]=Math.addExact(starts[i],duration);
            id.append(t.uri()).append('|').append(duration).append('|').append(metadata(context,t.uri())).append('\n');
        }
        if(total()<=0)throw new IOException("Brak audio");
        identity=WhisperEngine.hash(id.toString());
    }
    private static String metadata(Context c,android.net.Uri uri){
        try(android.database.Cursor cur=c.getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.SIZE,android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED},null,null,null)){
            if(cur!=null&&cur.moveToFirst())return cur.getLong(0)+":"+cur.getLong(1);
        }catch(Exception ignored){}
        return "unknown";
    }
    long total(){return starts[starts.length-1];}
    long absolute(int track,long ms){return starts[track]+Math.max(0,Math.min(ms,starts[track+1]-starts[track]));}
    Position locate(long ms){
        ms=Math.max(0,Math.min(total()-1,ms));
        int i=Arrays.binarySearch(starts,ms);if(i<0)i=-i-2;
        return new Position(i,ms-starts[i]);
    }
}
