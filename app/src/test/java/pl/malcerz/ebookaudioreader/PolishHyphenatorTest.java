package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;

public class PolishHyphenatorTest {
    private PolishHyphenator load() throws IOException {
        return new PolishHyphenator(new InputStreamReader(
                new FileInputStream("src/main/assets/hyph-pl.tex"),StandardCharsets.UTF_8));
    }
    @Test public void polishPatterns() throws IOException {
        var h=load();
        assertArrayEquals(new int[]{4,7,9},h.points("przykładowy"));
        assertArrayEquals(new int[]{4},h.points("opływać"));
        assertArrayEquals(new int[]{2,5},h.points("wycięcie"));
        assertArrayEquals(new int[]{4,9},h.points("przestrzeni"));
        assertArrayEquals(new int[]{5},h.points("książka"));
        assertArrayEquals(new int[]{3,5},h.points("CZYTANIE"));
    }
    @Test public void exceptionsAndUnsupportedWords() throws IOException {
        var h=load();
        assertArrayEquals(new int[]{2,5},h.points("bynajmniej"));
        assertArrayEquals(new int[]{2},h.points("mama"));
        assertEquals(0,h.points("kot").length);
        assertEquals(0,h.points("abc123").length);
    }
}
