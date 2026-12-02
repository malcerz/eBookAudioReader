package pl.malcerz.ebookaudioreader;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

public final class UiLanguage {
    private static volatile boolean english;
    private UiLanguage(){}
    public static void initialize(Context c){english=c.getSharedPreferences("ui_language",0).getString("language","pl").equals("en");}
    public static boolean english(){return english;}
    public static String tr(String pl,String en){return english?en:pl;}
    /** Display-only labels, never applied to book text, user filenames or stored IDs. */
    public static String catalog(String s){
        if(!english||s==null)return s;
        s=s.replace("Systemowy TTS Androida","Android system TTS");
        s=s.replace("31 języków, 10 głosów (męskie i żeńskie), bardzo szybki","31 languages, 10 voices (male and female), very fast");
        s=s.replace("CPU XNNPACK · głos męski","CPU XNNPACK · male voice");
        s=s.replace("Vulkan Compute · dekoder FP16 · rozmiar orientacyjny","Vulkan Compute · FP16 decoder · approximate size");
        s=s.replace("Enkoder własnego głosu","Custom voice encoder");
        s=s.replace("najszybszy, najmniejszy","fastest, smallest");
        s=s.replace("pełna precyzja, największy","full precision, largest");
        s=s.replace("pośredni","intermediate");
        s=s.replace("jakość ","quality ");
        s=s.replace("żeński","female");
        s=s.replace("męski","male");
        s=s.replace("mężczyzna","male");
        s=s.replace("kobieta","female");
        s=s.replace("Pobieranie ","Downloading ");
        s=s.replace("Rozpakowywanie","Extracting");
        s=s.replace("Przygotowanie","Preparing");
        s=s.replace("Zapisywanie kopii w Pobrane/Czytacz/Modele","Saving backup to Downloads/Czytacz/Modele");
        s=s.replace("Zapisywanie","Saving");
        s=s.replace("Instalowanie ","Installing ");
        s=s.replace("Import: ","Import: ");
        s=s.replace("Gotowe","Ready");
        s=s.replace("Tworzenie głosu","Creating voice");
        s=s.replace("Wczytywanie ","Loading ");
        return s;
    }
    public static Locale locale(){return english?Locale.ENGLISH:new Locale("pl");}
    public static void select(Context c,boolean en){
        c.getSharedPreferences("ui_language",0).edit().putString("language",en?"en":"pl").commit();
        english=en;
    }
}
