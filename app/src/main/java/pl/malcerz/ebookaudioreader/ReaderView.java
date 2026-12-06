package pl.malcerz.ebookaudioreader;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;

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
        void paginationChanged();
        void fontSizeChanged(float size);
        void fontGrayChanged(int gray);
    }
    private record Run(int start, int end, float left, float right, float baseline,
                       float top, float bottom, float extra, boolean hyphen) {}
    private record Fit(int end, boolean hyphen) {}
    private record Row(int start,float top) {}
    private record Picture(int image,float left,float top,float right,float bottom) {}
    private record Page(int end, List<Run> runs,List<Row> rows,float height,List<Picture> pictures) {
        Page(int end,List<Run> runs,List<Row> rows,float height){this(end,runs,rows,height,java.util.Collections.emptyList());}
    }
    private record Strip(int start,Page page,float origin) {}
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
    private String text = "",plainText="";
    private BookImages.Layout imageLayout=new BookImages.Layout("",java.util.Collections.emptyList());
    private final java.util.Map<Integer,int[]> imageSizes=new java.util.HashMap<>();
    private final android.util.LruCache<Integer,android.graphics.Bitmap> bitmaps=new android.util.LruCache<Integer,android.graphics.Bitmap>(24*1024*1024){
        @Override protected int sizeOf(Integer id,android.graphics.Bitmap bitmap){return bitmap.getAllocationByteCount();}
    };
    private final Paint imagePaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private int[] imageSize(int index){
        int[] old=imageSizes.get(index);if(old!=null)return old;
        byte[] bytes=imageLayout.images.get(index).bytes();
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();options.inJustDecodeBounds=true;
        android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        int[] size={Math.max(1,options.outWidth),Math.max(1,options.outHeight)};
        imageSizes.put(index,size);return size;
    }
    private android.graphics.Bitmap imageBitmap(int index){
        android.graphics.Bitmap old=bitmaps.get(index);if(old!=null)return old;
        byte[] bytes=imageLayout.images.get(index).bytes();int[] size=imageSize(index);
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();
        int sample=1;while(Math.max(size[0],size[1])/(long)sample>2048||(long)(size[0]/sample)*(size[1]/sample)>2000000L)sample*=2;
        options.inSampleSize=sample;
        try{
            android.graphics.Bitmap bitmap=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
            if(bitmap!=null)bitmaps.put(index,bitmap);return bitmap;
        }catch(RuntimeException|OutOfMemoryError ex){return null;}
    }
    private int anchor;
    private int matchStart=-1,matchEnd=-1;
    private List<BookPages.Mark> publisherPages=java.util.Collections.emptyList();
    private final ArrayList<Integer> screenStarts=new ArrayList<>();
    private int referenceWidth,referenceHeight;
    private List<Slots.Hole> referenceHoles=java.util.Collections.emptyList();
    private boolean indexComplete;
    private final Runnable indexTask=this::indexSlice;
    private Profile profile;
    private Page page = new Page(0, java.util.Collections.emptyList(),java.util.Collections.emptyList(),0);
    private final ArrayList<Strip> strips=new ArrayList<>();
    private float scrollY;
    private boolean dragging;
    private boolean pinching, multiTouch;
    private boolean grayCandidate,grayDragging;
    private float grayValue;
    private float pinchSpan, pinchSize;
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
            @Override public boolean onDown(MotionEvent e) {
                grayCandidate=profile!=null&&getWidth()>0&&e.getX()>=getWidth()-Math.min(dp(32),getWidth()*.12f);
                grayDragging=false;
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (e.getY() < getHeight()*.20f) previous();
                else if (e.getY() >= getHeight()*.80f) next();
                else listener.menu();
                performClick();
                return true;
            }
            @Override public boolean onScroll(MotionEvent a,MotionEvent b,float dx,float dy) {
                if(a==null||b==null) return false;
                if(grayDragging){
                    changeGray(dy);return true;
                }
                if(grayCandidate){
                    grayCandidate=false;
                    if(Math.abs(b.getY()-a.getY())>Math.abs(b.getX()-a.getX())){
                        grayDragging=true;grayValue=profile.gray;
                        changeGray(a.getY()-b.getY());return true;
                    }
                }
                if(!dragging && Math.abs(b.getY()-a.getY())<=Math.abs(b.getX()-a.getX())) return false;
                if(!dragging) beginScroll();
                if(dragging) scrollByPixels(dy);
                return true;
            }
            @Override public void onLongPress(MotionEvent e) { selectWord(e.getX(), e.getY()); }
        });
        setContentDescription(tr("Czytnik. Górne i dolne 20 procent ekranu zmienia stronę, środek przełącza pełny ekran i dolne menu. Przesuń pionowo, aby przewinąć. Przy prawej krawędzi przesuń w górę, aby rozjaśnić tekst, lub w dół, aby przyciemnić.","Reader. Tap the top or bottom 20 percent to change page, tap the center to toggle full screen and toolbar. Swipe vertically to scroll. Swipe up at the right edge to brighten text or down to darken it."));
    }

    float dp(float v) { return v * getResources().getDisplayMetrics().density; }
    void setBook(String value,int offset) {setBook(value,offset,java.util.Collections.emptyList());}
    void setBook(String value, int offset,List<BookPages.Mark> marks) {
        setBook(value,offset,marks,java.util.Collections.emptyList(),-1);
    }
    void setBook(String value,int offset,List<BookPages.Mark> marks,List<BookImages.Image> images,int restoredVisual){
        publisherPages=BookPages.normalize(marks,value.length());
        plainText=value;imageLayout=new BookImages.Layout(value,images);text=imageLayout.text;
        imageSizes.clear();bitmaps.evictAll();
        matchStart=matchEnd=-1;
        breaks.setText(text); graphemes.setText(text); words.setText(text);
        int plain=Math.max(0,Math.min(offset,value.length()));
        int visual=imageLayout.visual(plain,false);
        if(restoredVisual>=0&&restoredVisual<text.length()&&imageLayout.plain(restoredVisual)==plain)visual=restoredVisual;
        anchor = Math.max(0, Math.min(visual, Math.max(0, text.length()-1)));
        if (anchor > 0 && !graphemes.isBoundary(anchor)) anchor = graphemes.preceding(anchor);
        history.clear();
        changed();resetPageIndex();
    }
    int getAnchor() { return imageLayout.plain(anchor); }
    int visualAnchor(){return anchor;}
    String syncText(){return plainText;}
    int visibleEnd(){ensurePage();return imageLayout.plain(page.end());}
    void jumpToSync(int offset){matchStart=matchEnd=-1;jumpTo(imageLayout.visual(Math.max(0,Math.min(offset,plainText.length())),true));}
    int length() { return plainText.length(); }
    boolean hasContent(){return !text.isEmpty();}
    boolean hasPublisherPages(){return !publisherPages.isEmpty();}
    String pageLabel(){
        if(hasPublisherPages()){
            int i=BookPages.floor(publisherPages,getAnchor());
            return i<0?"—":publisherPages.get(i).label();
        }
        int i=java.util.Collections.binarySearch(screenStarts,anchor);
        if(i<0)i=-i-2;
        if(i>=0&&!indexComplete&&i==screenStarts.size()-1&&anchor>screenStarts.get(i))return "…";
        return i<0?"…":Integer.toString(i+1)+(indexComplete?"/"+screenStarts.size():"/…");
    }
    String pageHint(){
        return hasPublisherPages()?tr("Numer strony wydawcy","Publisher page number"):tr("Strony ekranowe: ","Screen pages: ")+(indexComplete?Integer.toString(screenStarts.size()):tr("obliczanie…","calculating…"));
    }
    boolean jumpPage(String label){
        int target=-1;
        if(hasPublisherPages()){int plain=BookPages.byLabel(publisherPages,label);if(plain>=0)target=imageLayout.visual(plain,false);}
        else try{
            int n=Integer.parseInt(label.trim());
            if(n>=1&&n<=screenStarts.size())target=screenStarts.get(n-1);
        }catch(NumberFormatException ignored){}
        if(target<0)return false;
        matchStart=matchEnd=-1;jumpTo(target);return true;
    }
    void setPageReference(int width,int height,List<Slots.Hole> holes){
        if(width<=0||height<=0)return;
        if(width==referenceWidth&&height==referenceHeight&&holes.equals(referenceHoles))return;
        referenceWidth=width;referenceHeight=height;referenceHoles=new ArrayList<>(holes);resetPageIndex();
    }
    private void resetPageIndex(){
        removeCallbacks(indexTask);screenStarts.clear();indexComplete=false;
        if(hasPublisherPages()||referenceWidth<=0||referenceHeight<=0||profile==null||text.isEmpty()){
            listener.paginationChanged();return;
        }
        screenStarts.add(0);post(indexTask);listener.paginationChanged();
    }
    private void indexSlice(){
        if(indexComplete||screenStarts.isEmpty()||hasPublisherPages())return;
        long deadline=android.os.SystemClock.uptimeMillis()+8;
        do{
            int start=screenStarts.get(screenStarts.size()-1);
            Page p=layout(start,text.length(),true,referenceWidth,referenceHeight,referenceHoles);
            if(p.end()<=start){indexComplete=true;break;}
            if(p.end()>=text.length()){indexComplete=true;break;}
            screenStarts.add(p.end());
        }while(android.os.SystemClock.uptimeMillis()<deadline);
        listener.paginationChanged();
        if(!indexComplete)postDelayed(indexTask,16);
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(indexTask);super.onDetachedFromWindow();}
    double progressPercent() {
        return text.isEmpty()?0:plainText.isEmpty()?100.0*anchor/text.length():100.0*getAnchor()/plainText.length();
    }
    private void jumpTo(int offset) {
        int clamped=Math.max(0,Math.min(offset,Math.max(0,text.length()-1)));
        if(clamped>0&&!graphemes.isBoundary(clamped))clamped=graphemes.preceding(clamped);
        anchor=clamped;
        history.clear();changed();listener.position(getAnchor());
    }
    void jumpPercent(double percent) {
        matchStart=matchEnd=-1;
        if(text.isEmpty())return;
        if(percent>=100) {
            int target=text.length();
            int cursor=priorStart(target);
            while(cursor<target) {
                Page p=layout(cursor);
                if(p.end()<=cursor||p.end()>=target)break;
                cursor=p.end();
            }
            jumpTo(cursor);return;
        }
        int target=plainText.isEmpty()?(int)Math.floor(text.length()*percent/100.0):imageLayout.visual((int)Math.floor(plainText.length()*percent/100.0),false);
        if(target>0&&target<text.length()&&!words.isBoundary(target)){
            int start=words.preceding(target);if(start!=BreakIterator.DONE)target=start;
        }
        jumpTo(target);
    }
    int findText(String query,int from,boolean forward) {
        return ReadingPosition.find(plainText,query,from,forward);
    }
    void showSpeech(int start,int end) {
        if(start<0||start>=plainText.length())return;
        start=imageLayout.visual(start,true);end=imageLayout.visual(Math.min(plainText.length(),end),false);
        ensurePage();
        matchStart=start;matchEnd=Math.min(text.length(),end);
        if(start<anchor||start>=page.end())jumpTo(start);else invalidate();
    }
    void showMatch(int start,int length) {
        matchStart=imageLayout.visual(start,true);matchEnd=imageLayout.visual(Math.min(plainText.length(),start+length),false);
        int target=matchStart;
        if(target>0&&!words.isBoundary(target)){
            int before=words.preceding(target);if(before!=BreakIterator.DONE)target=before;
        }
        jumpTo(target);
    }
    void setProfile(Profile p) { profile = p; paint.setTypeface(ReaderFonts.face(p.font)); history.clear(); changed(); resetPageIndex(); }
    void setSimulate(boolean value) { simulate = value; history.clear(); changed(); resetPageIndex(); }
    private void changed() { dragging=false; strips.clear(); dirty = true; invalidate(); }

    private void updateCutout(WindowInsets insets) {
        List<Slots.Hole> holes = new ArrayList<>();
        DisplayCutout cutout = insets == null ? null : insets.getDisplayCutout();
        int[] loc = new int[2]; getLocationOnScreen(loc);
        if (cutout != null) for (Rect r : cutout.getBoundingRects()) {
            // A compact interior cutout is a punch-hole, not an edge notch.
            boolean compact=r.width()>0&&r.height()>0
                    &&r.width()<=r.height()*1.7f&&r.height()<=r.width()*1.7f
                    &&(r.left>0&&r.right<getResources().getDisplayMetrics().widthPixels
                      ||r.top>0&&r.bottom<getResources().getDisplayMetrics().heightPixels);
            holes.add(new Slots.Hole(r.left-loc[0],r.top-loc[1],r.right-loc[0],r.bottom-loc[1],compact));
        }
        if (!holes.equals(actual)) { actual = holes; history.clear(); changed(); }
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
        super.onSizeChanged(w,h,ow,oh); history.clear(); changed();
        post(() -> updateCutout(getRootWindowInsets()));
    }
    private List<Slots.Hole> holes() {
        List<Slots.Hole> result = new ArrayList<>();
        for(Slots.Hole h:actual) result.add(h.scaled(profile==null?1:profile.cutoutScale/100f));
        if (simulate) result.add(new Slots.Hole(getWidth()/2f-dp(13),0,
                getWidth()/2f+dp(13),dp(26),true).scaled(profile==null?1:profile.cutoutScale/100f));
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

    // Do not insert a dictionary hyphen before a physical gap in the same row.
    private Fit fitBeforeHole(int start,int end,float width){
        int best=start;
        for(int b=breaks.following(start);b!=BreakIterator.DONE;b=breaks.next()){
            int candidate=Math.min(b,end);
            if(paint.measureText(text,start,trimEnd(start,candidate))>width)break;
            best=candidate;
            if(candidate==end)break;
        }
        return new Fit(best,false);
    }

    private Page layout(int start) { return layout(start,text.length(),true); }
    private Page layout(int start,int limit,boolean useHoles) {
        return layout(start,limit,useHoles,getWidth(),getHeight(),actual);
    }
    private Page layout(int start,int limit,boolean useHoles,int width,int height,List<Slots.Hole> rawHoles) {
        List<Run> runs = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        List<Picture> pictures=new ArrayList<>();
        if(profile==null || width==0 || height==0) return new Page(start,runs,rows,0);
        configure();
        Paint.FontMetrics fm=paint.getFontMetrics();
        float glyphHeight=fm.bottom-fm.top;
        float step=Math.max(glyphHeight,(fm.descent-fm.ascent)*profile.line);
        float left=Math.min(dp(profile.left),width*.35f);
        float right=width-Math.min(dp(profile.right),width*.35f);
        float top=Math.min(dp(profile.top),height*.25f);
        float bottom=height-Math.min(dp(profile.bottom),height*.25f);
        List<Slots.Hole> holes=new ArrayList<>();
        if(useHoles){
            for(Slots.Hole h:rawHoles)holes.add(h.scaled(profile.cutoutScale/100f));
            if(simulate)holes.add(new Slots.Hole(width/2f-dp(13),0,width/2f+dp(13),dp(26),true).scaled(profile.cutoutScale/100f));
        }
        int pos=ParagraphSpacing.skip(text,start,limit);
        float extent=0;
        for(float y=top; y+glyphHeight<=bottom+.01f && pos<limit; y+=step) {
            pos=skipSpaces(pos);
            if(pos>=limit)break;
            int image=imageLayout.indexAt(pos);
            if(image>=0){
                int[] dimensions=imageSize(image);
                float imageTop=y;
                // Keep illustrations clear of physical camera cutouts.
                for(Slots.Hole hole:holes)if(hole.left()<right&&hole.right()>left&&hole.bottom()+dp(profile.clearance)>imageTop)
                    imageTop=Math.max(imageTop,hole.bottom()+dp(profile.clearance));
                float available=bottom-imageTop;
                float fullHeight=Math.max(1,bottom-top);
                float scale=Math.min((right-left)/dimensions[0],fullHeight/dimensions[1]);
                float h=dimensions[1]*scale,w=dimensions[0]*scale;
                if(h>available&&(!runs.isEmpty()||!pictures.isEmpty()))break;
                if(available<=0){if(!runs.isEmpty()||!pictures.isEmpty())break;imageTop=y;available=Math.max(1,bottom-y);}
                if(h>available){float factor=available/h;h*=factor;w*=factor;}
                float x=(left+right-w)/2;
                rows.add(new Row(pos,imageTop-top));pictures.add(new Picture(image,x,imageTop,x+w,imageTop+h));
                pos=ParagraphSpacing.skip(text,pos+1,limit);
                float next=imageTop+h+dp(4);
                extent=next-top;y=next-step;continue;
            }
            rows.add(new Row(pos,y-top));
            extent=y-top+step;
            List<Slots.Span> spans=Slots.forRow(left,right,y-fm.top+fm.ascent,y-fm.top+fm.descent,holes,dp(profile.clearance));
            if(spans.isEmpty()) continue;
            pos=skipSpaces(pos);
            if(pos>=limit) break;
            if(text.charAt(pos)=='\n') { pos=ParagraphSpacing.skip(text,pos,limit); continue; }
            int paraEnd=text.indexOf('\n',pos);
            if(paraEnd<0) paraEnd=limit; else paraEnd=Math.min(paraEnd,limit);
            paraEnd=imageLayout.nextAt(pos,paraEnd);
            boolean full=spans.size()==1 && spans.get(0).left()==left && spans.get(0).right()==right;
            int requiredContinuation=-1;
            for(int slotIndex=0;slotIndex<spans.size();slotIndex++) {
                Slots.Span span=spans.get(slotIndex);
                if(pos>=paraEnd) break;
                float x=span.left()+dp(.5f), r=span.right()-dp(.5f);
                if(r<=x) continue;
                Fit fit;
                int mustFinish=requiredContinuation;requiredContinuation=-1;
                if(slotIndex+1<spans.size()){
                    float nextWidth=spans.get(slotIndex+1).width()-dp(1);
                    CutoutWordSplit.Split split=CutoutWordSplit.find(text,pos,paraEnd,r-x,nextWidth,
                        graphemes::following,(a,b)->paint.measureText(text,a,b));
                    if(split!=null&&split.cut()>=mustFinish){
                        fit=new Fit(split.cut(),false);requiredContinuation=split.wordEnd();
                    }else fit=fitBeforeHole(pos,paraEnd,r-x);
                }else fit=fit(pos,paraEnd,r-x,full);
                // The preceding slot only splits a word if this slot can hold its tail.
                // Do not let the line-break iterator move that tail to another row.
                if(mustFinish>fit.end()&&mustFinish<=paraEnd&&paint.measureText(text,pos,mustFinish)<=r-x){
                    fit=new Fit(mustFinish,false);requiredContinuation=-1;
                }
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
                    if(pos<limit && text.charAt(pos)=='\n') {
                        pos=ParagraphSpacing.skip(text,pos,limit);
                        if(pos<limit){y+=step*profile.paragraph/100f;extent+=step*profile.paragraph/100f;}
                    }
                    break;
                }
            }
        }
        return new Page(Math.min(pos,limit),runs,rows,extent,pictures);
    }

    private void ensurePage() { if(dirty) { page=layout(anchor); dirty=false; } }
    private void drawPage(Canvas canvas,Page p,float offset) {
        for(Picture picture:p.pictures()){
            if(picture.bottom()+offset<0||picture.top()+offset>getHeight())continue;
            android.graphics.Bitmap bitmap=imageBitmap(picture.image());
            if(bitmap!=null)canvas.drawBitmap(bitmap,null,new android.graphics.RectF(picture.left(),picture.top()+offset,picture.right(),picture.bottom()+offset),imagePaint);
        }
        for(Run run:p.runs()) {
            if(run.bottom()+offset<0||run.top()+offset>getHeight()) continue;
            paint.setWordSpacing(dp(profile.words)+run.extra());
            canvas.save();
            canvas.clipRect(run.left()-dp(.5f),run.top()+offset,run.right()+dp(.5f),run.bottom()+offset);
            int a=Math.max(run.start(),matchStart), b=Math.min(run.end(),matchEnd);
            if(matchStart>=0&&b>a){
                float x1=run.left()+paint.measureText(text,run.start(),a);
                float x2=run.left()+paint.measureText(text,run.start(),b);
                mask.setColor(profile.gray>127?0xff73571b:0xffffd66b);
                canvas.drawRect(x1,run.top()+offset,x2,run.bottom()+offset,mask);
            }
            canvas.drawText(display(run.start(),run.end(),run.hyphen()),run.left(),run.baseline()+offset,paint);
            canvas.restore();
        }
        paint.setWordSpacing(dp(profile.words));
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if(profile==null) return;
        canvas.drawColor(profile.bg);
        ensurePage();
        paint.setColor(Color.rgb(profile.gray,profile.gray,profile.gray));
        if(dragging) {
            canvas.save();
            // The camera is a fixed physical exclusion region while the text moves.
            // Reflow around it is restored after the gesture, not recalculated every frame.
            for(Slots.Hole h:holes()) {
                float c=dp(profile.clearance);
                if(h.rounded()) {
                    android.graphics.Path path=new android.graphics.Path();
                    path.addOval(h.left()-c,h.top()-c,h.right()+c,h.bottom()+c,android.graphics.Path.Direction.CW);
                    canvas.clipOutPath(path);
                } else canvas.clipOutRect(h.left()-c,h.top()-c,h.right()+c,h.bottom()+c);
            }
            for(Strip strip:strips) drawPage(canvas,strip.page(),strip.origin()-scrollY);
            canvas.restore();
        } else drawPage(canvas,page,0);
        if(simulate) {
            mask.setColor(Color.BLACK);
            canvas.drawCircle(getWidth()/2f,dp(13),dp(13),mask);
        }
    }
    private void beginScroll() {
        ensurePage();
        if(page.height()<=0||page.end()<=anchor) return;
        strips.clear(); strips.add(new Strip(anchor,page,0)); scrollY=0; dragging=true;
    }
    private int priorStart(int target) {
        int start=Math.max(0,target-8192);
        if(start>0) {
            int b=breaks.following(start);
            if(b!=BreakIterator.DONE&&b<target) start=b;
        }
        int cursor=start;
        while(cursor<target) {
            Page p=layout(cursor,target,false);
            if(p.end()<=cursor||p.end()>=target) return cursor;
            cursor=p.end();
        }
        return start;
    }
    private void scrollByPixels(float dy) {
        if(strips.isEmpty()) return;
        scrollY+=dy;
        while(scrollY<strips.get(0).origin()) {
            Strip first=strips.get(0);
            if(first.start()==0) { scrollY=first.origin(); break; }
            int start=priorStart(first.start());
            Page before=layout(start,first.start(),false);
            if(before.height()<=0||before.end()!=first.start()) { scrollY=first.origin(); break; }
            strips.add(0,new Strip(start,before,first.origin()-before.height()));
        }
        while(true) {
            Strip last=strips.get(strips.size()-1);
            float end=last.origin()+last.page().height();
            if(end>=scrollY+getHeight()) break;
            if(last.page().end()>=text.length()) {
                // Do not advance to an empty viewport at EOF.
                float max=Math.max(last.origin(),end-getHeight());
                scrollY=Math.min(scrollY,Math.max(0,max)); break;
            }
            Page after=layout(last.page().end(),text.length(),false);
            if(after.height()<=0||after.end()<=last.page().end()) { scrollY=Math.min(scrollY,last.origin()); break; }
            strips.add(new Strip(last.page().end(),after,end));
        }
        // Keep only nearby cached pages; coordinates remain continuous.
        while(strips.size()>2 && strips.get(0).origin()+strips.get(0).page().height()<scrollY-getHeight()) strips.remove(0);
        while(strips.size()>2 && strips.get(strips.size()-1).origin()>scrollY+2f*getHeight()) strips.remove(strips.size()-1);
        invalidate();
    }
    private void endScroll() {
        if(!dragging) return;
        int chosen=anchor; float best=Float.MAX_VALUE;
        for(Strip strip:strips) for(Row row:strip.page().rows()) {
            float distance=Math.abs(strip.origin()+row.top()-scrollY);
            if(distance<best) { best=distance;chosen=row.start(); }
        }
        anchor=Math.max(0,Math.min(chosen,Math.max(0,text.length()-1)));
        history.clear(); changed(); listener.position(getAnchor());
    }

    private void next() {
        ensurePage();
        if(page.end()<=anchor || page.end()>=text.length()) return;
        history.push(anchor); anchor=page.end(); changed(); listener.position(getAnchor());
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
        changed(); listener.position(getAnchor());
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
                if(imageLayout.plain(b)>imageLayout.plain(a))listener.word(plainText.substring(imageLayout.plain(a),imageLayout.plain(b)),imageLayout.plain(a),imageLayout.plain(b));
            break;
        }
        paint.setWordSpacing(dp(profile.words));
    }
    private float span(MotionEvent e){
        return (float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
    }
    private void changeGray(float upwardPixels){
        if(profile==null)return;
        grayValue=FontGrayGesture.adjust(grayValue,upwardPixels,getHeight());
        int gray=Math.round(grayValue);
        if(gray!=profile.gray){profile.gray=gray;invalidate();}
    }
    private void finishGray(){
        if(grayDragging&&profile!=null)listener.fontGrayChanged(profile.gray);
        grayDragging=false;grayCandidate=false;
    }
    private void finishPinch(){
        if(!pinching)return;
        pinching=false;resetPageIndex();listener.fontSizeChanged(profile.size);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){multiTouch=false;pinching=false;finishGray();}
        if(action==MotionEvent.ACTION_POINTER_DOWN){
            if(!multiTouch){
                MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
                gestures.onTouchEvent(cancel);cancel.recycle();finishGray();endScroll();
                multiTouch=true;
                if(profile!=null&&event.getPointerCount()==2){
                    pinchSpan=span(event);pinchSize=profile.size;pinching=true;
                    removeCallbacks(indexTask);
                }
            }else if(event.getPointerCount()>2)finishPinch();
            return true;
        }
        if(multiTouch){
            if(pinching&&action==MotionEvent.ACTION_MOVE&&event.getPointerCount()==2){
                float scale=1f+.25f*Math.max(-1f,Math.min(1f,(span(event)-pinchSpan)/Math.max(1,getWidth())));
                float size=Math.max(12f,Math.min(40f,Math.round(pinchSize*scale*4f)/4f));
                if(size!=profile.size){profile.size=size;history.clear();changed();}
            }
            if(action==MotionEvent.ACTION_POINTER_UP||action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)finishPinch();
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)multiTouch=false;
            return true;
        }
        boolean handled=gestures.onTouchEvent(event);
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){finishGray();endScroll();}
        return handled||dragging||action==MotionEvent.ACTION_UP;
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}
