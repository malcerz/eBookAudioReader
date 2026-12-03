package pl.malcerz.ebookaudioreader;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import static pl.malcerz.ebookaudioreader.UiLanguage.tr;

final class UpdateSettings {
    private static AlertDialog shown;
    static void show(MainActivity activity){
        if(shown!=null&&shown.isShowing())return;
        android.content.SharedPreferences prefs=GitHubAutoUpdater.prefs(activity);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);
        int padding=(int)(16*activity.getResources().getDisplayMetrics().density);panel.setPadding(padding,padding,padding,padding);
        ScrollView scroll=new ScrollView(activity);scroll.addView(panel);
        TextView version=new TextView(activity);panel.addView(version);
        try{long code=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).getLongVersionCode();
            version.setText(tr("Zainstalowana wersja: ","Installed version: ")+BuildConfig.VERSION_NAME+" ("+code+")");
        }catch(Exception ignored){version.setText(BuildConfig.VERSION_NAME);}
        TextView status=new TextView(activity);status.setPadding(0,padding,0,padding);panel.addView(status);
        add(panel,"check",tr("Automatycznie sprawdzaj aktualizacje","Automatically check for updates"));
        add(panel,"download",tr("Automatycznie pobieraj APK","Automatically download APK"));
        add(panel,"install",tr("Automatycznie instaluj aktualizacje","Automatically install updates"));
        add(panel,"wifi",tr("Pobieraj tylko przez Wi-Fi","Download only over Wi-Fi"));
        add(panel,"idle",tr("Aktualizuj tylko poza odtwarzaniem audio i TTS","Only update when audio and TTS are idle"));
        TextView note=new TextView(activity);note.setText(tr(
            "Automatyczna instalacja jest odłożona, gdy Czytacz jest otwarty. Wyłączenie ochrony audio może przerwać odtwarzanie. Android może wymagać potwierdzenia. Sprawdzanie w tle jest planowane co godzinę, ale system może je opóźniać.",
            "Automatic installation is deferred while the reader is open. Disabling audio protection can interrupt playback. Android may require confirmation. Background checks are scheduled hourly, but Android may delay them."));
        note.setTextSize(12);panel.addView(note);
        button(panel,tr("Sprawdź aktualizacje teraz","Check for updates now"),()->GitHubAutoUpdater.enqueue(activity,GitHubAutoUpdater.CHECK));
        button(panel,tr("Pobierz nową wersję","Download new version"),()->GitHubAutoUpdater.enqueue(activity,GitHubAutoUpdater.DOWNLOAD));
        button(panel,tr("Zainstaluj aktualizację","Install update"),()->GitHubAutoUpdater.enqueue(activity,GitHubAutoUpdater.INSTALL));
        MaterialButton permission=button(panel,tr("Zezwól na instalowanie aplikacji","Allow app installation"),()->{
            try{activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}
            catch(Exception e){Toast.makeText(activity,tr("Otwórz uprawnienia instalacji w ustawieniach Androida","Open installation permissions in Android settings"),Toast.LENGTH_LONG).show();}
        });
        MaterialButton notifications=button(panel,tr("Włącz powiadomienia o aktualizacjach","Enable update notifications"),()->{
            if(Build.VERSION.SDK_INT>=33&&activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8105);
            else activity.startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,activity.getPackageName()));
        });
        button(panel,"GitHub Releases",()->activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(UpdateManifest.REPO+"/releases/latest"))));
        AlertDialog d=new MaterialAlertDialogBuilder(activity).setTitle(tr("Aktualizacje aplikacji","App updates")).setView(scroll).setPositiveButton(tr("Zamknij","Close"),null).create();
        Handler ui=new Handler(Looper.getMainLooper());
        Runnable refresh=new Runnable(){public void run(){
            if(!d.isShowing())return;
            status.setText(GitHubAutoUpdater.status(activity));
            permission.setVisibility(activity.getPackageManager().canRequestPackageInstalls()?View.GONE:View.VISIBLE);
            notifications.setVisibility(activity.getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()?View.GONE:View.VISIBLE);
            ui.postDelayed(this,500);
        }};
        shown=d;d.setOnDismissListener(v->{ui.removeCallbacks(refresh);if(shown==d)shown=null;});d.show();ui.post(refresh);
    }
    private static void add(LinearLayout panel,String key,String title){
        android.content.Context c=panel.getContext();
        MaterialSwitch toggle=new MaterialSwitch(c);toggle.setText(title);toggle.setChecked(GitHubAutoUpdater.enabled(c,key));
        panel.addView(toggle,new LinearLayout.LayoutParams(-1,-2));
        toggle.setOnCheckedChangeListener((v,checked)->{
            GitHubAutoUpdater.prefs(c).edit().putBoolean(key,checked).apply();
            GitHubAutoUpdater.configure(c);
            if(key.equals("check")&&checked)GitHubAutoUpdater.enqueue(c,GitHubAutoUpdater.AUTO);
        });
    }
    private static MaterialButton button(LinearLayout panel,String title,Runnable run){
        MaterialButton b=new MaterialButton(panel.getContext());b.setText(title);b.setOnClickListener(v->run.run());panel.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
}
