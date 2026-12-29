package com.jingping.guard;

import android.content.Context;

import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;

/** Small local PIN helper for preventing accidental changes by an elderly user. */
public final class PinUtils {
    private static final Charset UTF_8 = Charset.forName("UTF-8");
    private static final int ITERATIONS = 12000;

    private PinUtils() {
    }

    public static boolean isWellFormed(String pin) {
        return pin != null && pin.matches("\\d{4}");
    }

    public static String newSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return toHex(salt);
    }

    public static String hashPin(String pin, String salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] value = (salt + ":" + pin).getBytes(UTF_8);
            for (int i = 0; i < ITERATIONS; i++) {
                digest.reset();
                value = digest.digest(value);
            }
            return toHex(value);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static void setPin(Context context, String pin) {
        String salt = newSalt();
        Prefs.savePin(context, salt, hashPin(pin, salt));
    }

    public static boolean verify(Context context, String pin) {
        if (!isWellFormed(pin) || !Prefs.isPinEnabled(context)) return false;
        String expected = Prefs.getPinHash(context);
        String actual = hashPin(pin, Prefs.getPinSalt(context));
        return MessageDigest.isEqual(
                expected.toLowerCase(Locale.ROOT).getBytes(UTF_8),
                actual.toLowerCase(Locale.ROOT).getBytes(UTF_8));
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
