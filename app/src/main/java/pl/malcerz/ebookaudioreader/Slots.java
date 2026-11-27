package pl.malcerz.ebookaudioreader;

import java.util.ArrayList;
import java.util.List;

/** Geometry only: subtract each forbidden horizontal interval from a row. */
public final class Slots {
    public record Hole(float left, float top, float right, float bottom) {}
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
