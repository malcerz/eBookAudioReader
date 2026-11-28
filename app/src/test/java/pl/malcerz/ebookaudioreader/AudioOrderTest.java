package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class AudioOrderTest {
    @Test public void naturalNumbers(){
        List<String> files=new ArrayList<>(Arrays.asList("Rozdział 10.mp3","Rozdział 2.mp3","Rozdział 1.mp3"));
        files.sort(AudioOrder::compare);
        assertEquals(Arrays.asList("Rozdział 1.mp3","Rozdział 2.mp3","Rozdział 10.mp3"),files);
    }
    @Test public void fileTypes(){
        assertTrue(AudioOrder.supported("book.M4B","application/octet-stream"));
        assertTrue(AudioOrder.supported("a","audio/mpeg"));
        assertFalse(AudioOrder.supported("cover.jpg","image/jpeg"));
    }
}
