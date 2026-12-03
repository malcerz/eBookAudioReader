package pl.malcerz.ebookaudioreader;
import android.content.*;
public final class UpdateResultReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context,Intent intent){GitHubAutoUpdater.result(context,intent);}
}
