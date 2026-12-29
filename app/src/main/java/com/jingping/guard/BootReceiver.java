package com.jingping.guard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;

/** Restores protection after a reboot or an app update. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        GuardJobService.schedule(context);
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        if (!Prefs.isVpnDesired(context)) return;

        try {
            if (VpnService.prepare(context) == null) {
                AdBlockVpnService.startVpn(context);
            } else {
                Notifier.notifyProtectionNeedsAttention(context,
                        "重启后广告过滤没有自动恢复，因为系统还没有授权 VPN。点开按引导重新开启即可。");
            }
        } catch (Exception e) {
            Notifier.notifyProtectionNeedsAttention(context,
                    "开机自启被系统阻止了。请允许忽略电池优化，并在手机管家里允许「净屏守护」自启动。");
        }
    }
}
