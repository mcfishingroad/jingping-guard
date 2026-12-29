package com.jingping.guard;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

/** Notification channels and the small number of notifications this app posts. */
public final class Notifier {
    public static final String CHANNEL_STATUS = "guard_status";
    public static final String CHANNEL_ALERTS = "guard_alerts";
    public static final String CHANNEL_CRITICAL = "guard_critical";
    public static final int ID_STATUS = 1001;
    public static final int ID_ALERT = 1002;
    public static final int ID_ACCESSIBILITY_LOST = 1003;

    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    private Notifier() {
    }

    public static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        NotificationChannel status = new NotificationChannel(
                CHANNEL_STATUS,
                context.getString(R.string.notification_channel_status),
                NotificationManager.IMPORTANCE_LOW);
        status.setDescription(context.getString(R.string.notification_channel_status_desc));
        status.setShowBadge(false);
        status.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        nm.createNotificationChannel(status);

        NotificationChannel alerts = new NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.notification_channel_alerts),
                NotificationManager.IMPORTANCE_DEFAULT);
        alerts.setDescription(context.getString(R.string.notification_channel_alerts_desc));
        nm.createNotificationChannel(alerts);

        NotificationChannel critical = new NotificationChannel(
                CHANNEL_CRITICAL,
                context.getString(R.string.notification_channel_critical),
                NotificationManager.IMPORTANCE_HIGH);
        critical.setDescription(context.getString(R.string.notification_channel_critical_desc));
        nm.createNotificationChannel(critical);
    }

    private static PendingIntent activityIntent(Context context, Class<?> target, int requestCode) {
        Intent intent = new Intent(context, target);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, requestCode, intent, FLAGS);
    }

    private static Notification.Builder builder(Context context, String channel) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(context, channel);
        } else {
            b = new Notification.Builder(context);
            if (CHANNEL_STATUS.equals(channel)) {
                b.setPriority(Notification.PRIORITY_LOW);
            } else if (CHANNEL_CRITICAL.equals(channel)) {
                b.setPriority(Notification.PRIORITY_HIGH);
            } else {
                b.setPriority(Notification.PRIORITY_DEFAULT);
            }
        }
        return b;
    }

    public static Notification buildStatusNotification(Context context) {
        PendingIntent open = activityIntent(context, MainActivity.class, 1);
        PendingIntent clean = activityIntent(context, CleanActivity.class, 2);
        Notification.Builder b = builder(context, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setColor(context.getColor(R.color.primary))
                .setContentTitle(context.getString(R.string.notification_status_title))
                .setContentText(context.getString(R.string.notification_status_text))
                .setContentIntent(open)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setLocalOnly(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_stat_shield, "清理垃圾", clean).build());
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        return b.build();
    }

    private static void postAlert(Context context, String channel, String title, String text,
                                  PendingIntent intent) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setColor(context.getColor(R.color.primary))
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(intent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setLocalOnly(true)
                .setCategory(Notification.CATEGORY_STATUS);
        nm.notify(ID_ALERT, b.build());
    }

    public static void notifyRiskyApp(Context context, JunkApp app) {
        String label = app != null && app.label != null && !app.label.trim().isEmpty()
                ? app.label : "可疑应用";
        postAlert(context, CHANNEL_ALERTS,
                "发现可疑应用：" + label,
                "它可能带来弹窗广告或乱装软件。点开检查并清理，不会自动卸载任何应用。",
                activityIntent(context, CleanActivity.class, 3));
    }

    public static void notifyRiskCount(Context context, int count) {
        if (count <= 0) return;
        postAlert(context, CHANNEL_ALERTS,
                "发现 " + count + " 个可疑应用",
                "点开查看建议清理的应用。清理前仍会由你确认，系统应用和已放行的应用不会被处理。",
                activityIntent(context, CleanActivity.class, 4));
    }

    public static void notifyProtectionNeedsAttention(Context context, String reason) {
        postAlert(context, CHANNEL_CRITICAL,
                "守护还没有完全开启",
                reason,
                activityIntent(context, MainActivity.class, 5));
    }

    /**
     * Shows an unmissable warning when the accessibility service that powers
     * install cancellation, junk-app exit and popup closing has been lost.
     * A normal app cannot re-enable accessibility by itself, so the action
     * takes the user straight to the guided setup/accessibility screen.
     */
    public static void notifyAccessibilityLost(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent intent = new Intent(context, SetupActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra(SetupActivity.EXTRA_OPEN_ACCESSIBILITY, true);
        PendingIntent openAccessibility = PendingIntent.getActivity(context, 6, intent, FLAGS);
        Notification.Builder b = builder(context, CHANNEL_CRITICAL)
                .setSmallIcon(R.drawable.ic_stat_shield)
                .setColor(context.getColor(R.color.primary))
                .setContentTitle("垃圾拦截已关闭")
                .setContentText("安装拦截、可疑应用退出和弹窗关闭已失效，点这里重新开启。")
                .setStyle(new Notification.BigTextStyle().bigText(
                        "垃圾拦截已关闭。安装拦截、可疑应用退出和弹窗关闭已失效，点这里重新开启。"))
                .setContentIntent(openAccessibility)
                .setAutoCancel(false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setLocalOnly(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .addAction(new Notification.Action.Builder(
                        R.drawable.ic_stat_shield, "去重新开启", openAccessibility).build());
        nm.notify(ID_ACCESSIBILITY_LOST, b.build());
    }

    public static void cancelAccessibilityLostAlert(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(ID_ACCESSIBILITY_LOST);
    }

    /** Updates the accessibility warning based on the current protection state. */
    public static void updateAccessibilityAlert(Context context) {
        if (Prefs.hasAccessibilityEverBeenEnabled(context)
                && Prefs.wantsAccessibilityProtection(context)
                && !GuardAccessibilityService.isEnabled(context)) {
            notifyAccessibilityLost(context);
        } else {
            cancelAccessibilityLostAlert(context);
        }
    }

    public static void cancelRiskAlert(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(ID_ALERT);
    }
}
