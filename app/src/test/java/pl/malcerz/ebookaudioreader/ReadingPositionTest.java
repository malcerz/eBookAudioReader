package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
public class ReadingPositionTest {
    @Test public void searchWrapsAndPreservesPolishOffsets(){
        String s="Łódź x ŁÓDŹ";
        assertEquals(7,ReadingPosition.find(s,"łódź",1,true));
        assertEquals(0,ReadingPosition.find(s,"łódź",8,true));
        assertEquals(7,ReadingPosition.find(s,"łódź",-1,false));
        assertEquals(-1,ReadingPosition.find(s,"lodz",0,true));
    }
    @Test public void circularCutoutUsesNarrowerChordNearEdge(){
        var h=new Slots.Hole(40,0,60,20,true);
        var middle=Slots.forRow(0,100,9,11,List.of(h),0);
        assertEquals(40,middle.get(0).right(),.01);
        var edge=Slots.forRow(0,100,0,2,List.of(h),0);
        assertEquals(44,edge.get(0).right(),.01);
        assertEquals(56,edge.get(1).left(),.01);
        assertEquals(45,h.scaled(.5f).left(),.01);
        assertEquals(1,Slots.forRow(0,100,20,25,List.of(h),0).size());
    }
}
