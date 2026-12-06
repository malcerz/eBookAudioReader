package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import static org.junit.Assert.*;
import java.text.BreakIterator;
import java.util.Locale;
public class CutoutWordSplitTest {
    private CutoutWordSplit.Split split(String s,int left,int right){
        BreakIterator b=BreakIterator.getCharacterInstance(Locale.ROOT);b.setText(s);
        return CutoutWordSplit.find(s,0,s.length(),left,right,b::following,(a,z)->s.codePointCount(a,z));
    }
    @Test public void splitsAtPhysicalGapWithoutDictionary(){
        var s=split("przerywa tekst",4,4);
        assertNotNull(s);assertEquals(4,s.cut());assertEquals(8,s.wordEnd());
    }
    @Test public void refusesTailThatCannotFit(){assertNull(split("przerywa",4,3));}
    @Test public void normalSpaceIsNotAWordSplit(){assertNull(split("tekst dalej",5,7));}
    @Test public void noSplitIfEntireTextFits(){assertNull(split("tekst",5,7));}
    @Test public void doesNotBreakSurrogatePair(){
        String s="ab\uD83D\uDE00cd";
        var result=split(s,3,2);assertNotNull(result);assertEquals(4,result.cut());
    }
    @Test public void grayDirectionAndClamp(){
        assertEquals(150f,FontGrayGesture.adjust(100,50,255),.001f);
        assertEquals(50f,FontGrayGesture.adjust(100,-50,255),.001f);
        assertEquals(255f,FontGrayGesture.adjust(200,100,255),.001f);
        assertEquals(0f,FontGrayGesture.adjust(20,-100,255),.001f);
    }
}
