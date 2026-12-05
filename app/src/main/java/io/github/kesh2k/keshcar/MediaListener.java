package io.github.kesh2k.keshcar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;

/**
 * Notification listener: granting "notification access" is what lets the launcher read the active
 * media sessions (the "now playing" card).
 *
 * It also brings Kesh Car back to the front when the head unit powers on. On Autochips/Jancar units the
 * stock services force-stop third-party launchers on power-off and put the stock launcher on top; the
 * system re-binds this listener right after that, so it can bring Home back. On other units the
 * broadcast simply never arrives and this is a no-op.
 */
public class MediaListener extends NotificationListenerService {
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final BroadcastReceiver powerOn = new BroadcastReceiver() {
    @Override public void onReceive(Context c, Intent i) { home(200); home(2000); }
  };

  /** Returns true only when this launcher is the active default HOME app. */
  private boolean isDefaultLauncher() {
    try {
      Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
      ResolveInfo ri = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
      return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
    } catch (Exception e) {
      return false;
    }
  }

  /** Puts Kesh Car on top (through the HOME intent, which is us when we are the default launcher). */
  private void home(long delay) {
    ui.postDelayed(() -> {
      try { startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(getPackageName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
      catch (Exception ignored) {}
    }, delay);
  }

  @Override public void onCreate() {
    super.onCreate();
    IntentFilter filter = new IntentFilter("autochips.intent.action.QB_POWERON");
    if (Build.VERSION.SDK_INT >= 33) {
      registerReceiver(powerOn, filter, Context.RECEIVER_EXPORTED);
    } else {
      registerReceiver(powerOn, filter);
    }
    // Re-bound right after the stock force-stop on power-off: only bring to front when we are default HOME.
    if (isDefaultLauncher()) {
      home(500);
    }
  }

  @Override public void onDestroy() {
    ui.removeCallbacksAndMessages(null);
    try { unregisterReceiver(powerOn); } catch (Exception ignored) {}
    super.onDestroy();
  }
}
