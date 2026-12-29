package com.jingping.guard;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

public class GuardApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Notifier.createChannels(this);
        GuardJobService.schedule(this);
        registerPackageWatcher();
    }

    /**
     * PACKAGE_ADDED sent to the manifest receiver is blocked by Android's
     * background execution limits on Android 8+. A receiver registered while
     * this process is alive (kept alive by the foreground VPN/accessibility
     * services) still receives package broadcasts. The manifest receiver stays
     * as a fallback for cases where the process is not running.
     */
    private void registerPackageWatcher() {
        try {
            PackageEventReceiver receiver = new PackageEventReceiver();
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_PACKAGE_ADDED);
            filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            filter.addDataScheme("package");
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(receiver, filter);
            }
        } catch (Exception ignored) {
        }
    }
}
