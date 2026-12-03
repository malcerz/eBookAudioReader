package pl.malcerz.ebookaudioreader;

import java.io.*;
import java.nio.charset.*;
import java.util.*;

/** Legacy MOBI/KF7 (including the legacy portion of hybrid books).
 * PalmDOC and HUFF/CDIC based on the published MOBI format and the MIT
 * foliate-js implementation by John Factotum; see assets/LICENSE-foliate.txt.
 */
final class MobiText {
    static final int LIMIT=BookImporter.MAX_TEXT;
    private static IOException bad() { return new IOException("Niepoprawna lub uszkodzona struktura MOBI."); }
    private static int u16(byte[] a,int i) throws IOException {
        if(i<0||i>a.length-2) throw bad();
        return ((a[i]&255)<<8)|(a[i+1]&255);
    }
    private static long u32(byte[] a,int i) throws IOException {
        return ((long)u16(a,i)<<16)|u16(a,i+2);
    }
    private static int index(long v) throws IOException {
        if(v>Integer.MAX_VALUE||v<0) throw bad(); return (int)v;
    }
    private static boolean magic(byte[] a,int off,String m) {
        if(off<0||off>a.length-m.length()) return false;
        for(int i=0;i<m.length();i++) if(a[off+i]!=(byte)m.charAt(i)) return false;
        return true;
    }
    private static byte[] record(byte[] all,int[] offsets,int n) throws IOException {
        if(n<0||n>=offsets.length-1) throw bad();
        return Arrays.copyOfRange(all,offsets[n],offsets[n+1]);
    }
    static String read(File file) throws IOException {return readBook(file).text();}
    static BookPages.Book readBook(File file) throws IOException {
        byte[] all=java.nio.file.Files.readAllBytes(file.toPath());
        if(!magic(all,60,"BOOKMOBI")) throw bad();
        int n=u16(all,76);
        if(n<2||78L+n*8L>all.length) throw bad();
        int[] offsets=new int[n+1]; offsets[n]=all.length;
        for(int i=0;i<n;i++) {
            offsets[i]=index(u32(all,78+i*8));
            if(offsets[i]<78+n*8||offsets[i]>all.length||(i>0&&offsets[i]<offsets[i-1])) throw bad();
        }
        byte[] head=record(all,offsets,0);
        if(!magic(head,16,"MOBI")) throw bad();
        if(u16(head,12)!=0) throw new IOException("MOBI z DRM nie jest obsługiwany.");
        int compression=u16(head,0), count=u16(head,8), declared=index(u32(head,4));
        int size=u16(head,10), version=index(u32(head,36)), headerLength=index(u32(head,20));
        if(version>=8) throw new IOException("Samodzielny KF8/AZW3 nie jest jeszcze obsługiwany.");
        if(count<1||count>=n||declared>LIMIT||headerLength<24||16L+headerLength>head.length) throw bad();
        if(compression!=1&&compression!=2&&compression!=17480) throw new IOException("Nieznana kompresja MOBI: "+compression);
        int flags=headerLength>=0xe4&&version>=5 ? u16(head,0xf2):0;
        Huff h=null;
        if(compression==17480) h=new Huff(all,offsets,index(u32(head,112)),index(u32(head,116)));
        ByteArrayOutputStream out=new ByteArrayOutputStream(Math.min(declared,LIMIT));
        for(int i=1;i<=count;i++) {
            byte[] data=strip(record(all,offsets,i),flags);
            byte[] plain=compression==1?data:compression==2?palm(data):h.expand(data,0);
            if(out.size()+plain.length>LIMIT) throw new IOException("Zbyt duży tekst MOBI.");
            out.write(plain,0,plain.length);
        }
        byte[] result=out.toByteArray();
        if(declared>result.length) throw bad();
        if(declared>0 && declared<result.length) result=Arrays.copyOf(result,declared);
        int code=index(u32(head,28));
        Charset charset;
        try { charset=code==65001?StandardCharsets.UTF_8:Charset.forName("windows-"+code); }
        catch(IllegalArgumentException ex) { throw new IOException("Nieobsługiwane kodowanie MOBI: "+code); }
        // MOBI header offset 0x6c (absolute record offset): first image record.
        long imageBase=headerLength>=96&&head.length>=112?u32(head,108):0xffffffffL;
        BookPages.Book book=BookImporter.htmlBook(new String(result,charset),element->{
            if(imageBase<count+1||imageBase>=n)return null;
            String value=element.attr("recindex");
            if(value.isEmpty()){
                String src=element.attr("src");
                if(src.matches("(?i)kindle:embed:[0-9a-v]+(?:[?].*)?")){
                    try{value=Integer.toString(Integer.parseInt(src.substring(13).split("[?]",2)[0],32));}catch(NumberFormatException ignored){}
                }
            }
            try{
                long idx=imageBase+Long.parseLong(value)-1;
                if(idx<imageBase||idx>=n||offsets[(int)idx+1]-offsets[(int)idx]>BookImages.MAX_IMAGE)return null;
                return record(all,offsets,(int)idx);
            }catch(NumberFormatException ex){return null;}
        });
        // EXTH 201 is the zero-based cover offset relative to first image record.
        if(imageBase>=count+1&&imageBase<n&&magic(head,16+headerLength,"EXTH")){
            int ex=16+headerLength;
            if(ex+12<=head.length){
                long sizeEx=u32(head,ex+4),entries=u32(head,ex+8);
                long endEx=Math.min(head.length,ex+sizeEx);int at=ex+12;
                for(long j=0;j<entries&&at+8<=endEx;j++){
                    long type=u32(head,at),len=u32(head,at+4);if(len<8||at+len>endEx)break;
                    if(type==201&&len>=12){
                        long idx=imageBase+u32(head,at+8);
                        if(idx>=imageBase&&idx<n&&offsets[(int)idx+1]-offsets[(int)idx]<=BookImages.MAX_IMAGE){
                            byte[] cover=record(all,offsets,(int)idx);boolean duplicate=false;
                            for(BookImages.Image img:book.images())if(Arrays.equals(cover,img.bytes())){duplicate=true;break;}
                            if(!duplicate){ArrayList<BookImages.Image> imgs=new ArrayList<>();BookImages.add(imgs,0,cover);for(BookImages.Image img:book.images())BookImages.add(imgs,img.offset(),img.bytes());book=new BookPages.Book(book.text(),book.marks(),imgs);}
                        }
                        break;
                    }
                    at+=(int)len;
                }
            }
        }
        return book;
    }
    static byte[] strip(byte[] a,int flags) throws IOException {
        int end=a.length;
        for(int bit=flags>>>1;bit!=0;bit>>>=1) if((bit&1)!=0) {
            int value=0,shift=0; boolean done=false;
            for(int j=end-1;j>=0&&shift<28;j--,shift+=7) {
                int b=a[j]&255; value|=(b&127)<<shift;
                if((b&128)!=0) { done=true; break; }
            }
            if(!done||value<=0||value>end) throw bad();
            end-=value;
        }
        if((flags&1)!=0) {
            if(end==0) throw bad();
            end-=(a[end-1]&3)+1;
            if(end<0) throw bad();
        }
        return Arrays.copyOf(a,end);
    }
    static byte[] palm(byte[] data) throws IOException {
        // The format specifies 4096-byte records normally; allow larger valid records,
        // but bound expansion for damaged input.
        byte[] out=new byte[Math.min(LIMIT,Math.max(32,data.length*10))];
        int n=0;
        for(int i=0;i<data.length;i++) {
            int b=data[i]&255;
            if(b>=1&&b<=8) {
                if(i+b>=data.length||n+b>out.length) throw bad();
                System.arraycopy(data,i+1,out,n,b); n+=b;i+=b;
            } else if(b<=127) { if(n>=out.length) throw bad();out[n++]=(byte)b; }
            else if(b<=191) {
                if(++i>=data.length) throw bad();
                int pair=(b<<8)|(data[i]&255), distance=(pair&0x3fff)>>>3, len=(pair&7)+3;
                if(distance==0||distance>n||n+len>out.length) throw bad();
                for(int j=0;j<len;j++) { out[n]=out[n-distance];n++; }
            } else {
                if(n+2>out.length) throw bad();
                out[n++]=32;out[n++]=(byte)(b^128);
            }
        }
        return Arrays.copyOf(out,n);
    }
    private static final class Huff {
        private final long[] table=new long[256], min=new long[33], max=new long[33];
        private final ArrayList<byte[]> dict=new ArrayList<>();
        private final BitSet decoded=new BitSet(), visiting=new BitSet();
        private int cachedBytes;
        Huff(byte[] all,int[] offsets,int first,int count) throws IOException {
            if(first<1||count<2||first+(long)count>offsets.length-1) throw bad();
            byte[] h=record(all,offsets,first);
            if(!magic(h,0,"HUFF")) throw bad();
            int a=index(u32(h,8)),b=index(u32(h,12));
            if(a>h.length-1024||b>h.length-256) throw bad();
            for(int i=0;i<256;i++) table[i]=u32(h,a+i*4);
            for(int i=1;i<=32;i++) { min[i]=u32(h,b+(i-1)*8); max[i]=u32(h,b+(i-1)*8+4); }
            int expected=-1;
            for(int j=1;j<count;j++) {
                byte[] c=record(all,offsets,first+j);
                if(!magic(c,0,"CDIC")) throw bad();
                int base=index(u32(c,4)),total=index(u32(c,8)),bits=index(u32(c,12));
                if(expected<0) expected=total;
                if(total!=expected||total>262144||bits<0||bits>16||base<16||base>c.length) throw bad();
                int entries=Math.min(1<<bits,total-dict.size());
                if(entries<0||base+2L*entries>c.length) throw bad();
                for(int i=0;i<entries;i++) {
                    int off=base+u16(c,base+i*2),v=u16(c,off),len=v&0x7fff;
                    if(off+2L+len>c.length||cachedBytes+len>LIMIT) throw bad();
                    if((v&0x8000)!=0) decoded.set(dict.size());
                    dict.add(Arrays.copyOfRange(c,off+2,off+2+len)); cachedBytes+=len;
                }
            }
            if(dict.size()!=expected) throw bad();
        }
        byte[] expand(byte[] a,int depth) throws IOException {
            if(depth>32) throw bad();
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            int bitLength=a.length*8;
            for(int i=0;i<bitLength;) {
                long code=0;
                int start=i>>>3;
                for(int k=0;k<5;k++) code=(code<<8)|(start+k<a.length?(a[start+k]&255):0);
                code=(code>>>(8-(i&7)))&0xffffffffL;
                long entry=table[(int)(code>>>24)];
                int len=(int)(entry&31);
                if(len<1) throw bad();
                long value=entry>>>8;
                if((entry&128)==0) {
                    while(len<=32&&(code>>>(32-len))<min[len]) len++;
                    if(len>32) throw bad();
                    value=max[len];
                }
                if((i+=len)>bitLength) break;
                long key=value-(code>>>(32-len));
                if(key<0||key>=dict.size()) throw bad();
                int k=(int)key; byte[] phrase=dict.get(k);
                if(!decoded.get(k)) {
                    if(visiting.get(k)) throw bad();
                    visiting.set(k); byte[] expanded=expand(phrase,depth+1); visiting.clear(k);
                    cachedBytes+=expanded.length-phrase.length;
                    if(cachedBytes>LIMIT) throw bad();
                    dict.set(k,expanded); decoded.set(k); phrase=expanded;
                }
                if(out.size()+phrase.length>LIMIT) throw bad();
                out.write(phrase,0,phrase.length);
            }
            return out.toByteArray();
        }
    }
}
