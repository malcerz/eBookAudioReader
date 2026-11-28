package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;
public class BookPagesTest {
    private void put(ZipOutputStream z,String path,String body)throws IOException{
        z.putNextEntry(new ZipEntry(path));z.write(body.getBytes(StandardCharsets.UTF_8));z.closeEntry();
    }
    @Test public void publisherPageListAndInlineMarkers()throws Exception{
        File f=File.createTempFile("pages",".epub");
        try{
            try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){
                put(z,"META-INF/container.xml","<container><rootfiles><rootfile full-path='OPS/book.opf'/></rootfiles></container>");
                put(z,"OPS/book.opf","<package><manifest><item id='n' href='nav.xhtml' properties='nav' media-type='application/xhtml+xml'/><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='a'/></spine></package>");
                put(z,"OPS/nav.xhtml","<html><body><nav epub:type='page-list'><ol><li><a href='a.xhtml#p7'>7</a></li></ol></nav></body></html>");
                put(z,"OPS/a.xhtml","<html><body><p id='p7'>Pierwszy.</p><span epub:type='pagebreak' title='8'></span><p>Drugi.</p></body></html>");
            }
            BookPages.Book b=BookImporter.readBook(f,"x.epub");
            assertEquals("Pierwszy.\n\nDrugi.",b.text());
            assertEquals(2,b.marks().size());
            assertEquals("7",b.marks().get(0).label());
            assertEquals(0,b.marks().get(0).offset());
            assertEquals("8",b.marks().get(1).label());
            assertEquals(b.text().indexOf("Drugi"),BookPages.byLabel(b.marks(),"8"));
            assertEquals(1,BookPages.floor(b.marks(),b.text().length()-1));
        }finally{f.delete();}
    }
    @Test public void metadataBelongsToExactText()throws Exception{
        File f=File.createTempFile("pages",".bin");
        try{
            BookPages.Book b=new BookPages.Book("abc",List.of(new BookPages.Mark(1,"12")));
            BookPages.save(f,b);assertEquals(b.marks(),BookPages.load(f,"abc"));
            assertTrue(BookPages.load(f,"xyz").isEmpty());
        }finally{f.delete();}
    }
}
