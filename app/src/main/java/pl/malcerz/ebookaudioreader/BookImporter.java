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
    static String read(File file,String name) throws IOException { return readBook(file,name).text(); }
    static BookPages.Book readBook(File file,String name) throws IOException {
        String lower=name.toLowerCase(Locale.ROOT);
        byte[] sig=new byte[4];
        try(InputStream in=new FileInputStream(file)) { if(in.read(sig)<0) throw new IOException("Pusty plik."); }
        String text;
        List<BookPages.Mark> marks=Collections.emptyList();
        List<BookImages.Image> images=Collections.emptyList();
        if(sig[0]=='P' && sig[1]=='K') { BookPages.Book b=epub(file); text=b.text(); marks=b.marks(); images=b.images(); }
        else if(lower.endsWith(".mobi") || lower.endsWith(".prc") || mobiMagic(file)) {
            BookPages.Book b=MobiText.readBook(file); text=b.text(); marks=b.marks(); images=b.images();
        }
        else if(lower.endsWith(".epub")) throw new IOException("Niepoprawny plik EPUB.");
        else if(lower.endsWith(".txt") || lower.isEmpty()) {
            try { text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(java.nio.file.Files.readAllBytes(file.toPath()))).toString(); }
            catch(CharacterCodingException e) { throw new IOException("TXT musi być zapisany w UTF-8.",e); }
        } else throw new IOException("Wybierz plik EPUB, MOBI lub TXT.");
        if(text.startsWith("\ufeff")) text=text.substring(1);
        text=text.replace("\r\n","\n").replace('\r','\n');
        if(text.trim().isEmpty()&&images.isEmpty()) throw new IOException("Książka nie zawiera tekstu.");
        if(text.getBytes(StandardCharsets.UTF_8).length>MAX_TEXT) throw new IOException("Tekst przekracza 16 MiB.");
        return new BookPages.Book(text,BookPages.normalize(marks,text.length()),BookImages.normalize(images,text.length()));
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
    private static BookPages.Book epub(File f) throws IOException {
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
            Map<String,String> labels=new LinkedHashMap<>();
            // EPUB 3 navigation page-list, EPUB 2 NCX pageList, not the chapter TOC.
            for(Element item:items.values()) {
                String mime=item.attr("media-type");
                boolean nav=hasToken(item.attr("properties"),"nav");
                if(!nav&&!mime.equals("application/x-dtbncx+xml"))continue;
                String navPath=resolve(opf,item.attr("href"));
                try {
                    byte[] data=entry(z,navPath,budget);
                    Document doc=nav?Jsoup.parse(new ByteArrayInputStream(data),null,""):xml(data);
                    if(nav) for(Element el:tags(doc,"nav")) {
                        if(!hasToken(el.attr("epub:type"),"page-list")&&!hasToken(el.attr("role"),"doc-pagelist"))continue;
                        for(Element a:tags(el,"a")) addPageRef(labels,navPath,a.attr("href"),a.text());
                    } else for(Element list:tags(doc,"pageList")) for(Element target:tags(list,"pageTarget")) {
                        List<Element> content=tags(target,"content"),label=tags(target,"navLabel");
                        if(!content.isEmpty())addPageRef(labels,navPath,content.get(0).attr("src"),
                            label.isEmpty()?target.attr("value"):label.get(0).text());
                    }
                }catch(IOException ignored){ /* optional metadata must not prevent reading */ }
            }
            StringBuilder result=new StringBuilder();
            ArrayList<BookPages.Mark> marks=new ArrayList<>();
            ArrayList<BookImages.Image> images=new ArrayList<>();
            Map<String,byte[]> imageCache=new HashMap<>();
            for(Element ref:tags(spines.get(0),"itemref")) {
                if("no".equalsIgnoreCase(ref.attr("linear"))) continue;
                Element item=items.get(ref.attr("idref"));
                if(item==null) throw new IOException("Niepoprawna kolejność rozdziałów EPUB.");
                String mime=item.attr("media-type");
                if(mime.startsWith("image/")&&!mime.equals("image/svg+xml")){
                    try{BookImages.add(images,result.length(),entry(z,resolve(opf,item.attr("href")),budget));}catch(IOException ignored){}
                    continue;
                }
                if(!mime.equals("application/xhtml+xml")&&!mime.equals("text/html")&&!mime.equals("image/svg+xml")) continue;
                String path=resolve(opf,item.attr("href"));
                Document html=Jsoup.parse(new ByteArrayInputStream(entry(z,path,budget)),null,"");
                Map<String,String> local=new HashMap<>();
                String prefix=path+"#";
                for(Map.Entry<String,String> e:labels.entrySet())if(e.getKey().startsWith(prefix))local.put(e.getKey().substring(prefix.length()),e.getValue());
                BookPages.Book chapter=extract(html,local,e->epubImage(z,path,e,budget,imageCache));
                int base=result.length()+(result.length()>0?2:0);
                if(chapter.text().isEmpty())base=result.length();
                for(BookImages.Image image:chapter.images())BookImages.add(images,base+image.offset(),image.bytes());
                if(!chapter.text().isEmpty()){
                    appendChapter(result,chapter.text());
                    for(BookPages.Mark mark:chapter.marks())marks.add(new BookPages.Mark(base+mark.offset(),mark.label()));
                }
            }
            // If the cover is declared in OPF but is not in the spine, put it at the start.
            Element cover=null;
            for(Element item:items.values())if(hasToken(item.attr("properties"),"cover-image")){cover=item;break;}
            if(cover==null)for(Element meta:tags(pkg,"meta"))if(meta.attr("name").equalsIgnoreCase("cover")){cover=items.get(meta.attr("content"));break;}
            if(cover!=null)try{
                String coverPath=resolve(opf,cover.attr("href"));
                byte[] data=imageCache.get(coverPath);if(data==null)data=entry(z,coverPath,budget);
                boolean exists=false;for(BookImages.Image image:images)if(Arrays.equals(image.bytes(),data)){exists=true;break;}
                if(!exists){ArrayList<BookImages.Image> all=new ArrayList<>();BookImages.add(all,0,data);for(BookImages.Image image:images)BookImages.add(all,image.offset(),image.bytes());images=all;}
            }catch(IOException ignored){}
            return new BookPages.Book(result.toString(),BookPages.normalize(marks,result.length()),BookImages.normalize(images,result.length()));
        }
    }
    private static byte[] epubImage(ZipFile zip,String path,Element e,int[] budget,Map<String,byte[]> cache)throws IOException{
        String href=e.attr("src");if(href.isEmpty())href=e.attr("xlink:href");if(href.isEmpty())href=e.attr("href");
        if(href.isEmpty())return null;
        if(href.startsWith("data:image/")&&href.contains(";base64,")){
            String encoded=href.substring(href.indexOf(";base64,")+8);
            if(encoded.length()>BookImages.MAX_IMAGE*2L)return null;
            try{return Base64.getMimeDecoder().decode(encoded);}catch(IllegalArgumentException ex){return null;}
        }
        String resolved=resolve(path,href);
        if(cache.containsKey(resolved))return cache.get(resolved);
        byte[] bytes=entry(zip,resolved,budget);if(!BookImages.raster(bytes))return null;
        cache.put(resolved,bytes);return bytes;
    }
    private static void appendChapter(StringBuilder result,String chapter) throws IOException {
        if(chapter.isEmpty()) return;
        if(result.length()+chapter.length()>MAX_TEXT) throw new IOException("Zbyt długi tekst książki.");
        if(result.length()>0) result.append("\n\n");
        result.append(chapter);
    }
    private static boolean hasToken(String value,String token){
        for(String t:value.split("\\s+"))if(t.equals(token))return true;return false;
    }
    private static void addPageRef(Map<String,String> out,String base,String href,String label) throws IOException {
        if(href.isEmpty()||label.trim().isEmpty()||out.size()>=200000)return;
        try{
            URI u=new URI(href.replace(" ","%20"));
            if(u.isAbsolute()||u.getRawAuthority()!=null)return;
            String path=u.getPath().isEmpty()?base:resolve(base,href);
            out.put(path+"#"+(u.getFragment()==null?"":u.getFragment()),label.trim());
        }catch(java.net.URISyntaxException ignored){}
    }
    static String htmlText(String html) throws IOException { return htmlBook(html).text(); }
    static BookPages.Book htmlBook(String html) throws IOException { return htmlBook(html,null); }
    static BookPages.Book htmlBook(String html,BookImages.Resolver resolver)throws IOException{return extract(Jsoup.parse(html),Collections.emptyMap(),resolver);}
    private static String pageLabel(Element e) {
        if(!hasToken(e.attr("epub:type"),"pagebreak")&&!hasToken(e.attr("role"),"doc-pagebreak"))return "";
        for(String value:new String[]{e.attr("aria-label"),e.attr("title"),e.text()}){
            String v=value.trim();
            if(v.matches("(?i)(?:page|strona|str\\.?)?\\s*(?:[0-9]+|[ivxlcdm]+)"))return v.replaceFirst("(?i)^(?:page|strona|str\\.?)\\s*","");
        }
        return "";
    }
    private static final Set<String> BLOCK=new HashSet<>(Arrays.asList(
        "p","div","section","article","aside","blockquote","h1","h2","h3","h4","h5","h6",
        "li","ul","ol","dt","dd","table","tr","figure","figcaption","pre","hr","mbp:pagebreak"));
    private static final Set<String> SKIP=new HashSet<>(Arrays.asList("script","style","head","noscript","svg","math","iframe","object","template"));
    private static BookPages.Book extract(Document doc,Map<String,String> labels,BookImages.Resolver resolver) throws IOException {
        StringBuilder out=new StringBuilder();
        ArrayList<BookPages.Mark> marks=new ArrayList<>();
        ArrayList<BookImages.Image> images=new ArrayList<>();
        if(labels.containsKey(""))marks.add(new BookPages.Mark(0,labels.get("")));
        // Iterative traversal avoids recursion on malformed, deeply nested books.
        Element body=doc.body();
        org.jsoup.select.NodeTraversor.traverse(new org.jsoup.select.NodeVisitor() {
            int ignored=0;
            @Override public void head(Node node,int depth) {
                if(node instanceof Element) {
                    Element e=(Element)node;
                    if(ignored>0){ignored++;return;}
                    if(resolver!=null&&!e.hasAttr("hidden")){
                        if(e.normalName().equals("img")||e.normalName().equals("image"))try{BookImages.add(images,out.length(),resolver.image(e));}catch(IOException ignoredImage){}
                        if(e.normalName().equals("svg"))for(Element img:tags(e,"image"))try{BookImages.add(images,out.length(),resolver.image(img));}catch(IOException ignoredImage){}
                    }
                    if(SKIP.contains(e.normalName())) { ignored++; return; }
                    if(BLOCK.contains(e.normalName())) newline(out,2);
                    String inline=pageLabel(e), label=labels.get(e.id());
                    if(label==null||e.id().isEmpty())label=inline;
                    if(!label.isEmpty()&&marks.size()<200000)marks.add(new BookPages.Mark(out.length(),label));
                    if(e.hasAttr("hidden")||!inline.isEmpty()){ignored++;return;}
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
        String raw=out.toString();int first=0;while(first<raw.length()&&raw.charAt(first)<=32)first++;
        String cleaned=raw.trim();ArrayList<BookPages.Mark> adjusted=new ArrayList<>();
        for(BookPages.Mark mark:marks)adjusted.add(new BookPages.Mark(Math.max(0,mark.offset()-first),mark.label()));
        ArrayList<BookImages.Image> adjustedImages=new ArrayList<>();
        for(BookImages.Image image:images)BookImages.add(adjustedImages,Math.max(0,Math.min(cleaned.length(),image.offset()-first)),image.bytes());
        return new BookPages.Book(cleaned,BookPages.normalize(adjusted,cleaned.length()),adjustedImages);
    }
    private static void newline(StringBuilder s,int n) {
        while(s.length()>0&&s.charAt(s.length()-1)==' ') s.setLength(s.length()-1);
        if(s.length()==0) return;
        int k=0;
        for(int i=s.length()-1;i>=0&&s.charAt(i)=='\n';i--) k++;
        while(k++<n) s.append('\n');
    }
}
