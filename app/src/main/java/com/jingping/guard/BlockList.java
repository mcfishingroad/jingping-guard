package com.jingping.guard;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Immutable domain-suffix blocklist loaded from the APK assets. */
final class BlockList {
    private static final String TAG = "JingPingBlockList";
    private final Set<String> blocked;
    private final Set<String> allowed;

    private BlockList(Set<String> blocked, Set<String> allowed) {
        this.blocked = blocked;
        this.allowed = allowed;
    }

    static BlockList load(Context context) {
        Set<String> blocked = new HashSet<>();
        Set<String> allowed = new HashSet<>();
        readAsset(context, "blocklist.txt", blocked);
        readAsset(context, "allowlist.txt", allowed);
        Log.i(TAG, "Loaded " + blocked.size() + " blocked domains and "
                + allowed.size() + " allowlisted domains");
        return new BlockList(blocked, allowed);
    }

    int size() {
        return blocked.size();
    }

    boolean isBlocked(String rawDomain) {
        String domain = normalize(rawDomain);
        if (domain == null) return false;

        int start = 0;
        String suffix = domain;
        while (true) {
            if (allowed.contains(suffix)) return false;
            int dot = domain.indexOf('.', start);
            if (dot < 0 || dot + 1 >= domain.length()) break;
            start = dot + 1;
            suffix = domain.substring(start);
        }
        start = 0;
        suffix = domain;
        while (true) {
            if (blocked.contains(suffix)) return true;
            int dot = domain.indexOf('.', start);
            if (dot < 0 || dot + 1 >= domain.length()) break;
            start = dot + 1;
            suffix = domain.substring(start);
        }
        return false;
    }

    private static void readAsset(Context context, String name, Set<String> target) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open(name), Charset.forName("UTF-8")))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                    continue;
                }
                int comment = trimmed.indexOf('#');
                if (comment >= 0) trimmed = trimmed.substring(0, comment).trim();
                String candidate = trimmed;
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 2 && (parts[0].equals("0.0.0.0")
                        || parts[0].equals("127.0.0.1") || parts[0].equals("::")
                        || parts[0].equals("::1"))) {
                    candidate = parts[1];
                }
                String domain = normalize(candidate);
                if (domain != null) target.add(domain);
            }
        } catch (Exception e) {
            Log.e(TAG, "Unable to read " + name, e);
        }
    }

    static String normalize(String raw) {
        if (raw == null) return null;
        String d = raw.trim().toLowerCase(Locale.ROOT);
        while (d.endsWith(".")) d = d.substring(0, d.length() - 1);
        if (d.startsWith(".")) d = d.substring(1);
        if (d.length() < 4 || d.length() > 253 || d.indexOf('.') < 0) return null;
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_';
            if (!ok) return null;
        }
        if (d.startsWith(".") || d.startsWith("-") || d.endsWith("-")) return null;
        return d;
    }
}
