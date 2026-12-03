package pl.malcerz.ebookaudioreader;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Illustration anchors are in original UTF-16 text coordinates, not layout coordinates. */
final class BookImages {
    static final int MAX_COUNT=1000,MAX_IMAGE=16*1024*1024,MAX_TOTAL=64*1024*1024;
    record Image(int offset,byte[] bytes){}
    interface Resolver { byte[] image(org.jsoup.nodes.Element e)throws IOException; }
    static boolean raster(byte[] a){
        if(a==null||a.length<12||a.length>MAX_IMAGE)return false;
        return (a[0]==(byte)0xff&&a[1]==(byte)0xd8&&a[2]==(byte)0xff)
            ||(a[0]==(byte)0x89&&a[1]=='P'&&a[2]=='N'&&a[3]=='G')
            ||(a[0]=='G'&&a[1]=='I'&&a[2]=='F')
            ||(a[0]=='R'&&a[1]=='I'&&a[2]=='F'&&a[3]=='F'&&a[8]=='W'&&a[9]=='E'&&a[10]=='B'&&a[11]=='P')
            ||(a[0]=='B'&&a[1]=='M');
    }
    static void add(List<Image> out,int offset,byte[] bytes){
        if(!raster(bytes)||out.size()>=MAX_COUNT)return;
        long total=bytes.length;for(Image i:out)total+=i.bytes().length;
        if(total<=MAX_TOTAL)out.add(new Image(offset,bytes));
    }
    static List<Image> normalize(List<Image> source,int length){
        ArrayList<Image> out=new ArrayList<>();
        for(Image i:source)add(out,Math.max(0,Math.min(length,i.offset())),i.bytes());
        out.sort(Comparator.comparingInt(Image::offset));return out;
    }
    private static byte[] hash(String text)throws IOException{
        try{return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));}
        catch(Exception e){throw new IOException(e);}
    }
    static void save(File f,String text,List<Image> images)throws IOException{
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))){
            out.writeInt(0x45424931);out.write(hash(text));out.writeInt(images.size());
            for(Image i:images){out.writeInt(i.offset());out.writeInt(i.bytes().length);out.write(i.bytes());}
        }
    }
    static List<Image> load(File f,String text){
        if(!f.isFile()||f.length()>MAX_TOTAL+MAX_COUNT*8L+40)return Collections.emptyList();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
            if(in.readInt()!=0x45424931)return Collections.emptyList();
            byte[] digest=new byte[32];in.readFully(digest);if(!Arrays.equals(digest,hash(text)))return Collections.emptyList();
            int n=in.readInt(),total=0;if(n<0||n>MAX_COUNT)return Collections.emptyList();
            ArrayList<Image> out=new ArrayList<>();
            for(int j=0;j<n;j++){
                int offset=in.readInt(),size=in.readInt();
                if(offset<0||offset>text.length()||size<=0||size>MAX_IMAGE||total+size>MAX_TOTAL)return Collections.emptyList();
                byte[] bytes=new byte[size];in.readFully(bytes);total+=size;
                if(raster(bytes))out.add(new Image(offset,bytes));
            }
            return normalize(out,text.length());
        }catch(IOException e){return Collections.emptyList();}
    }
    /** Virtual layout characters let consecutive illustrations and image-only pages advance
     * independently, while every public reading/TTS/Whisper offset remains original. */
    static final class Layout {
        final String text;final List<Image> images;final int[] positions;
        Layout(String plain,List<Image> raw){
            images=normalize(raw,plain.length());positions=new int[images.size()];
            StringBuilder b=new StringBuilder(plain.length()+images.size());int last=0;
            for(int i=0;i<images.size();i++){
                int at=images.get(i).offset();b.append(plain,last,at);positions[i]=b.length();b.append('\ufffc');last=at;
            }
            b.append(plain,last,plain.length());text=b.toString();
        }
        int indexAt(int visual){int i=Arrays.binarySearch(positions,visual);return i>=0?i:-1;}
        int nextAt(int visual,int limit){int i=Arrays.binarySearch(positions,visual);if(i<0)i=-i-1;return i<positions.length?Math.min(limit,positions[i]):limit;}
        int plain(int visual){
            int i=Arrays.binarySearch(positions,visual);if(i<0)i=-i-1;
            return visual-i;
        }
        int visual(int plain,boolean afterImages){
            int lo=0,hi=images.size();
            while(lo<hi){int mid=(lo+hi)>>>1;int at=images.get(mid).offset();if(at<plain||(afterImages&&at==plain))lo=mid+1;else hi=mid;}
            return plain+lo;
        }
    }
}
