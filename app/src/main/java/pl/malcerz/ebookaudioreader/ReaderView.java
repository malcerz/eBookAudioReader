package pl.malcerz.ebookaudioreader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.icu.text.BreakIterator;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

final class ReaderView extends View {
    interface Listener {
        void menu();
        void position(int offset);
        void word(String word, int start, int end);
    }
    private record Run(int start, int end, float left, float right, float baseline,
                       float top, float bottom, float extra, boolean hyphen) {}
    private record Fit(int end, boolean hyphen) {}
    private record Page(int end, List<Run> runs) {}
    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final BreakIterator breaks = BreakIterator.getLineInstance(new Locale("pl"));
    private final BreakIterator graphemes = BreakIterator.getCharacterInstance(new Locale("pl"));
    private final BreakIterator words = BreakIterator.getWordInstance(new Locale("pl"));
    private final ArrayDeque<Integer> history = new ArrayDeque<>();
    private final Listener listener;
    private final PolishHyphenator hyphenator;
    private final GestureDetector gestures;
    private List<Slots.Hole> actual = new ArrayList<>();
    private String text = "";
    private int anchor;
    private Profile profile;
    private Page page = new Page(0, java.util.Collections.emptyList());
    private boolean dirty = true, simulate;

    ReaderView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        try {
            hyphenator = new PolishHyphenator(new java.io.InputStreamReader(
                    context.getAssets().open("hyph-pl.tex"), java.nio.charset.StandardCharsets.UTF_8));
        } catch(java.io.IOException e) { throw new IllegalStateException("Missing Polish hyphenation patterns",e); }
        paint.setTypeface(Typeface.SERIF);
        paint.setTextLocale(new Locale("pl"));
        setOnApplyWindowInsetsListener((v, insets) -> {
            updateCutout(insets);
            return insets;
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (e.getX() < getWidth()*.30f) previous();
                else if (e.getX() > getWidth()*.70f) next();
                else listener.menu();
                performClick();
                return true;
            }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || b == null) return false;
                float dx = b.getX()-a.getX();
                if (Math.abs(dx) < dp(35) || Math.abs(dx) < Math.abs(b.getY()-a.getY())) return false;
                if (dx < 0) next(); else previous();
                return true;
            }
            @Override public void onLongPress(MotionEvent e) { selectWord(e.getX(), e.getY()); }
        });
        setContentDescription("Czytnik. Lewa i prawa strona zmieniają stronę, środek otwiera menu.");
    }

    float dp(float v) { return v * getResources().getDisplayMetrics().density; }
    void setBook(String value, int offset) {
        text = value;
        breaks.setText(text); graphemes.setText(text); words.setText(text);
        anchor = Math.max(0, Math.min(offset, Math.max(0, text.length()-1)));
        if (anchor > 0 && !graphemes.isBoundary(anchor)) anchor = graphemes.preceding(anchor);
        history.clear();
        changed();
    }
    int getAnchor() { return anchor; }
    int length() { return text.length(); }
    void setProfile(Profile p) { profile = p; history.clear(); changed(); }
    void setSimulate(boolean value) { simulate = value; history.clear(); changed(); }
    private void changed() { dirty = true; invalidate(); }

    private void updateCutout(WindowInsets insets) {
        List<Slots.Hole> holes = new ArrayList<>();
        DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
        int[] loc = new int[2]; getLocationOnScreen(loc);
        if (cutout != null) for (Rect r : cutout.getBoundingRects()) {
            holes.add(new Slots.Hole(r.left-loc[0],r.top-loc[1],r.right-loc[0],r.bottom-loc[1]));
        }
        if (!holes.equals(actual)) { actual = holes; history.clear(); changed(); }
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
        super.onSizeChanged(w,h,ow,oh); history.clear(); changed();
        post(() -> updateCutout(getRootWindowInsets()));
    }
    private List<Slots.Hole> holes() {
        List<Slots.Hole> result = new ArrayList<>(actual);
        if (simulate) result.add(new Slots.Hole(getWidth()/2f-dp(13),0,
                getWidth()/2f+dp(13),dp(26)));
        return result;
    }
    private void configure() {
        paint.setColor(Color.rgb(profile.gray,profile.gray,profile.gray));
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,profile.size,getResources().getDisplayMetrics()));
        paint.setLetterSpacing(profile.letters/100f);
        paint.setWordSpacing(dp(profile.words));
    }
    private static boolean horizontalSpace(char c) { return c==' ' || c=='\t'; }
    private int trimEnd(int start,int end) {
        while(end>start && horizontalSpace(text.charAt(end-1))) end--;
        return end;
    }
    private int skipSpaces(int pos) {
        while(pos<text.length() && horizontalSpace(text.charAt(pos))) pos++;
        return pos;
    }

    private boolean orphanAt(int start,int end,int paraEnd) {
        int visible=trimEnd(start,end);
        if(visible>=paraEnd || visible<=start) return false;
        int last=visible-1;
        char c=Character.toLowerCase(text.charAt(last));
        if("aiouwz".indexOf(c)<0) return false;
        return last==0 || !Character.isLetterOrDigit(text.charAt(last-1));
    }
    private String display(int start,int end,boolean hyphen) {
        return text.substring(start,end)+(hyphen?"-":"");
    }
    /** Prefer the longest legal break, including a Polish pattern-based hyphenation point. */
    private Fit fit(int start,int end,float width,boolean full) {
        int best=start, relaxed=start;
        int b=breaks.following(start);
        while(b!=BreakIterator.DONE) {
            int candidate=Math.min(b,end);
            if(paint.measureText(text,start,trimEnd(start,candidate))>width) break;
            relaxed=candidate;
            if(!orphanAt(start,candidate,end)) best=candidate;
            if(candidate==end) return new Fit(candidate,false);
            b=breaks.next();
        }
        // Try the word immediately after the last fitting break, even if an orphan
        // preposition must accompany it. Recover the entire word after a prior split.
        int wordStart=skipSpaces(relaxed);
        while(wordStart<end && !Character.isLetter(text.charAt(wordStart))
                && !horizontalSpace(text.charAt(wordStart))) wordStart++;
        if(wordStart<end && Character.isLetter(text.charAt(wordStart))) {
            int original=wordStart;
            while(original>0 && Character.isLetter(text.charAt(original-1))) original--;
            int wordEnd=wordStart;
            while(wordEnd<end && Character.isLetter(text.charAt(wordEnd))) wordEnd++;
            for(int split:hyphenator.points(text.substring(original,wordEnd))) {
                int point=original+split;
                if(point<=wordStart || point<=best || point-wordStart<2) continue;
                if(paint.measureText(display(start,point,true))<=width) best=point;
            }
            if(best>relaxed) return new Fit(best,true);
        }
        if(best>start) return new Fit(best,false);
        if(!full) return new Fit(start,false);
        // In extremely narrow configurations or for unsplittable tokens, prefer a
        // fitting word boundary. Grapheme fallback is only for oversized tokens.
        if(relaxed>start) return new Fit(relaxed,false);
        int safe=start;
        b=graphemes.following(start);
        while(b!=BreakIterator.DONE && b<=end) {
            if(paint.measureText(text,start,b)>width) break;
            safe=b;
            if(b==end) break;
            b=graphemes.next();
        }
        return new Fit(safe>start?safe:Math.min(end,graphemes.following(start)),false);
    }

    private Page layout(int start) {
        List<Run> runs = new ArrayList<>();
        if(profile==null || getWidth()==0 || getHeight()==0) return new Page(start,runs);
        configure();
        Paint.FontMetrics fm=paint.getFontMetrics();
        float glyphHeight=fm.bottom-fm.top;
        float step=Math.max(glyphHeight,(fm.descent-fm.ascent)*profile.line);
        float left=Math.min(dp(profile.left),getWidth()*.35f);
        float right=getWidth()-Math.min(dp(profile.right),getWidth()*.35f);
        float top=Math.min(dp(profile.top),getHeight()*.25f);
        float bottom=getHeight()-Math.min(dp(profile.bottom),getHeight()*.25f);
        List<Slots.Hole> holes=holes();
        int pos=start;
        for(float y=top; y+glyphHeight<=bottom+.01f && pos<text.length(); y+=step) {
            List<Slots.Span> spans=Slots.forRow(left,right,y,y+glyphHeight,holes,dp(profile.clearance));
            if(spans.isEmpty()) continue;
            pos=skipSpaces(pos);
            if(pos>=text.length()) break;
            if(text.charAt(pos)=='\n') { pos++; continue; }
            int paraEnd=text.indexOf('\n',pos);
            if(paraEnd<0) paraEnd=text.length();
            boolean full=spans.size()==1 && spans.get(0).left()==left && spans.get(0).right()==right;
            for(Slots.Span span:spans) {
                if(pos>=paraEnd) break;
                float x=span.left()+dp(1), r=span.right()-dp(1);
                if(r<=x) continue;
                Fit fit=fit(pos,paraEnd,r-x,full);
                int end=fit.end();
                if(end<=pos) continue;
                int visible=trimEnd(pos,end);
                if(visible>pos) {
                    float extra=0;
                    if(profile.justify && end<paraEnd) {
                        int spaces=0;
                        for(int i=pos;i<visible;i++) if(text.charAt(i)==' ') spaces++;
                        if(spaces>0) {
                            String shown=display(pos,visible,fit.hyphen());
                            float natural=paint.measureText(shown);
                            float remaining=Math.max(0,r-x-natural);
                            // Fill the available span exactly without adding fictitious characters.
                            // Use the actual measured effect of word spacing (including font shaping).
                            if(remaining>0) {
                                float base=dp(profile.words);
                                paint.setWordSpacing(base+1f);
                                float perPixel=paint.measureText(shown)-natural;
                                paint.setWordSpacing(base);
                                if(perPixel>0.001f) extra=remaining/perPixel;
                            }
                        }
                    }
                    runs.add(new Run(pos,visible,x,r,y-fm.top,y,y+glyphHeight,extra,fit.hyphen()));
                }
                pos=skipSpaces(end);
                if(pos>=paraEnd) {
                    if(pos<text.length() && text.charAt(pos)=='\n') pos++;
                    break;
                }
            }
        }
        return new Page(pos,runs);
    }

    private void ensurePage() { if(dirty) { page=layout(anchor); dirty=false; } }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(profile==null) return;
        canvas.drawColor(profile.bg);
        ensurePage();
        for(Run run:page.runs()) {
            paint.setWordSpacing(dp(profile.words)+run.extra());
            canvas.save();
            canvas.clipRect(run.left()-dp(1),run.top(),run.right()+dp(1),run.bottom());
            canvas.drawText(display(run.start(),run.end(),run.hyphen()),run.left(),run.baseline(),paint);
            canvas.restore();
        }
        paint.setWordSpacing(dp(profile.words));
        if(simulate) {
            mask.setColor(Color.BLACK);
            canvas.drawCircle(getWidth()/2f,dp(13),dp(13),mask);
        }
    }

    private void next() {
        ensurePage();
        if(page.end()<=anchor || page.end()>=text.length()) return;
        history.push(anchor); anchor=page.end(); changed(); listener.position(anchor);
    }
    private void previous() {
        if(anchor<=0) return;
        if(!history.isEmpty()) anchor=history.pop();
        else {
            // Bounded reconstruction after changing settings or reopening a book.
            int start=Math.max(0,anchor-8192);
            if(start>0) { int b=breaks.following(start); if(b!=BreakIterator.DONE && b<anchor) start=b; }
            int cursor=start;
            while(cursor<anchor) {
                int end=layout(cursor).end();
                if(end<=cursor || end>=anchor) break;
                cursor=end;
            }
            anchor=cursor;
        }
        changed(); listener.position(anchor);
    }
    private void selectWord(float x,float y) {
        ensurePage();
        for(Run run:page.runs()) {
            if(y<run.top() || y>run.bottom() || x<run.left() || x>run.right()) continue;
            paint.setWordSpacing(dp(profile.words)+run.extra());
            float local=x-run.left();
            if(local>paint.measureText(text,run.start(),run.end())) break;
            int at=run.start()+paint.breakText(text,run.start(),run.end(),true,local,null);
            at=Math.min(run.end()-1,Math.max(run.start(),at));
            int a=words.preceding(at+1), b=words.following(at);
            if(a!=BreakIterator.DONE && b!=BreakIterator.DONE && b>a)
                listener.word(text.substring(a,b),a,b);
            break;
        }
        paint.setWordSpacing(dp(profile.words));
    }
    @Override public boolean onTouchEvent(MotionEvent event) { return gestures.onTouchEvent(event); }
    @Override public boolean performClick() { super.performClick(); return true; }
}
