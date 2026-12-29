package com.jingping.guard;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The "hands" of the guard. It only reacts to a small, deliberately narrow set
 * of visible windows:
 *   1. our own bulk-uninstall confirmation dialogs;
 *   2. package-installer dialogs (cancel them when install protection is on);
 *   3. the foreground window of a high-risk app (send the user home);
 *   4. activities whose class name is clearly an ad activity (send back).
 *
 * It does not read or store screen text, passwords, messages or input.
 */
public class GuardAccessibilityService extends AccessibilityService {
    private static volatile GuardAccessibilityService sInstance;
    private static volatile long sAutoUninstallUntilElapsed;

    private static final String[] CONFIRM_TEXTS = {
            "确定", "确认", "卸载", "仍要卸载", "确定卸载", "OK", "Uninstall", "Yes", "卸载应用"
    };
    private static final String[] CANCEL_TEXTS = {
            "取消", "Cancel", "不允许", "拒绝", "Deny", "Not now"
    };
    // Install-cancel is restricted to real package-installer windows. Broad OEM
    // "system manager"/security-center packages also host permission and privacy
    // dialogs; treating those as installers could click "取消" in unrelated UI.
    private static final Set<String> INSTALLER_PACKAGES = new HashSet<>(Arrays.asList(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.sec.android.app.packageinstaller",
            "com.huawei.android.packageinstaller",
            "com.zui.packageinstaller"
    ));
    private static final String[] SYSTEM_DIALOG_PACKAGES = {
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.sec.android.app.packageinstaller",
            "com.android.settings",
            "com.google.android.settings",
            "com.huawei.systemmanager",
            "com.coloros.safecenter",
            "com.oppo.safe",
            "com.vivo.abe",
            "com.iqoo.secure"
    };


    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable installPoller = new Runnable() {
        @Override
        public void run() {
            boolean guardInstalls = Prefs.isGuardInstalls(GuardAccessibilityService.this);
            boolean needWindow = guardInstalls || pendingInstallBanner;
            boolean installerVisible = false;
            PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
            boolean interactive = powerManager == null || powerManager.isInteractive();
            if (needWindow && interactive) {
                AccessibilityNodeInfo root = null;
                try {
                    root = getRootInActiveWindow();
                    if (root != null) {
                        CharSequence pkgSeq = root.getPackageName();
                        String pkg = pkgSeq == null ? null : pkgSeq.toString();
                        installerVisible = pkg != null && isInstallerPackage(pkg);
                        if (guardInstalls && installerVisible) {
                            maybeCancelInstall(pkg, "");
                        }
                    }
                } catch (Exception ignored) {
                } finally {
                    if (root != null) root.recycle();
                }
                long now = SystemClock.elapsedRealtime();
                if (pendingInstallBanner && now - pendingInstallBannerAt > 250L
                        && (!installerVisible || now - pendingInstallBannerAt > 2500L)) {
                    pendingInstallBanner = false;
                    showBanner("已取消可疑安装");
                }
            }
            handler.postDelayed(this, 800L);
        }
    };
    private final Runnable autoUninstallPoller = new Runnable() {
        @Override
        public void run() {
            if (!isAutoUninstallArmed()) return;
            AccessibilityNodeInfo root = null;
            try {
                root = getRootInActiveWindow();
                if (root != null) {
                    CharSequence pkgSeq = root.getPackageName();
                    if (pkgSeq != null && isSystemDialogPackage(pkgSeq.toString())) {
                        maybeConfirmUninstall(pkgSeq.toString());
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (root != null) root.recycle();
            }
            if (isAutoUninstallArmed()) handler.postDelayed(this, 400L);
        }
    };
    private long lastInstallCancelAt;
    private boolean pendingInstallBanner;
    private long pendingInstallBannerAt;
    private long lastJunkBlockAt;
    private String lastJunkBlockPackage;
    private long lastAdBackAt;
    private String lastAdBackPackage;
    private String lastAdBackClass;
    private long lastAutoClickAt;
    private WindowManager bannerWindowManager;
    private View bannerView;
    private final Runnable hideBannerRunnable = new Runnable() {
        @Override
        public void run() {
            removeBanner();
        }
    };

    public static boolean isRunning() {
        return sInstance != null;
    }

    public static void armAutoUninstall() {
        sAutoUninstallUntilElapsed = SystemClock.elapsedRealtime() + 45000L;
        GuardAccessibilityService service = sInstance;
        if (service != null) {
            service.handler.removeCallbacks(service.autoUninstallPoller);
            service.handler.postDelayed(service.autoUninstallPoller, 250L);
        }
    }

    public static void disarmAutoUninstall() {
        sAutoUninstallUntilElapsed = 0L;
        GuardAccessibilityService service = sInstance;
        if (service != null) service.handler.removeCallbacks(service.autoUninstallPoller);
    }

    public static boolean isEnabled(Context context) {
        AccessibilityManager manager = (AccessibilityManager) context.getSystemService(
                Context.ACCESSIBILITY_SERVICE);
        if (manager == null || !manager.isEnabled()) return false;
        try {
            List<AccessibilityServiceInfo> enabled = manager.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            if (enabled == null) return false;
            String prefix = context.getPackageName() + "/";
            for (AccessibilityServiceInfo info : enabled) {
                if (info != null && info.getId() != null && info.getId().startsWith(prefix)) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        sInstance = this;
        bannerWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (!Prefs.hasAccessibilityEverBeenEnabled(this)) {
            Prefs.setAccessibilityEverEnabled(this, true);
        }
        Notifier.cancelAccessibilityLostAlert(this);
        handler.removeCallbacks(installPoller);
        handler.postDelayed(installPoller, 800L);
        // Do the first PackageManager pass off the main thread; after this the
        // window-event path is a cheap cache lookup even on low-end phones.
        AppScanner.prewarm(this);
    }

    @Override
    public void onInterrupt() {
        // Nothing to interrupt.
    }

    @Override
    public void onDestroy() {
        removeBanner();
        sInstance = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            return;
        }
        CharSequence packageSeq = event.getPackageName();
        if (packageSeq == null) return;
        String pkg = packageSeq.toString();
        CharSequence classSeq = event.getClassName();
        String className = classSeq == null ? "" : classSeq.toString();

        boolean armed = isAutoUninstallArmed();
        if (armed && isSystemDialogPackage(pkg)) {
            if (maybeConfirmUninstall(pkg)) return;
        }

        if (isInstallerPackage(pkg) && maybeCancelInstall(pkg, className)) {
            return;
        }

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (maybeStopJunkApp(pkg)) return;
            maybeCloseAdActivity(pkg, className);
        }
    }

    private static boolean isAutoUninstallArmed() {
        long until = sAutoUninstallUntilElapsed;
        if (until == 0L) return false;
        if (SystemClock.elapsedRealtime() > until) {
            sAutoUninstallUntilElapsed = 0L;
            return false;
        }
        return true;
    }

    private static boolean isInstallerPackage(String pkg) {
        return pkg != null && (INSTALLER_PACKAGES.contains(pkg)
                || pkg.toLowerCase(Locale.ROOT).contains("packageinstaller"));
    }

    private static boolean isSystemDialogPackage(String pkg) {
        if (pkg == null) return false;
        if (isInstallerPackage(pkg)) return true;
        for (String candidate : SYSTEM_DIALOG_PACKAGES) {
            if (candidate.equals(pkg)) return true;
        }
        return false;
    }

    private boolean maybeConfirmUninstall(String pkg) {
        if (!isAutoUninstallArmed() || !isSystemDialogPackage(pkg)) return false;
        long now = SystemClock.elapsedRealtime();
        if (now - lastAutoClickAt < 700L) return false;

        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root == null) return false;
            String text = collectText(root);
            String lower = text.toLowerCase(Locale.ROOT);
            boolean mentionsUninstall = text.contains("卸载") || lower.contains("uninstall");
            boolean hasCancel = text.contains("取消") || lower.contains("cancel");
            if (!mentionsUninstall || !hasCancel) return false;
            boolean clicked = clickFirstLabel(root, CONFIRM_TEXTS);
            if (clicked) {
                lastAutoClickAt = now;
                // Keep the 45s session armed so an OEM's second confirmation
                // ("仍要卸载", admin warning, etc.) can also be accepted.
                // CleanActivity disarms explicitly when the batch advances/ends.
                return true;
            }
        } catch (Exception ignored) {
        } finally {
            if (root != null) root.recycle();
        }
        return false;
    }

    private boolean maybeCancelInstall(String pkg, String className) {
        if (!Prefs.isGuardInstalls(this)) return false;
        if (!isInstallerPackage(pkg)) return false;
        long now = SystemClock.elapsedRealtime();
        if (now - lastInstallCancelAt < 1200L) return false;

        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root == null) return false;
            String text = collectText(root);
            String lower = text.toLowerCase(Locale.ROOT);
            if (text.contains("卸载") || lower.contains("uninstall")) return false;
            // Let the family install an updated copy of this guard itself.
            if (text.contains(getString(R.string.app_name))) return false;
            boolean mentionsInstall = text.contains("安装") || lower.contains("install");
            boolean hasCancel = text.contains("取消") || lower.contains("cancel");
            if (!mentionsInstall || !hasCancel) return false;
            boolean clicked = clickFirstLabel(root, CANCEL_TEXTS);
            if (clicked) {
                lastInstallCancelAt = now;
                Prefs.addStat(this, Prefs.STAT_INSTALL_BLOCKED, 1L);
                // Wait until the system dialog has actually disappeared before
                // claiming success; otherwise the old Toast and the still-visible
                // installer dialog can contradict each other.
                pendingInstallBanner = true;
                pendingInstallBannerAt = now;
                handler.removeCallbacks(installPoller);
                handler.postDelayed(installPoller, 250L);
                return true;
            }
        } catch (Exception ignored) {
        } finally {
            if (root != null) root.recycle();
        }
        return false;
    }

    private boolean maybeStopJunkApp(String pkg) {
        if (pkg == null || !Prefs.isAutoGuard(this)) return false;
        if (pkg.equals(getPackageName())) return false;
        long now = SystemClock.elapsedRealtime();
        if (pkg.equals(lastJunkBlockPackage) && now - lastJunkBlockAt < 1200L) return false;

        JunkApp junk = AppScanner.riskForPackage(this, pkg);
        if (junk == null || junk.level < JunkApp.LEVEL_HIGH) return false;

        boolean ok = performGlobalAction(GLOBAL_ACTION_HOME);
        if (ok) {
            lastJunkBlockPackage = pkg;
            lastJunkBlockAt = now;
            Prefs.addStat(this, Prefs.STAT_JUNK_BLOCKED, 1L);
            showBanner("已为你退出可疑应用：" + junk.label);
        }
        return ok;
    }

    private void maybeCloseAdActivity(String pkg, String className) {
        if (pkg == null || className == null || className.isEmpty()) return;
        if (!Prefs.isGuardPopups(this)) return;
        if (AppScanner.isTrusted(this, pkg)) return;
        if (isSystemPackage(pkg)) return;
        if (isInstallerPackage(pkg)) return;

        if (!AdClassMatcher.isAdActivity(className)) return;

        long now = SystemClock.elapsedRealtime();
        if (pkg.equals(lastAdBackPackage) && className.equals(lastAdBackClass)
                && now - lastAdBackAt < 1600L) {
            return;
        }
        // Do not fight with the installer flow or with our own screens.
        if (isAutoUninstallArmed()) return;

        boolean ok = performGlobalAction(GLOBAL_ACTION_BACK);
        if (ok) {
            lastAdBackPackage = pkg;
            lastAdBackClass = className;
            lastAdBackAt = now;
            Prefs.addStat(this, Prefs.STAT_POPUP_BLOCKED, 1L);
            showBanner("已关闭一个弹窗广告");
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * Shows a short guard confirmation above other apps. A background Toast is
     * frequently killed by Android (especially during installer windows), while
     * TYPE_ACCESSIBILITY_OVERLAY is allowed for the enabled accessibility service.
     */
    private void showBanner(String text) {
        removeBanner();
        if (bannerWindowManager == null) {
            bannerWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        }
        if (bannerWindowManager == null) {
            Ui.toast(this, text);
            return;
        }
        TextView view = new TextView(this);
        view.setText("✓ " + text);
        view.setTextColor(0xFFFFFFFF);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        view.setTypeface(Typeface.DEFAULT_BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(16), dp(10), dp(16), dp(10));
        view.setMaxWidth(dp(360));
        view.setElevation(dp(4));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xF0147A56);
        background.setCornerRadius(dp(22));
        view.setBackground(background);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(64);
        try {
            bannerWindowManager.addView(view, lp);
            bannerView = view;
            handler.removeCallbacks(hideBannerRunnable);
            handler.postDelayed(hideBannerRunnable, 2200L);
        } catch (Exception e) {
            bannerView = null;
            Ui.toast(this, text);
        }
    }

    private void removeBanner() {
        handler.removeCallbacks(hideBannerRunnable);
        if (bannerView != null && bannerWindowManager != null) {
            try {
                bannerWindowManager.removeView(bannerView);
            } catch (Exception ignored) {
            }
        }
        bannerView = null;
    }

    private boolean isSystemPackage(String pkg) {
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            return (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                    || (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private String collectText(AccessibilityNodeInfo root) {
        StringBuilder sb = new StringBuilder();
        collectTextRecursive(root, sb, new int[] {0}, 0);
        return sb.toString();
    }

    private void collectTextRecursive(AccessibilityNodeInfo node, StringBuilder sb, int[] visited, int depth) {
        if (node == null || depth > 32 || visited[0] > 700 || sb.length() > 3000) return;
        visited[0]++;
        CharSequence text = node.getText();
        if (text != null) appendLimited(sb, text);
        CharSequence desc = node.getContentDescription();
        if (desc != null) appendLimited(sb, desc);
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
                if (child != null) collectTextRecursive(child, sb, visited, depth + 1);
            } catch (Exception ignored) {
            } finally {
                if (child != null) child.recycle();
            }
        }
    }

    private static void appendLimited(StringBuilder sb, CharSequence value) {
        if (sb.length() >= 3000) return;
        int room = 3000 - sb.length();
        if (value.length() > room) value = value.subSequence(0, room);
        sb.append(value).append(' ');
    }

    private boolean clickFirstLabel(AccessibilityNodeInfo root, String[] labels) {
        return clickRecursive(root, labels, 0, new int[] {0});
    }

    private boolean clickRecursive(AccessibilityNodeInfo node, String[] labels, int depth, int[] visited) {
        if (node == null || depth > 40 || visited[0] > 800) return false;
        visited[0]++;
        if (matchesAny(node, labels) && clickSelfOrAncestor(node)) return true;
        int childCount = node.getChildCount();
        for (int i = 0; i < childCount; i++) {
            AccessibilityNodeInfo child = null;
            try {
                child = node.getChild(i);
                if (child != null && clickRecursive(child, labels, depth + 1, visited)) {
                    return true;
                }
            } catch (Exception ignored) {
            } finally {
                if (child != null) child.recycle();
            }
        }
        return false;
    }

    private static boolean matchesAny(AccessibilityNodeInfo node, String[] labels) {
        String text = normalized(node.getText());
        String desc = normalized(node.getContentDescription());
        for (String label : labels) {
            String target = label.toLowerCase(Locale.ROOT).trim();
            if (!target.isEmpty() && (target.equals(text) || target.equals(desc))) return true;
        }
        return false;
    }

    private static String normalized(CharSequence value) {
        if (value == null) return "";
        return value.toString().trim().toLowerCase(Locale.ROOT);
    }

    private static boolean clickSelfOrAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = node;
        AccessibilityNodeInfo parent = null;
        try {
            for (int i = 0; i < 4 && current != null; i++) {
                if (current.isClickable() && current.isEnabled()) {
                    return current.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                }
                parent = current.getParent();
                if (parent == null) break;
                if (i > 0) current.recycle();
                current = parent;
                parent = null;
            }
        } catch (Exception ignored) {
        } finally {
            if (parent != null) parent.recycle();
            // current is either the original node (owned by caller) or an ancestor
            // that was not recycled yet. Avoid recycling the caller's root.
            if (current != null && current != node) current.recycle();
        }
        return false;
    }
}
