package ir.hamzah.securechat;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** App PIN lock (PBKDF2 hashed, with lockout after repeated failures). */
final class Lock {
    static final long TIMEOUT = 30_000;
    static boolean unlocked = false;
    static int started = 0;
    static long bgAt = 0;

    private static SharedPreferences sp(Context c) {
        return Crypto.sp(c);
    }

    static boolean hasPin(Context c) {
        return sp(c).getString("pin_hash", null) != null;
    }

    static boolean needs(Context c) {
        return hasPin(c) && (!unlocked || System.currentTimeMillis() - bgAt > TIMEOUT);
    }

    private static byte[] hash(String pin, byte[] salt) throws Exception {
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                .generateSecret(new PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).getEncoded();
    }

    static void setPin(Context c, String pin) throws Exception {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        sp(c).edit().putString("pin_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString("pin_hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
                .putInt("pin_fail", 0).putLong("pin_until", 0).apply();
        unlocked = true;
    }

    static void clear(Context c) {
        sp(c).edit().remove("pin_salt").remove("pin_hash").apply();
    }

    /** Returns 0 = ok, -1 = wrong, >0 = seconds still locked out. */
    static int check(Context c, String pin) {
        SharedPreferences p = sp(c);
        long until = p.getLong("pin_until", 0), now = System.currentTimeMillis();
        if (until > now) return (int) ((until - now) / 1000) + 1;
        try {
            byte[] salt = Base64.decode(p.getString("pin_salt", ""), Base64.NO_WRAP);
            byte[] want = Base64.decode(p.getString("pin_hash", ""), Base64.NO_WRAP);
            if (Arrays.equals(want, hash(pin, salt))) {
                p.edit().putInt("pin_fail", 0).apply();
                unlocked = true;
                return 0;
            }
        } catch (Exception ignored) {
        }
        int f = p.getInt("pin_fail", 0) + 1;
        SharedPreferences.Editor e = p.edit().putInt("pin_fail", f);
        if (f >= 5) e.putLong("pin_until", now + Math.min(3600_000L, 30_000L << Math.min(f - 5, 6)));
        e.apply();
        return -1;
    }
}
