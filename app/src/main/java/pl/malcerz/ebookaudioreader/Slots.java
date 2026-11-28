package pl.malcerz.ebookaudioreader;

import java.util.ArrayList;
import java.util.List;

/** Geometry only: subtract each forbidden horizontal interval from a row. */
public final class Slots {
    public record Hole(float left,float top,float right,float bottom,boolean rounded) {
        public Hole(float left,float top,float right,float bottom) { this(left,top,right,bottom,false); }
        public Hole scaled(float scale) {
            // Explicit manual calibration only for compact, rounded camera holes.
            if(!rounded)return this;
            float cx=(left+right)/2,cy=(top+bottom)/2;
            float rx=(right-left)*Math.max(.5f,Math.min(1,scale))/2;
            float ry=(bottom-top)*Math.max(.5f,Math.min(1,scale))/2;
            return new Hole(cx-rx,cy-ry,cx+rx,cy+ry,true);
        }
    }
    public record Span(float left, float right) {
        public float width() { return right - left; }
    }

    public static List<Span> forRow(float left, float right, float top, float bottom,
                                    List<Hole> holes, float clearance) {
        List<Span> result = new ArrayList<>();
        if (right <= left) return result;
        result.add(new Span(left, right));
        for (Hole h : holes) {
            if (h.bottom() + clearance <= top || h.top() - clearance >= bottom) continue;
            float a = h.left() - clearance, b = h.right() + clearance;
            if(h.rounded()) {
                float cx=(h.left()+h.right())/2,cy=(h.top()+h.bottom())/2;
                float rx=(h.right()-h.left())/2+clearance,ry=(h.bottom()-h.top())/2+clearance;
                if(rx<=0||ry<=0)continue;
                float nearest=Math.max(top,Math.min(bottom,cy));
                float dy=(nearest-cy)/ry;
                if(Math.abs(dy)>=1)continue;
                float extent=rx*(float)Math.sqrt(1-dy*dy);
                a=cx-extent;b=cx+extent;
            }
            List<Span> next = new ArrayList<>();
            for (Span s : result) {
                if (b <= s.left() || a >= s.right()) next.add(s);
                else {
                    if (a > s.left()) next.add(new Span(s.left(), Math.min(a, s.right())));
                    if (b < s.right()) next.add(new Span(Math.max(b, s.left()), s.right()));
                }
            }
            result = next;
        }
        return result;
    }
}
