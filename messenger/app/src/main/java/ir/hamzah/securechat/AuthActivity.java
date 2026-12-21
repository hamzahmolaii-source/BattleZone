package ir.hamzah.securechat;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.WriteBatch;

import java.util.HashMap;
import java.util.Map;

public class AuthActivity extends Base {
    boolean register = false;
    EditText user, name, pass;
    TextView go, toggle, status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String me = Repo.me();
        if (me != null && Crypto.load(this, me)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(0xFFFFFFFF);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = Ui.dp(this, 28);
        root.setPadding(p, Ui.dp(this, 56), p, p);
        TextView logo = Ui.tv(this, "✈", 44, 0xFFFFFFFF, false);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(Ui.oval(Ui.BLUE));
        root.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 110), Ui.dp(this, 110)));
        TextView t = Ui.tv(this, "امن‌چت", 26, 0xFF000000, true);
        t.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 4));
        root.addView(t);
        TextView s = Ui.tv(this, "پیام‌رسان با رمزنگاری سرتاسری", 14, Ui.SUB, false);
        s.setPadding(0, 0, 0, Ui.dp(this, 24));
        root.addView(s);
        user = Ui.input(this, "نام کاربری (حروف انگلیسی، عدد و _)", false);
        name = Ui.input(this, "نام شما", false);
        name.setVisibility(View.GONE);
        pass = Ui.input(this, "رمز عبور (حداقل ۸ کاراکتر)", true);
        root.addView(user);
        root.addView(name);
        root.addView(pass);
        status = Ui.tv(this, "", 13, 0xFFD32F2F, false);
        status.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        root.addView(status);
        go = Ui.btn(this, "ورود", Ui.BLUE, 0xFFFFFFFF);
        root.addView(go, new LinearLayout.LayoutParams(-1, -2));
        toggle = Ui.tv(this, "حساب ندارید؟ ثبت‌نام", 15, Ui.BLUE, true);
        toggle.setPadding(0, Ui.dp(this, 20), 0, 0);
        root.addView(toggle);
        toggle.setOnClickListener(v -> {
            register = !register;
            name.setVisibility(register ? View.VISIBLE : View.GONE);
            go.setText(register ? "ساخت حساب" : "ورود");
            toggle.setText(register ? "حساب دارید؟ ورود" : "حساب ندارید؟ ثبت‌نام");
            status.setText("");
        });
        go.setOnClickListener(v -> submit());
        sv.addView(root);
        setContentView(sv);
    }

    void busy(boolean on) {
        go.setEnabled(!on);
        go.setAlpha(on ? 0.5f : 1f);
        if (on) status.setText("لطفاً صبر کنید…");
    }

    void fail(String m) {
        busy(false);
        status.setText(m);
    }

    void submit() {
        String u = user.getText().toString().trim().toLowerCase();
        String pw = pass.getText().toString();
        String nm = name.getText().toString().trim();
        if (!u.matches("^[a-z0-9_]{4,24}$")) {
            status.setText("نام کاربری باید ۴ تا ۲۴ حرف انگلیسی کوچک، عدد یا _ باشد");
            return;
        }
        if (pw.length() < 8) {
            status.setText("رمز عبور باید حداقل ۸ کاراکتر باشد");
            return;
        }
        if (register && nm.isEmpty()) {
            status.setText("نام خود را بنویسید");
            return;
        }
        busy(true);
        String email = u + Repo.DOMAIN;
        if (register) {
            Repo.auth().createUserWithEmailAndPassword(email, pw)
                    .addOnSuccessListener(r -> createProfile(r.getUser().getUid(), u, nm))
                    .addOnFailureListener(e -> fail(Repo.msg(e)));
        } else {
            Repo.auth().signInWithEmailAndPassword(email, pw)
                    .addOnSuccessListener(r -> afterLogin(r.getUser().getUid(), u))
                    .addOnFailureListener(e -> fail(Repo.msg(e)));
        }
    }

    void createProfile(String uid, String u, String nm) {
        try {
            Crypto.generate(this, uid);
        } catch (Exception e) {
            fail("ساخت کلید امنیتی ناموفق بود");
            return;
        }
        Map<String, Object> prof = new HashMap<>();
        prof.put("username", u);
        prof.put("name", nm);
        prof.put("pub", Crypto.myPub());
        prof.put("created", FieldValue.serverTimestamp());
        Map<String, Object> un = new HashMap<>();
        un.put("uid", uid);
        WriteBatch wb = Repo.db().batch();
        wb.set(Repo.db().collection("users").document(uid), prof);
        wb.set(Repo.db().collection("usernames").document(u), un);
        wb.commit().addOnSuccessListener(x -> enter())
                .addOnFailureListener(e -> fail("ذخیره‌ی پروفایل ناموفق بود: " + Repo.msg(e)));
    }

    void afterLogin(String uid, String u) {
        Repo.db().collection("users").document(uid).get().addOnSuccessListener(d -> {
            if (!d.exists()) {
                createProfile(uid, u, u);
                return;
            }
            if (Crypto.load(this, uid) && Crypto.myPub().equals(d.getString("pub"))) {
                enter();
                return;
            }
            busy(false);
            status.setText("");
            new AlertDialog.Builder(this)
                    .setTitle("کلیدهای امنیتی این حساب روی این گوشی نیست")
                    .setMessage("پیام‌ها فقط روی گوشی‌ای که حساب را ساخته‌اید خوانده می‌شوند. اگر ادامه دهید، کلید جدید ساخته می‌شود و پیام‌های قدیمی قابل خواندن نخواهند بود، و مخاطبان هشدار «تغییر کلید امنیتی» می‌بینند.")
                    .setPositiveButton("ادامه با کلید جدید", (dd, w) -> {
                        busy(true);
                        try {
                            Crypto.generate(this, uid);
                        } catch (Exception e) {
                            fail("ساخت کلید ناموفق بود");
                            return;
                        }
                        Map<String, Object> up = new HashMap<>();
                        up.put("pub", Crypto.myPub());
                        Repo.db().collection("users").document(uid).update(up)
                                .addOnSuccessListener(x -> enter())
                                .addOnFailureListener(e -> fail(Repo.msg(e)));
                    })
                    .setNegativeButton("انصراف", (dd, w) -> Repo.auth().signOut())
                    .setCancelable(false).show();
        }).addOnFailureListener(e -> fail(Repo.msg(e)));
    }

    void enter() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
