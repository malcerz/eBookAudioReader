package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import static org.junit.Assert.*;

public class BookImporterTest {
    private void put(ZipOutputStream zip,String path,String text) throws IOException {
        zip.putNextEntry(new ZipEntry(path));zip.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
    @Test public void epubUsesSpineNotZipOrder() throws Exception {
        File f=File.createTempFile("test",".epub");
        try {
            try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))) {
                put(z,"META-INF/container.xml","<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
                put(z,"OPS/book.opf","<package><manifest><item id='b' href='b.xhtml' media-type='application/xhtml+xml'/><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='a'/><itemref idref='b'/></spine></package>");
                put(z,"OPS/b.xhtml","<html><body><p>Drugi rozdział.</p></body></html>");
                put(z,"OPS/a.xhtml","<html><body><p>Zażółć <b>gęślą</b> jaźń.</p><script>bad()</script><p>A &amp; B.</p></body></html>");
            }
            assertEquals("Zażółć gęślą jaźń.\n\nA & B.\n\nDrugi rozdział.",BookImporter.read(f,"test.epub"));
        } finally { f.delete(); }
    }
    @Test public void palmDocLiteralAndBackReference() throws Exception {
        assertArrayEquals("abcabc a".getBytes(StandardCharsets.UTF_8),MobiText.palm(new byte[]{97,98,99,(byte)0x80,24,(byte)0xe1}));
        assertArrayEquals(new byte[]{1,2,3},MobiText.strip(new byte[]{1,2,3,(byte)0x81},2));
    }
    @Test public void legacyMobiText() throws Exception {
        byte[] html="<html><body><p>Polska książka.</p></body></html>".getBytes(StandardCharsets.UTF_8);
        int off=96, textOff=off+40;
        ByteBuffer b=ByteBuffer.allocate(textOff+html.length).order(ByteOrder.BIG_ENDIAN);
        b.position(60);b.put("BOOKMOBI".getBytes(StandardCharsets.US_ASCII));b.position(76);b.putShort((short)2);
        b.putInt(off);b.putInt(0);b.putInt(textOff);b.putInt(0);
        b.position(off);b.putShort((short)1);b.putShort((short)0);b.putInt(html.length);b.putShort((short)1);b.putShort((short)4096);b.putInt(0);
        b.put("MOBI".getBytes(StandardCharsets.US_ASCII));b.putInt(24);b.putInt(2);b.putInt(65001);b.putInt(0);b.putInt(6);b.position(textOff);b.put(html);
        File f=File.createTempFile("test",".mobi");
        try { java.nio.file.Files.write(f.toPath(),b.array()); assertEquals("Polska książka.",BookImporter.read(f,"test.mobi")); }
        finally { f.delete(); }
    }
    private byte[] image(){return java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+Xq1sAAAAASUVORK5CYII=");}
    @Test public void epubIllustrationsPreserveTextOffsets()throws Exception{
        File f=File.createTempFile("images",".epub");
        try{
            try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){
                put(z,"META-INF/container.xml","<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
                put(z,"OPS/book.opf","<package><manifest><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/><item id='c' href='cover.png' properties='cover-image' media-type='image/png'/></manifest><spine><itemref idref='a'/></spine></package>");
                put(z,"OPS/a.xhtml","<html><body><p>Alfa</p><img src='cover.png'/><p>Beta</p><img src='cover.png'/></body></html>");
                z.putNextEntry(new ZipEntry("OPS/cover.png"));z.write(image());z.closeEntry();
            }
            BookPages.Book book=BookImporter.readBook(f,"images.epub");
            assertEquals("Alfa\n\nBeta",book.text());
            assertEquals(2,book.images().size());assertEquals(6,book.images().get(0).offset());assertEquals(10,book.images().get(1).offset());
            BookImages.Layout layout=new BookImages.Layout(book.text(),book.images());
            assertEquals("Alfa\n\n\ufffcBeta\ufffc",layout.text);
            assertEquals(6,layout.plain(7));assertEquals(7,layout.visual(6,true));
            assertEquals(10,layout.plain(layout.text.length()));
            File sidecar=File.createTempFile("book",".images");
            try{BookImages.save(sidecar,book.text(),book.images());assertEquals(2,BookImages.load(sidecar,book.text()).size());assertTrue(BookImages.load(sidecar,"Other book").isEmpty());}finally{sidecar.delete();}
        }finally{f.delete();}
    }
    @Test public void multipleImagesAtSameOffsetAndImageOnly(){
        BookImages.Layout l=new BookImages.Layout("",java.util.List.of(new BookImages.Image(0,image()),new BookImages.Image(0,image())));
        assertEquals(2,l.text.length());assertEquals(0,l.plain(2));assertEquals(0,l.visual(0,false));assertEquals(2,l.visual(0,true));assertEquals(1,l.indexAt(1));
    }
    @Test public void mobiImageRecords()throws Exception{
        byte[] html="<p>Alfa</p><img recindex='00001'/><p>Beta</p>".getBytes(StandardCharsets.UTF_8);
        byte[] img=image();int off=102,header=128,textOff=off+header,imageOff=textOff+html.length;
        ByteBuffer b=ByteBuffer.allocate(imageOff+img.length).order(ByteOrder.BIG_ENDIAN);
        b.position(60);b.put("BOOKMOBI".getBytes(StandardCharsets.US_ASCII));b.position(76);b.putShort((short)3);
        b.putInt(off);b.putInt(0);b.putInt(textOff);b.putInt(0);b.putInt(imageOff);b.putInt(0);
        b.position(off);b.putShort((short)1);b.putShort((short)0);b.putInt(html.length);b.putShort((short)1);b.putShort((short)4096);b.putInt(0);
        b.put("MOBI".getBytes(StandardCharsets.US_ASCII));b.putInt(100);b.putInt(2);b.putInt(65001);b.putInt(0);b.putInt(6);
        b.position(off+108);b.putInt(2);b.position(textOff);b.put(html);b.put(img);
        File f=File.createTempFile("images",".mobi");
        try{java.nio.file.Files.write(f.toPath(),b.array());BookPages.Book book=BookImporter.readBook(f,"images.mobi");assertEquals("Alfa\n\nBeta",book.text());assertEquals(1,book.images().size());assertEquals(6,book.images().get(0).offset());}finally{f.delete();}
    }
}
