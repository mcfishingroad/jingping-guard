package com.jingping.guard;

import java.util.Locale;

/**
 * Pure-Java classifier for "this Activity class is obviously an ad page".
 * Kept separate from the AccessibilityService so the false-positive-prone
 * matching rules can be unit tested on a normal JVM.
 */
final class AdClassMatcher {
    private static final String[] SDK_MARKERS = {
            "interstitialad", "rewardvideo", "rewardedvideo", "applovininterstitial",
            "unityads", "chartboost", "vunglead", "mopub", "pangle", "pangolin"
    };
    private static final String[] AD_PREFIXES = {
            "adlanding", "addetail", "adwebview", "adinterstitial", "advertactivity",
            "advertiseactivity"
    };

    private AdClassMatcher() {
    }

    static boolean isAdActivity(String className) {
        if (className == null) return false;
        int split = Math.max(className.lastIndexOf('.'), className.lastIndexOf('$'));
        String simple = split >= 0 ? className.substring(split + 1) : className;
        // Case-sensitive suffix matching is deliberate: a case-insensitive
        // "adactivity" suffix would also match DownloadActivity, HeadActivity,
        // ThreadActivity and other legitimate class names.
        if (simple.endsWith("AdActivity") || simple.endsWith("ADActivity")) return true;
        String lower = simple.toLowerCase(Locale.ROOT);
        for (String marker : SDK_MARKERS) {
            if (lower.contains(marker)) return true;
        }
        for (String prefix : AD_PREFIXES) {
            if (lower.startsWith(prefix)) return true;
        }
        return false;
    }
}
