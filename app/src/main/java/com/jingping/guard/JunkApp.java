package com.jingping.guard;

/** Result of the on-device risk heuristic for one installed package. */
public final class JunkApp {
    public static final int LEVEL_LOW = 0;
    public static final int LEVEL_MEDIUM = 1;
    public static final int LEVEL_HIGH = 2;

    public final String packageName;
    public final String label;
    public final String reasons;
    public final int score;
    public final int level;

    public JunkApp(String packageName, String label, String reasons, int score, int level) {
        this.packageName = packageName;
        this.label = label;
        this.reasons = reasons;
        this.score = score;
        this.level = level;
    }

    public boolean isHigh() {
        return level >= LEVEL_HIGH;
    }

    public boolean isSuspicious() {
        return level >= LEVEL_MEDIUM;
    }
}
