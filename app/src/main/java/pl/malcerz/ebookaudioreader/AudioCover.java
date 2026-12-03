package pl.malcerz.ebookaudioreader;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.util.*;

final class AudioCover {
    private static Bitmap bitmap(byte[] bytes){
        if(!BookImages.raster(bytes))return null;
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        if(opts.outWidth<=0||opts.outHeight<=0)return null;
        int sample=1;while(Math.max(opts.outWidth,opts.outHeight)/(long)sample>1024)sample*=2;
        opts.inJustDecodeBounds=false;opts.inSampleSize=sample;
        try{return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);}catch(RuntimeException|OutOfMemoryError ex){return null;}
    }
    private static Bitmap embedded(Context c,Uri uri){
        if(uri==null)return null;
        try(MediaMetadataRetriever r=new MediaMetadataRetriever()){
            r.setDataSource(c,uri);return bitmap(r.getEmbeddedPicture());
        }catch(Exception|OutOfMemoryError ex){return null;}
    }
    static Bitmap load(Context c,Uri track,Uri first,String folder){
        Bitmap b=embedded(c,track);if(b!=null)return b;
        if(first!=null&&!first.equals(track)){b=embedded(c,first);if(b!=null)return b;}
        if(folder.isEmpty())return null;
        try{
            Uri tree=Uri.parse(folder);
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
            String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME};
            Map<String,Uri> candidates=new HashMap<>();
            try(Cursor cur=c.getContentResolver().query(children,columns,null,null,null)){
                if(cur==null)return null;
                while(cur.moveToNext()){
                    String name=cur.getString(1);if(name==null)continue;
                    name=name.toLowerCase(Locale.ROOT);
                    if(name.matches("(cover|folder|front|albumart|okładka|okladka)\\.(jpg|jpeg|png|webp|gif)"))
                        candidates.put(name,DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0)));
                }
            }
            for(String stem:new String[]{"cover","folder","front","albumart","okładka","okladka"})
                for(String ext:new String[]{"jpg","jpeg","png","webp","gif"}){
                    Uri u=candidates.get(stem+"."+ext);if(u==null)continue;
                    try(InputStream in=c.getContentResolver().openInputStream(u);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        if(in==null)continue;
                        byte[] buf=new byte[16384];int n;boolean tooLarge=false;
                        while((n=in.read(buf))!=-1){if(out.size()+n>BookImages.MAX_IMAGE){tooLarge=true;break;}out.write(buf,0,n);}
                        if(!tooLarge){b=bitmap(out.toByteArray());if(b!=null)return b;}
                    }catch(Exception ignored){}
                }
        }catch(Exception ignored){}
        return null;
    }
}
