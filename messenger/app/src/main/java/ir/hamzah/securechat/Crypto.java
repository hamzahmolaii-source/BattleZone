package ir.hamzah.securechat;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** All end-to-end crypto. Private keys never leave the device; they are wrapped by the Android Keystore. */
final class Crypto {
    private static final String ALIAS = "sc_wrap";
    private static final SecureRandom RND = new SecureRandom();
    private static KeyPair mine;
    private static String mineUid;

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("sc", Context.MODE_PRIVATE);
    }

    private static SecretKey wrap() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build());
            kg.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }

    static boolean load(Context c, String uid) {
        if (uid.equals(mineUid) && mine != null) return true;
        SharedPreferences p = sp(c);
        String v = p.getString("k_" + uid, null), pubS = p.getString("p_" + uid, null);
        if (v == null || pubS == null) return false;
        try {
            byte[] raw = Base64.decode(v, Base64.NO_WRAP);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, wrap(), new GCMParameterSpec(128, Arrays.copyOfRange(raw, 0, 12)));
            byte[] priv = ci.doFinal(raw, 12, raw.length - 12);
            KeyFactory kf = KeyFactory.getInstance("EC");
            PrivateKey pr = kf.generatePrivate(new PKCS8EncodedKeySpec(priv));
            PublicKey pu = kf.generatePublic(new X509EncodedKeySpec(Base64.decode(pubS, Base64.NO_WRAP)));
            mine = new KeyPair(pu, pr);
            mineUid = uid;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static void generate(Context c, String uid) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair kp = g.generateKeyPair();
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, wrap());
        byte[] ct = ci.doFinal(kp.getPrivate().getEncoded());
        byte[] iv = ci.getIV();
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        sp(c).edit()
                .putString("k_" + uid, Base64.encodeToString(out, Base64.NO_WRAP))
                .putString("p_" + uid, Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP))
                .apply();
        mine = kp;
        mineUid = uid;
    }

    static String myPub() {
        return Base64.encodeToString(mine.getPublic().getEncoded(), Base64.NO_WRAP);
    }

    static void forget() {
        mine = null;
        mineUid = null;
    }

    private static PublicKey pubFrom(String b64) throws Exception {
        return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.decode(b64, Base64.NO_WRAP)));
    }

    private static byte[] hkdf(byte[] ikm, String info) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
        byte[] prk = m.doFinal(ikm);
        m.init(new SecretKeySpec(prk, "HmacSHA256"));
        m.update(info.getBytes(StandardCharsets.UTF_8));
        m.update((byte) 1);
        return m.doFinal();
    }

    /** Shared AES key between me and the owner of theirPub, bound to a context string. */
    static SecretKey pairKey(String theirPub, String info) throws Exception {
        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(mine.getPrivate());
        ka.doPhase(pubFrom(theirPub), true);
        return new SecretKeySpec(hkdf(ka.generateSecret(), info), "AES");
    }

    static byte[] randomKey() {
        byte[] k = new byte[32];
        RND.nextBytes(k);
        return k;
    }

    static byte[] seal(SecretKey k, byte[] aad, byte[] pt) throws Exception {
        byte[] iv = new byte[12];
        RND.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, k, new GCMParameterSpec(128, iv));
        if (aad != null) c.updateAAD(aad);
        byte[] ct = c.doFinal(pt);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(iv, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    static byte[] open(SecretKey k, byte[] aad, byte[] in) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, Arrays.copyOfRange(in, 0, 12)));
        if (aad != null) c.updateAAD(aad);
        return c.doFinal(in, 12, in.length - 12);
    }

    /** Human-comparable fingerprint of one or two public keys. */
    static String fingerprint(String... pubs) {
        try {
            String[] s = pubs.clone();
            Arrays.sort(s);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (String p : s) md.update(p.getBytes(StandardCharsets.UTF_8));
            byte[] h = md.digest();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                sb.append(String.format("%02X", h[i]));
                if (i % 2 == 1 && i < 15) sb.append(i % 8 == 7 ? "\n" : " ");
            }
            return sb.toString();
        } catch (Exception e) {
            return "?";
        }
    }
}
