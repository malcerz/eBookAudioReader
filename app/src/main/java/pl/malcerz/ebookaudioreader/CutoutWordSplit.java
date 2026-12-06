package pl.malcerz.ebookaudioreader;

import java.util.function.IntUnaryOperator;

/** A physical cutout is a gap inside a single line, not a linguistic line break. */
final class CutoutWordSplit {
    record Split(int cut,int wordEnd){}
    interface Measure { double width(int start,int end); }
    private static boolean space(int cp){return Character.isWhitespace(cp)||Character.isSpaceChar(cp);}
    static Split find(String text,int start,int limit,double leftWidth,double rightWidth,
                      IntUnaryOperator nextGrapheme,Measure measure){
        if(start>=limit||leftWidth<=0||rightWidth<=0)return null;
        int cut=start;
        for(int b=nextGrapheme.applyAsInt(start);b>cut&&b<=limit;b=nextGrapheme.applyAsInt(b)){
            if(measure.width(start,b)>leftWidth)break;
            cut=b;
            if(b==limit)return null;
        }
        if(cut<=start||cut>=limit||space(text.codePointBefore(cut))||space(text.codePointAt(cut)))return null;
        int end=cut;
        while(end<limit){
            int cp=text.codePointAt(end);
            if(space(cp))break;
            end+=Character.charCount(cp);
            // Bound measurement to the actual right-hand slot; no scanning a long token.
            if(measure.width(cut,end)>rightWidth)return null;
        }
        return end>cut?new Split(cut,end):null;
    }
}
