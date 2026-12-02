package pl.malcerz.ebookaudioreader;
import android.graphics.Typeface;
final class ReaderFonts {
    static final String[] IDS={"serif","sans-serif","sans-serif-condensed","sans-serif-light","sans-serif-medium","monospace","casual"};
    static String[] labels(){return new String[]{UiLanguage.tr("Szeryfowy (Noto Serif)","Serif (Noto Serif)"),UiLanguage.tr("Bezszeryfowy (Roboto)","Sans serif (Roboto)"),"Roboto Condensed","Roboto Light","Roboto Medium",UiLanguage.tr("Monospace (stała szerokość)","Monospace"),UiLanguage.tr("Odręczny (Casual)","Casual")};}
    static int index(String id){for(int i=0;i<IDS.length;i++)if(IDS[i].equals(id))return i;return 0;}
    static Typeface face(String id){return Typeface.create(IDS[index(id)],Typeface.NORMAL);}
}
