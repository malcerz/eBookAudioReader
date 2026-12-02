package pl.malcerz.ebookaudioreader;

import android.content.SharedPreferences;

final class Profile {
    String name, font;
    int bg, gray;
    float size, words, letters, line, left, right, top, bottom, clearance, cutoutScale, paragraph;
    boolean justify;

    static Profile load(SharedPreferences prefs, int i) {
        String k = "profile." + i + ".";
        Profile p = new Profile();
        p.name = prefs.getString(k+"name", new String[]{UiLanguage.tr("Dzienny","Day"),"Sepia",UiLanguage.tr("Nocny","Night")}[i]);
        p.font = prefs.getString(k+"font","serif");
        p.bg = prefs.getInt(k+"bg", new int[]{0xfff4f4f4,0xffe7d9b8,0xff000000}[i]);
        p.gray = prefs.getInt(k+"gray", i == 2 ? 200 : 25);
        p.size = prefs.getFloat(k+"size", 19);
        p.words = prefs.getFloat(k+"words", 0);
        p.letters = prefs.getFloat(k+"letters", 0);
        p.line = prefs.getFloat(k+"line", 1.15f);
        p.left = prefs.getFloat(k+"left", 5);
        p.right = prefs.getFloat(k+"right", 5);
        p.top = prefs.getFloat(k+"top", 0);
        p.bottom = prefs.getFloat(k+"bottom", 4);
        p.clearance = prefs.getFloat(k+"clearance.v3", .5f);
        p.cutoutScale = prefs.getFloat(k+"cutoutScale",100);
        p.paragraph = prefs.getFloat(k+"paragraph",10);
        p.justify = prefs.getBoolean(k+"justify.v2", true);
        return p;
    }

    void save(SharedPreferences prefs, int i) {
        String k = "profile." + i + ".";
        prefs.edit().putString(k+"name",name).putString(k+"font",font).putInt(k+"bg",bg).putInt(k+"gray",gray)
            .putFloat(k+"size",size).putFloat(k+"words",words).putFloat(k+"letters",letters)
            .putFloat(k+"paragraph",paragraph).putFloat(k+"line",line).putFloat(k+"left",left).putFloat(k+"right",right)
            .putFloat(k+"top",top).putFloat(k+"bottom",bottom)
            .putFloat(k+"clearance.v3",clearance).putFloat(k+"cutoutScale",cutoutScale).putBoolean(k+"justify.v2",justify).apply();
    }
}
