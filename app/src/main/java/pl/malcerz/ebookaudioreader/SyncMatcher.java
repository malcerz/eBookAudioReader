package pl.malcerz.ebookaudioreader;

import java.util.*;
import java.util.regex.*;

/** Match exact 3–5 word seeds, then corroborate with the rest of the probe.
 * All indices point to the original UTF-16 book text. */
final class SyncMatcher {
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}\\p{N}]+");
    record Word(String text,int offset){}
    record Hit(int bookWord,int audioWord,int length,int score){}
    final List<Word> book;
    final int textLength;
    SyncMatcher(String text){
        textLength=text.length();book=tokenize(text);
    }
    static List<Word> tokenize(String text){
        ArrayList<Word> out=new ArrayList<>();
        Matcher m=WORD.matcher(text);
        while(m.find())out.add(new Word(m.group().toLowerCase(Locale.ROOT),m.start()));
        return out;
    }
    int wordAt(int offset){
        int lo=0,hi=book.size();
        while(lo<hi){int m=(lo+hi)>>>1;if(book.get(m).offset()<offset)lo=m+1;else hi=m;}
        return Math.min(lo,Math.max(0,book.size()-1));
    }
    static String key(List<String> words,int start,int n){
        StringBuilder s=new StringBuilder();for(int i=0;i<n;i++)s.append(words.get(start+i)).append('\u0001');return s.toString();
    }
    /** Candidate seeds are checked globally; distance never breaks a repeated-text tie. */
    Hit find(List<String> audio,int expectedOffset){
        if(audio.size()<3||book.size()<3)return null;
        Map<String,List<Integer>> seeds=new HashMap<>();
        for(int i=0;i+3<=audio.size();i++)seeds.computeIfAbsent(key(audio,i,3),k->new ArrayList<>()).add(i);
        Map<Integer,Hit> candidates=new HashMap<>();
        int expected=wordAt(expectedOffset);
        // Probe the expected area first, then alternating wider rings. All positions are
        // still examined to detect repeated phrases before accepting a match.
        int step=Math.max(1,(int)Math.ceil(book.size()/100.0));
        int left=Math.max(0,expected-step),right=Math.min(book.size(),expected+step);
        scan(left,right,audio,seeds,candidates);
        while(left>0||right<book.size()){
            int r=Math.min(book.size(),right+step);scan(right,r,audio,seeds,candidates);right=r;
            int l=Math.max(0,left-step);scan(l,left,audio,seeds,candidates);left=l;
        }
        Hit best=null;int second=-1;
        for(Hit h:candidates.values()){
            if(best==null||h.score()>best.score()) {if(best!=null)second=Math.max(second,best.score());best=h;}
            else second=Math.max(second,h.score());
        }
        if(best==null||best.score()<5||best.score()-second<2)return null;
        return best;
    }
    private void scan(int from,int to,List<String> audio,Map<String,List<Integer>> seeds,Map<Integer,Hit> candidates){
        for(int i=from;i<to&&i+3<=book.size();i++){
            String k=book.get(i).text()+"\u0001"+book.get(i+1).text()+"\u0001"+book.get(i+2).text()+"\u0001";
            List<Integer> positions=seeds.get(k);if(positions==null)continue;
            for(int j:positions){
                int diag=i-j;
                if(candidates.containsKey(diag))continue;
                int longest=0,run=0,runStart=0,bestStart=0,exact=0;
                for(int a=0;a<audio.size();a++){
                    int b=diag+a;
                    if(b>=0&&b<book.size()&&book.get(b).text().equals(audio.get(a))){
                        exact++;if(run==0)runStart=a;run++;
                        if(run>longest){longest=run;bestStart=runStart;}
                    }else run=0;
                }
                // Three-word anchor requires at least five corroborating words.
                if(longest>=3&&exact>=5){
                    int score=exact+Math.min(5,longest);
                    candidates.put(diag,new Hit(diag+bestStart,bestStart,longest,score));
                }
            }
        }
    }
}
