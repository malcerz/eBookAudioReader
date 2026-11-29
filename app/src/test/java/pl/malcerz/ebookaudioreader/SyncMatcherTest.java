package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class SyncMatcherTest{
    @Test public void polishAndPunctuation(){
        SyncMatcher m=new SyncMatcher("Wstęp. Zażółć gęślą jaźń, idziemy dziś do domu. Koniec.");
        SyncMatcher.Hit h=m.find(Arrays.asList("zażółć","gęślą","jaźń","idziemy","dziś","do","domu"),0);
        assertNotNull(h);assertEquals(1,h.bookWord());assertEquals(7,h.length());
    }
    @Test public void repeatedPhraseRejected(){
        SyncMatcher m=new SyncMatcher("nie wiem czy to dobry pomysł. Inne słowa. nie wiem czy to dobry pomysł.");
        assertNull(m.find(Arrays.asList("nie","wiem","czy","to","dobry","pomysł"),0));
    }
    @Test public void oneWrongWordStillFindsAnchor(){
        SyncMatcher m=new SyncMatcher("Wstęp. To jest bardzo ciekawy fragment polskiej książki.");
        assertNotNull(m.find(Arrays.asList("to","jest","bardzo","inny","fragment","polskiej","książki"),0));
    }
}
