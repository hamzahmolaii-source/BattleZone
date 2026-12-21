package ir.hamzah.securechat;

import android.content.Context;
import android.util.Base64;

import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

final class Repo {
    static final String DOMAIN = "@securechat.app";

    interface CB<T> {
        void ok(T v);

        void err(String m);
    }

    static class U {
        String uid, username, name, pub;
    }

    private static final Map<String, U> users = new HashMap<>();
    private static final Set<String> changed = new HashSet<>();
    private static final Map<String, SecretKey> keys = new HashMap<>();

    static FirebaseFirestore db() {
        return FirebaseFirestore.getInstance();
    }

    static FirebaseAuth auth() {
        return FirebaseAuth.getInstance();
    }

    static String me() {
        FirebaseUser u = auth().getCurrentUser();
        return u == null ? null : u.getUid();
    }

    static byte[] aad(String cid) {
        return ("c:" + cid).getBytes(StandardCharsets.UTF_8);
    }

    static String b64(byte[] b) {
        return Base64.encodeToString(b, Base64.NO_WRAP);
    }

    static byte[] unb64(String s) {
        return Base64.decode(s, Base64.NO_WRAP);
    }

    static String msg(Exception e) {
        if (e instanceof FirebaseNetworkException) return "اتصال اینترنت برقرار نیست (VPN را بررسی کنید)";
        if (e instanceof FirebaseAuthUserCollisionException) return "این نام کاربری قبلاً گرفته شده";
        if (e instanceof FirebaseAuthInvalidCredentialsException || e instanceof FirebaseAuthInvalidUserException)
            return "نام کاربری یا رمز عبور اشتباه است";
        String m = e == null ? null : e.getMessage();
        return m == null ? "خطای ناشناخته" : m;
    }

    static void clearAll() {
        users.clear();
        changed.clear();
        keys.clear();
        Crypto.forget();
    }

    static U cached(String uid) {
        return users.get(uid);
    }

    static boolean isChanged(String uid) {
        return changed.contains(uid);
    }

    static void refresh(String uid) {
        users.remove(uid);
        keys.clear();
    }

    static void trust(Context c, String uid) {
        U u = users.get(uid);
        if (u != null) Crypto.sp(c).edit().putString("pin_" + uid, u.pub).apply();
        changed.remove(uid);
        keys.clear();
    }

    static void user(Context c, String uid, CB<U> cb) {
        U u = users.get(uid);
        if (u != null) {
            cb.ok(u);
            return;
        }
        db().collection("users").document(uid).get().addOnSuccessListener(d -> {
            if (!d.exists()) {
                cb.err("کاربر پیدا نشد");
                return;
            }
            U x = new U();
            x.uid = uid;
            x.username = d.getString("username");
            x.name = d.getString("name");
            x.pub = d.getString("pub");
            if (x.pub == null) {
                cb.err("کلید کاربر نامعتبر است");
                return;
            }
            if (!uid.equals(me())) {
                String old = Crypto.sp(c).getString("pin_" + uid, null);
                if (old == null) Crypto.sp(c).edit().putString("pin_" + uid, x.pub).apply();
                else if (!old.equals(x.pub)) changed.add(uid);
            }
            users.put(uid, x);
            cb.ok(x);
        }).addOnFailureListener(e -> cb.err(msg(e)));
    }

    static void userByName(Context c, String name, CB<U> cb) {
        db().collection("usernames").document(name.toLowerCase()).get().addOnSuccessListener(d -> {
            String uid = d.exists() ? d.getString("uid") : null;
            if (uid == null) cb.err("کاربری با این نام پیدا نشد");
            else user(c, uid, cb);
        }).addOnFailureListener(e -> cb.err(msg(e)));
    }

    static String otherOf(DocumentSnapshot d) {
        List<String> m = (List<String>) d.get("members");
        if (m == null || m.size() < 2) return null;
        return m.get(0).equals(me()) ? m.get(1) : m.get(0);
    }

    static String dmId(String a, String b) {
        return a.compareTo(b) < 0 ? a + "_" + b : b + "_" + a;
    }

    static void dmKey(Context c, String cid, String other, CB<SecretKey> cb) {
        SecretKey k = keys.get(cid);
        if (k != null) {
            cb.ok(k);
            return;
        }
        user(c, other, new CB<U>() {
            public void ok(U u) {
                try {
                    SecretKey kk = Crypto.pairKey(u.pub, "dm:" + cid);
                    keys.put(cid, kk);
                    cb.ok(kk);
                } catch (Exception e) {
                    cb.err("خطا در ساخت کلید");
                }
            }

            public void err(String m) {
                cb.err(m);
            }
        });
    }

    @SuppressWarnings("unchecked")
    static void chatKey(Context c, DocumentSnapshot d, CB<SecretKey> cb) {
        String cid = d.getId();
        SecretKey k = keys.get(cid);
        if (k != null) {
            cb.ok(k);
            return;
        }
        if ("dm".equals(d.getString("type"))) {
            String other = otherOf(d);
            if (other == null) cb.err("چت نامعتبر");
            else dmKey(c, cid, other, cb);
            return;
        }
        Map<String, Object> ks = (Map<String, Object>) d.get("keys");
        Object w = ks == null ? null : ks.get(me());
        String admin = d.getString("admin");
        if (!(w instanceof String) || admin == null) {
            cb.err("کلید گروه برای شما موجود نیست");
            return;
        }
        user(c, admin, new CB<U>() {
            public void ok(U a) {
                try {
                    byte[] gk = Crypto.open(Crypto.pairKey(a.pub, "wrap:" + cid), aad(cid), unb64((String) w));
                    SecretKey kk = new SecretKeySpec(gk, "AES");
                    keys.put(cid, kk);
                    cb.ok(kk);
                } catch (Exception e) {
                    cb.err("کلید گروه قابل خواندن نیست");
                }
            }

            public void err(String m) {
                cb.err(m);
            }
        });
    }
}
