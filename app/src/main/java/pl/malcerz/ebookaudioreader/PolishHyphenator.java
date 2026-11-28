package pl.malcerz.ebookaudioreader;

import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** Liang hyphenation, using the original Polish TeX patterns (MIT). */
final class PolishHyphenator {
    private static final Locale PL = new Locale("pl");
    private static final class Node {
        final Map<Character,Node> next = new HashMap<>();
        int[] values;
    }
    private final Node root = new Node();
    private final Map<String,int[]> exceptions = new HashMap<>();
    private final Map<String,int[]> cache = new LinkedHashMap<String,int[]>(256,.75f,true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String,int[]> e) {
            return size()>2048;
        }
    };
    PolishHyphenator(Reader reader) throws IOException {
        StringBuilder source=new StringBuilder();
        try(BufferedReader br=new BufferedReader(reader)) {
            String line;
            while((line=br.readLine())!=null) {
                int comment=line.indexOf('%');
                source.append(comment<0?line:line.substring(0,comment)).append('\n');
            }
        }
        for(String pattern:block(source.toString(),"patterns").trim().split("\\s+")) {
            Node n=root;
            int[] scores=new int[pattern.length()+1];
            int len=0;
            for(char c:pattern.toCharArray()) {
                if(c>='0'&&c<='9') scores[len]=c-'0';
                else { n=n.next.computeIfAbsent(c,k->new Node()); len++; }
            }
            n.values=Arrays.copyOf(scores,len+1);
        }
        for(String exception:block(source.toString(),"hyphenation").trim().split("\\s+")) {
            StringBuilder word=new StringBuilder();
            ArrayList<Integer> points=new ArrayList<>();
            for(char c:exception.toCharArray()) {
                if(c=='-') points.add(word.length()); else word.append(c);
            }
            exceptions.put(word.toString(),points.stream().mapToInt(Integer::intValue).toArray());
        }
    }
    private static String block(String source,String name) throws IOException {
        Matcher m=Pattern.compile("\\\\"+name+"\\s*\\{([^}]*)\\}",Pattern.DOTALL).matcher(source);
        if(!m.find()) throw new IOException("Missing TeX "+name+" block");
        return m.group(1);
    }
    int[] points(String original) {
        if(original.length()<4 || original.length()>128) return new int[0];
        String word=original.toLowerCase(PL);
        // Keep offsets in original UTF-16. Do not normalize decomposed text or split surrogate pairs.
        if(word.length()!=original.length() || !Normalizer.isNormalized(word,Normalizer.Form.NFC)
                || !word.matches("[a-ząćęłńóśźż]+")) return new int[0];
        int[] saved=cache.get(word);
        if(saved!=null) return saved;
        int[] exception=exceptions.get(word);
        if(exception!=null) { cache.put(word,exception); return exception; }
        String padded="."+word+".";
        int[] scores=new int[padded.length()+1];
        for(int i=0;i<padded.length();i++) {
            Node n=root;
            for(int j=i;j<padded.length();j++) {
                n=n.next.get(padded.charAt(j));
                if(n==null) break;
                if(n.values!=null) for(int k=0;k<n.values.length;k++)
                    scores[i+k]=Math.max(scores[i+k],n.values[k]);
            }
        }
        int[] out=new int[word.length()];
        int count=0;
        for(int i=2;i<=word.length()-2;i++) if((scores[i+1]&1)!=0) out[count++]=i;
        int[] result=Arrays.copyOf(out,count);
        cache.put(word,result);
        return result;
    }
}
