package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import static org.junit.Assert.*;
public class CalibrationMathTest {
    @Test public void capturesIntroAndPace(){
        double slope=CalibrationMath.slope(300,40000,600,70000);
        assertEquals(100.0,slope,.001);
        assertEquals(10000,CalibrationMath.estimate(0,300,40000,slope));
        assertEquals(55000,CalibrationMath.estimate(450,300,40000,slope));
        assertEquals(450,CalibrationMath.inverse(55000,300,40000,slope));
        assertEquals(100000,CalibrationMath.estimate(900,600,70000,slope));
    }
    @Test public void rejectsReversedOrDuplicatePoints(){
        assertFalse(CalibrationMath.valid(200,1000,100,2000));
        assertFalse(CalibrationMath.valid(100,2000,200,1000));
        assertFalse(CalibrationMath.valid(100,1000,100,2000));
    }
}
