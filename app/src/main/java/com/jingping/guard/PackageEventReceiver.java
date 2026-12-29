package com.jingping.guard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Refreshes the risk cache and quickly flags a newly installed risky app. */
public class PackageEventReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getData() == null) return;
        String packageName = intent.getData().getSchemeSpecificPart();
        if (packageName == null || packageName.isEmpty()) return;
        String action = intent.getAction();
        if (action == null) return;

        AppScanner.invalidate(packageName);
        if (!Intent.ACTION_PACKAGE_ADDED.equals(action)) return;
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;

        final Context app = context.getApplicationContext();
        final PendingResult pending = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JunkApp appInfo = AppScanner.riskForPackage(app, packageName);
                    if (appInfo != null && appInfo.isHigh()) {
                        Notifier.notifyRiskyApp(app, appInfo);
                    }
                } catch (Exception ignored) {
                } finally {
                    pending.finish();
                }
            }
        }, "jp-package-scan").start();
    }
}
