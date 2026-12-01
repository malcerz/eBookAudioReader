package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import static org.junit.Assert.*;
public class ParagraphSpacingTest {
    @Test public void extraIsTenPercent(){assertEquals(2.4f,ParagraphSpacing.extra(24f),.0001f);}
    @Test public void blankLinesAreOneSeparator(){String s="abc\n\n  \n\tdef";assertEquals(s.indexOf("def"),ParagraphSpacing.skip(s,3,s.length()));}
    @Test public void stopsAtLayoutLimit(){assertEquals(4,ParagraphSpacing.skip("a\n\n\n\nb",1,4));}
}
