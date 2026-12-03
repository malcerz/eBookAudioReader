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
    @Test public void choosesVerifiedWordNearPlaybackNotLongestRun(){
        SyncMatcher m=new SyncMatcher("Wstęp. Jeden dwa trzy cztery pięć sześć siedem osiem dziewięć dziesięć.");
        List<String> audio=Arrays.asList("jeden","dwa","trzy","cztery","pięć","błąd","siedem","osiem","dziewięć","dziesięć");
        SyncMatcher.Hit longest=m.find(audio,0);
        assertNotNull(longest);
        assertEquals(0,longest.audioWord());
        SyncMatcher.Hit near=m.find(audio,0,8);
        assertNotNull(near);
        assertEquals(6,near.audioWord());
        assertEquals(7,near.bookWord());
        assertEquals(4,near.length());
    }
    @Test public void lastHeardDoesNotUsePercentage(){
        SyncMatcher m=new SyncMatcher("Początek książki. Jeden dwa trzy cztery pięć sześć siedem osiem dziewięć dziesięć. Koniec.");
        SyncMatcher.Hit h=m.findLastHeard(Arrays.asList("jeden","dwa","trzy","cztery","pięć","błąd","siedem","osiem","dziewięć","dziesięć"));
        assertNotNull(h);assertEquals(6,h.audioWord());assertEquals(4,h.length());
        assertEquals("dziesięć",m.book.get(h.bookWord()+h.length()-1).text());
    }
    @Test public void lastHeardRejectsRepeatedText(){
        SyncMatcher m=new SyncMatcher("nie wiem czy to dobry pomysł. Inne słowa. nie wiem czy to dobry pomysł.");
        assertNull(m.findLastHeard(Arrays.asList("nie","wiem","czy","to","dobry","pomysł")));
    }
    @Test public void lastHeardDoesNotSelectIsolatedCoincidence(){
        SyncMatcher m=new SyncMatcher("jeden dwa trzy cztery pięć sześć siedem osiem dziewięć dziesięć");
        SyncMatcher.Hit h=m.findLastHeard(Arrays.asList("jeden","dwa","trzy","cztery","pięć","błąd","błąd","błąd","błąd","dziesięć"));
        assertNotNull(h);assertEquals("pięć",m.book.get(h.bookWord()+h.length()-1).text());
    }
}
