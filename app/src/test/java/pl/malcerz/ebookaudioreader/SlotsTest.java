package pl.malcerz.ebookaudioreader;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class SlotsTest {
    @Test public void centralHoleProducesTwoSpans() {
        var spans=Slots.forRow(0,400,0,25,List.of(new Slots.Hole(180,0,220,30)),3);
        assertEquals(List.of(new Slots.Span(0,177),new Slots.Span(223,400)),spans);
    }
    @Test public void rowsBelowHoleUseFullWidth() {
        assertEquals(List.of(new Slots.Span(0,400)),
            Slots.forRow(0,400,34,60,List.of(new Slots.Hole(180,0,220,30)),3));
    }
    @Test public void edgeHoleAndMultipleHoles() {
        assertEquals(List.of(new Slots.Span(43,177),new Slots.Span(223,400)),
            Slots.forRow(0,400,0,25,List.of(new Slots.Hole(0,0,40,30),
              new Slots.Hole(180,0,220,30)),3));
    }
    @Test public void entireRowBlocked() {
        assertTrue(Slots.forRow(0,400,0,25,List.of(new Slots.Hole(0,0,400,30)),0).isEmpty());
    }
    @Test public void landscapeHoleOnlyAffectsIntersectingRows() {
        var h=List.of(new Slots.Hole(0,100,35,140));
        assertEquals(List.of(new Slots.Span(38,600)),Slots.forRow(0,600,110,130,h,3));
        assertEquals(List.of(new Slots.Span(0,600)),Slots.forRow(0,600,150,180,h,3));
    }
}
