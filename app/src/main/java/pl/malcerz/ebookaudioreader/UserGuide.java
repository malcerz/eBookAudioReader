package pl.malcerz.ebookaudioreader;
import android.content.Context;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
final class UserGuide {
    private UserGuide(){}
    static String load(Context c){
        try(InputStream in=c.getAssets().open(UiLanguage.english()?"manual-en.md":"manual-pl.md")){
            String md=new String(in.readAllBytes(),StandardCharsets.UTF_8);
            // The same Markdown source is used on GitHub. Present a readable plain-text version
            // in the native reader, preserving all instructional paragraphs and link titles.
            return md.replaceAll("(?m)^#{1,6}\\s+","")
                .replaceAll("\\[([^\\]]+)\\]\\([^\\n)]*\\)","$1")
                .replaceAll("(?m)^- ","• ");
        }catch(Exception e){return UiLanguage.tr("Otwórz książkę ikoną folderu. Dotknij środka ekranu, aby pokazać menu.","Open a book using the folder icon. Tap the center to show the menu.");}
    }
}
