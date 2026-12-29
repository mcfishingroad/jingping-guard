package com.jingping.guard;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** All persistent state. Nothing here ever leaves the device. */
public final class Prefs {
    private static final String FILE = "guard_prefs";

    public static final String KEY_VPN_DESIRED = "vpn_desired";
    public static final String KEY_VPN_RUNNING = "vpn_running";
    public static final String KEY_AUTO_START = "auto_start";
    public static final String KEY_AUTO_GUARD = "auto_guard";
    public static final String KEY_GUARD_INSTALLS = "guard_installs";
    public static final String KEY_GUARD_POPUPS = "guard_popups";
    public static final String KEY_WHITELIST = "whitelist";
    public static final String KEY_PIN_ENABLED = "pin_enabled";
    public static final String KEY_PIN_SALT = "pin_salt";
    public static final String KEY_PIN_HASH = "pin_hash";
    public static final String KEY_LAST_SCAN = "last_scan";
    public static final String KEY_LAST_RISK_ALERT_COUNT = "last_risk_alert_count";
    public static final String KEY_ACCESSIBILITY_EVER_ENABLED = "accessibility_ever_enabled";

    public static final String STAT_AD_BLOCKED = "stat_ad_blocked";
    public static final String STAT_JUNK_BLOCKED = "stat_junk_blocked";
    public static final String STAT_INSTALL_BLOCKED = "stat_install_blocked";
    public static final String STAT_POPUP_BLOCKED = "stat_popup_blocked";
    public static final String STAT_APPS_REMOVED = "stat_apps_removed";

    private Prefs() {
    }

    private static SharedPreferences sp(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static boolean getBool(Context context, String key, boolean def) {
        return sp(context).getBoolean(key, def);
    }

    public static void setBool(Context context, String key, boolean value) {
        sp(context).edit().putBoolean(key, value).apply();
    }

    public static boolean isVpnDesired(Context context) {
        return getBool(context, KEY_VPN_DESIRED, false);
    }

    public static void setVpnDesired(Context context, boolean value) {
        setBool(context, KEY_VPN_DESIRED, value);
    }

    public static boolean isVpnRunning(Context context) {
        return getBool(context, KEY_VPN_RUNNING, false);
    }

    public static void setVpnRunning(Context context, boolean value) {
        setBool(context, KEY_VPN_RUNNING, value);
    }

    public static boolean isAutoStart(Context context) {
        return getBool(context, KEY_AUTO_START, true);
    }

    public static void setAutoStart(Context context, boolean value) {
        setBool(context, KEY_AUTO_START, value);
    }

    public static boolean isAutoGuard(Context context) {
        return getBool(context, KEY_AUTO_GUARD, true);
    }

    public static void setAutoGuard(Context context, boolean value) {
        setBool(context, KEY_AUTO_GUARD, value);
    }

    public static boolean hasAccessibilityEverBeenEnabled(Context context) {
        return getBool(context, KEY_ACCESSIBILITY_EVER_ENABLED, false);
    }

    public static void setAccessibilityEverEnabled(Context context, boolean value) {
        setBool(context, KEY_ACCESSIBILITY_EVER_ENABLED, value);
    }

    /** True while at least one accessibility-powered protection feature is wanted. */
    public static boolean wantsAccessibilityProtection(Context context) {
        return isAutoGuard(context) || isGuardInstalls(context) || isGuardPopups(context);
    }

    public static boolean isGuardInstalls(Context context) {
        return getBool(context, KEY_GUARD_INSTALLS, true);
    }

    public static void setGuardInstalls(Context context, boolean value) {
        setBool(context, KEY_GUARD_INSTALLS, value);
    }

    public static boolean isGuardPopups(Context context) {
        return getBool(context, KEY_GUARD_POPUPS, true);
    }

    public static void setGuardPopups(Context context, boolean value) {
        setBool(context, KEY_GUARD_POPUPS, value);
    }

    public static Set<String> getWhitelist(Context context) {
        Set<String> stored = sp(context).getStringSet(KEY_WHITELIST, Collections.<String>emptySet());
        return new HashSet<>(stored);
    }

    public static void addWhitelist(Context context, String packageName) {
        Set<String> set = getWhitelist(context);
        set.add(packageName);
        sp(context).edit().putStringSet(KEY_WHITELIST, set).apply();
    }

    public static void removeWhitelist(Context context, String packageName) {
        Set<String> set = getWhitelist(context);
        if (set.remove(packageName)) {
            sp(context).edit().putStringSet(KEY_WHITELIST, set).apply();
        }
    }

    public static void clearWhitelist(Context context) {
        sp(context).edit().remove(KEY_WHITELIST).apply();
    }

    public static boolean isPinEnabled(Context context) {
        return getBool(context, KEY_PIN_ENABLED, false)
                && !getPinHash(context).isEmpty()
                && !getPinSalt(context).isEmpty();
    }

    public static String getPinSalt(Context context) {
        return sp(context).getString(KEY_PIN_SALT, "");
    }

    public static String getPinHash(Context context) {
        return sp(context).getString(KEY_PIN_HASH, "");
    }

    public static void savePin(Context context, String salt, String hash) {
        sp(context).edit()
                .putString(KEY_PIN_SALT, salt)
                .putString(KEY_PIN_HASH, hash)
                .putBoolean(KEY_PIN_ENABLED, true)
                .apply();
    }

    public static void clearPin(Context context) {
        sp(context).edit()
                .remove(KEY_PIN_SALT)
                .remove(KEY_PIN_HASH)
                .putBoolean(KEY_PIN_ENABLED, false)
                .apply();
    }

    public static long getStat(Context context, String key) {
        return sp(context).getLong(key, 0L);
    }

    public static synchronized void addStat(Context context, String key, long delta) {
        if (delta == 0L) return;
        SharedPreferences p = sp(context);
        p.edit().putLong(key, p.getLong(key, 0L) + delta).apply();
    }

    public static synchronized void setStat(Context context, String key, long value) {
        sp(context).edit().putLong(key, value).apply();
    }

    public static long getLastScan(Context context) {
        return sp(context).getLong(KEY_LAST_SCAN, 0L);
    }

    public static void setLastScan(Context context, long value) {
        sp(context).edit().putLong(KEY_LAST_SCAN, value).apply();
    }

    public static int getLastRiskAlertCount(Context context) {
        return sp(context).getInt(KEY_LAST_RISK_ALERT_COUNT, -1);
    }

    public static void setLastRiskAlertCount(Context context, int value) {
        sp(context).edit().putInt(KEY_LAST_RISK_ALERT_COUNT, value).apply();
    }
}
