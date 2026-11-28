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
}
