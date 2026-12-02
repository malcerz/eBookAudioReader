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
    public static Locale locale(){return english?Locale.ENGLISH:new Locale("pl");}
    public static void select(Context c,boolean en){
        c.getSharedPreferences("ui_language",0).edit().putString("language",en?"en":"pl").commit();
        english=en;
    }
}
