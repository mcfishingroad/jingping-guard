package com.jingping.guard;

import java.util.Locale;

/**
 * Pure-Java package/path rules for keeping system and OEM-preinstalled apps
 * out of the junk scanner. Some vendor ROMs leave an updated or preinstalled
 * app without FLAG_SYSTEM, so flags alone are not enough.
 */
final class SystemAppPolicy {
    private static final String[] VENDOR_PREFIXES = {
            "android.",
            "com.android.",
            "com.google.",
            "com.google.android.",
            "com.miui.",
            "com.mi.",
            "com.xiaomi.",
            "com.huawei.",
            "com.hihonor.",
            "com.honor.",
            "com.oppo.",
            "com.coloros.",
            "com.oplus.",
            "com.heytap.",
            "com.vivo.",
            "com.iqoo.",
            "com.bbk.",
            "com.sec.",
            "com.samsung.",
            "com.oneplus.",
            "com.realme.",
            "com.meizu.",
            "com.flyme.",
            "com.lenovo.",
            "com.zui.",
            "com.motorola.",
            "com.moto.",
            "com.transsion.",
            "com.nubia.",
            "com.smartisan.",
            "com.zte.",
            "com.tcl.",
            "com.gionee.",
            "com.coolpad.",
            "com.hisense.",
            "com.qualcomm.",
            "com.mediatek."
    };

    private SystemAppPolicy() {
    }

    static boolean isSystemPackageName(String packageName, String manufacturer, String brand) {
        if (packageName == null || packageName.isEmpty()) return false;
        if ("android".equals(packageName)) return true;
        for (String prefix : VENDOR_PREFIXES) {
            if (packageName.startsWith(prefix)) return true;
        }
        return startsWithDeviceBrand(packageName, manufacturer)
                || startsWithDeviceBrand(packageName, brand);
    }

    private static boolean startsWithDeviceBrand(String packageName, String brand) {
        if (brand == null) return false;
        String token = brand.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        if (token.length() < 3) return false;
        return packageName.toLowerCase(Locale.ROOT).startsWith("com." + token + ".");
    }

    static boolean isSystemPartitionPath(String path) {
        if (path == null) return false;
        String p = path.replace('\\', '/');
        return p.startsWith("/system/")
                || p.startsWith("/system_ext/")
                || p.startsWith("/product/")
                || p.startsWith("/vendor/")
                || p.startsWith("/apex/")
                || p.startsWith("/odm/")
                || p.startsWith("/oem/");
    }
}
