package pl.malcerz.ebookaudioreader;

import java.io.*;
import java.net.URI;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.parser.Parser;

/** Local text extraction. No rendering of publisher HTML, network or scripts. */
final class BookImporter {
    static final int MAX_FILE=64*1024*1024, MAX_TEXT=16*1024*1024;
    private static final int MAX_EXPANDED=64*1024*1024;
    static String read(File file,String name) throws IOException {
        String lower=name.toLowerCase(Locale.ROOT);
        byte[] sig=new byte[4];
        try(InputStream in=new FileInputStream(file)) { if(in.read(sig)<0) throw new IOException("Pusty plik."); }
        String text;
        if(sig[0]=='P' && sig[1]=='K') text=epub(file);
        else if(lower.endsWith(".mobi") || lower.endsWith(".prc") || mobiMagic(file)) text=MobiText.read(file);
        else if(lower.endsWith(".epub")) throw new IOException("Niepoprawny plik EPUB.");
        else if(lower.endsWith(".txt") || lower.isEmpty()) {
            try { text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(java.nio.file.Files.readAllBytes(file.toPath()))).toString(); }
            catch(CharacterCodingException e) { throw new IOException("TXT musi być zapisany w UTF-8.",e); }
        } else throw new IOException("Wybierz plik EPUB, MOBI lub TXT.");
        if(text.startsWith("\ufeff")) text=text.substring(1);
        text=text.replace("\r\n","\n").replace('\r','\n');
        if(text.trim().isEmpty()) throw new IOException("Książka nie zawiera tekstu.");
        if(text.getBytes(StandardCharsets.UTF_8).length>MAX_TEXT) throw new IOException("Tekst przekracza 16 MiB.");
        return text;
    }
    private static boolean mobiMagic(File file) throws IOException {
        if(file.length()<68) return false;
        try(RandomAccessFile r=new RandomAccessFile(file,"r")) { r.seek(60); return r.readLong()==0x424f4f4b4d4f4249L; }
    }
    private static byte[] entry(ZipFile zip,String path,int[] budget) throws IOException {
        ZipEntry e=zip.getEntry(path);
        if(e==null||e.isDirectory()) throw new IOException("Brak elementu EPUB: "+path);
        if(e.getSize()>MAX_TEXT) throw new IOException("Zbyt duży element EPUB.");
        try(InputStream in=zip.getInputStream(e); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[16384]; int n;
            while((n=in.read(buf))!=-1) {
                if(out.size()+n>MAX_TEXT || budget[0]+n>MAX_EXPANDED) throw new IOException("Przekroczony limit rozpakowanego EPUB.");
                out.write(buf,0,n); budget[0]+=n;
            }
            return out.toByteArray();
        }
    }
    private static Document xml(byte[] bytes) throws IOException {
        return Jsoup.parse(new ByteArrayInputStream(bytes),null,"",Parser.xmlParser());
    }
    private static String resolve(String base,String href) throws IOException {
        try {
            URI u=new URI(href.replace(" ","%20"));
            if(u.isAbsolute()||u.getRawAuthority()!=null||u.getPath()==null||u.getPath().startsWith("/"))
                throw new IOException("Zewnętrzny element EPUB nie jest obsługiwany.");
            String dir=base.contains("/")?base.substring(0,base.lastIndexOf('/')+1):"";
            ArrayDeque<String> parts=new ArrayDeque<>();
            for(String part:(dir+u.getPath()).split("/")) {
                if(part.isEmpty()||part.equals(".")) continue;
                if(part.equals("..")) { if(parts.isEmpty()) throw new IOException("Niepoprawna ścieżka EPUB."); parts.removeLast(); }
                else parts.addLast(part);
            }
            return String.join("/",parts);
        } catch(java.net.URISyntaxException e) { throw new IOException("Niepoprawny adres EPUB.",e); }
    }
    private static List<Element> tags(Element root,String local) {
        ArrayList<Element> out=new ArrayList<>();
        for(Element e:root.getAllElements()) {
            String tag=e.tagName();
            if(tag.equals(local)||tag.endsWith(":"+local)) out.add(e);
        }
        return out;
    }
    private static String epub(File f) throws IOException {
        try(ZipFile z=new ZipFile(f)) {
            int[] budget={0};
            Document container=xml(entry(z,"META-INF/container.xml",budget));
            List<Element> roots=tags(container,"rootfile");
            if(roots.isEmpty()) throw new IOException("Brak pliku OPF.");
            String opf=resolve("",roots.get(0).attr("full-path"));
            Document pkg=xml(entry(z,opf,budget));
            List<Element> manifests=tags(pkg,"manifest"), spines=tags(pkg,"spine");
            if(manifests.isEmpty()||spines.isEmpty()) throw new IOException("Brak spisu treści EPUB.");
            Map<String,Element> items=new HashMap<>();
            for(Element item:tags(manifests.get(0),"item")) items.put(item.attr("id"),item);
            StringBuilder result=new StringBuilder();
            for(Element ref:tags(spines.get(0),"itemref")) {
                if("no".equalsIgnoreCase(ref.attr("linear"))) continue;
                Element item=items.get(ref.attr("idref"));
                if(item==null) throw new IOException("Niepoprawna kolejność rozdziałów EPUB.");
                String mime=item.attr("media-type");
                if(!mime.equals("application/xhtml+xml")&&!mime.equals("text/html")) continue;
                String path=resolve(opf,item.attr("href"));
                Document html=Jsoup.parse(new ByteArrayInputStream(entry(z,path,budget)),null,"");
                appendChapter(result,htmlText(html));
            }
            return result.toString();
        }
    }
    private static void appendChapter(StringBuilder result,String chapter) throws IOException {
        if(chapter.isEmpty()) return;
        if(result.length()+chapter.length()>MAX_TEXT) throw new IOException("Zbyt długi tekst książki.");
        if(result.length()>0) result.append("\n\n");
        result.append(chapter);
    }
    static String htmlText(String html) throws IOException { return htmlText(Jsoup.parse(html)); }
    private static final Set<String> BLOCK=new HashSet<>(Arrays.asList(
        "p","div","section","article","aside","blockquote","h1","h2","h3","h4","h5","h6",
        "li","ul","ol","dt","dd","table","tr","figure","figcaption","pre","hr","mbp:pagebreak"));
    private static final Set<String> SKIP=new HashSet<>(Arrays.asList("script","style","head","noscript","svg","math","iframe","object","template"));
    private static String htmlText(Document doc) throws IOException {
        StringBuilder out=new StringBuilder();
        // Iterative traversal avoids recursion on malformed, deeply nested books.
        Element body=doc.body();
        org.jsoup.select.NodeTraversor.traverse(new org.jsoup.select.NodeVisitor() {
            int ignored=0;
            @Override public void head(Node node,int depth) {
                if(node instanceof Element) {
                    Element e=(Element)node;
                    if(ignored>0||SKIP.contains(e.normalName())||e.hasAttr("hidden")) { ignored++; return; }
                    if(BLOCK.contains(e.normalName())) newline(out,2);
                    if(e.normalName().equals("br")) newline(out,1);
                } else if(ignored==0 && node instanceof TextNode) {
                    String value=((TextNode)node).getWholeText();
                    for(int i=0;i<value.length();i++) {
                        char c=value.charAt(i);
                        if(c=='\u00ad') continue;
                        if(Character.isWhitespace(c)) {
                            if(out.length()>0 && out.charAt(out.length()-1)!=' ' && out.charAt(out.length()-1)!='\n') out.append(' ');
                        } else out.append(c);
                    }
                }
            }
            @Override public void tail(Node node,int depth) {
                if(node instanceof Element) {
                    if(ignored>0) { ignored--; return; }
                    Element e=(Element)node;
                    if(BLOCK.contains(e.normalName())) newline(out,2);
                    if(e.normalName().equals("td")||e.normalName().equals("th")) {
                        if(out.length()>0 && out.charAt(out.length()-1)!='\n') out.append(' ');
                    }
                }
            }
        },body);
        if(out.length()>MAX_TEXT) throw new IOException("Zbyt długi tekst HTML.");
        return out.toString().trim();
    }
    private static void newline(StringBuilder s,int n) {
        while(s.length()>0&&s.charAt(s.length()-1)==' ') s.setLength(s.length()-1);
        if(s.length()==0) return;
        int k=0;
        for(int i=s.length()-1;i>=0&&s.charAt(i)=='\n';i--) k++;
        while(k++<n) s.append('\n');
    }
}
