package pl.malcerz.ebookaudioreader;
final class ReadingPosition {
    private ReadingPosition(){}
    /** Case-insensitive UTF-16 search preserving offsets and wrapping once. */
    static int find(String text,String query,int from,boolean forward) {
        if(query.isEmpty()||query.length()>text.length())return -1;
        int max=text.length()-query.length();
        if(forward) {
            int start=Math.max(0,Math.min(max+1,from));
            for(int i=start;i<=max;i++)if(text.regionMatches(true,i,query,0,query.length()))return i;
            for(int i=0;i<start;i++)if(text.regionMatches(true,i,query,0,query.length()))return i;
        } else {
            int start=Math.max(-1,Math.min(max,from));
            for(int i=start;i>=0;i--)if(text.regionMatches(true,i,query,0,query.length()))return i;
            for(int i=max;i>start;i--)if(text.regionMatches(true,i,query,0,query.length()))return i;
        }
        return -1;
    }
}
