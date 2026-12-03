package pl.malcerz.ebookaudioreader;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class BookPages {
    record Mark(int offset,String label) {}
    record Book(String text,List<Mark> marks,List<BookImages.Image> images) {
        Book(String text,List<Mark> marks){this(text,marks,Collections.emptyList());}
    }
    private BookPages(){}
    static List<Mark> normalize(List<Mark> raw,int length) {
        TreeMap<Integer,Mark> sorted=new TreeMap<>();
        for(Mark m:raw) if(m.offset()>=0&&m.offset()<length&&m.label()!=null&&!m.label().trim().isEmpty())
            sorted.put(m.offset(),new Mark(m.offset(),m.label().trim()));
        return new ArrayList<>(sorted.values());
    }
    static int floor(List<Mark> marks,int offset) {
        int lo=0,hi=marks.size();
        while(lo<hi){int mid=(lo+hi)>>>1;if(marks.get(mid).offset()<=offset)lo=mid+1;else hi=mid;}
        return lo-1;
    }
    static int byLabel(List<Mark> marks,String label) {
        for(Mark m:marks)if(m.label().equalsIgnoreCase(label.trim()))return m.offset();
        return -1;
    }
    private static byte[] digest(String text) throws IOException {
        try{return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));}
        catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    static void save(File f,Book b) throws IOException {
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(f)))){
            out.writeInt(0x45504231);out.write(digest(b.text()));out.writeInt(b.marks().size());
            for(Mark m:b.marks()){out.writeInt(m.offset());out.writeUTF(m.label());}
        }
    }
    static List<Mark> load(File f,String text) {
        if(!f.isFile())return Collections.emptyList();
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
            if(in.readInt()!=0x45504231)return Collections.emptyList();
            byte[] hash=new byte[32];in.readFully(hash);
            if(!Arrays.equals(hash,digest(text)))return Collections.emptyList();
            int n=in.readInt();if(n<0||n>200000)return Collections.emptyList();
            ArrayList<Mark> list=new ArrayList<>(n);
            for(int i=0;i<n;i++)list.add(new Mark(in.readInt(),in.readUTF()));
            return normalize(list,text.length());
        }catch(IOException e){return Collections.emptyList();}
    }
}
