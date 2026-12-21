package ir.hamzah.securechat;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.SecretKey;

public class MainActivity extends Base {
    static class Row {
        String id, title = "…", preview = "";
        long ts;
        boolean unread, group;
    }

    final ArrayList<Row> rows = new ArrayList<>();
    final Map<String, Row> byId = new HashMap<>();
    ListenerRegistration reg;
    BaseAdapter ad;
    TextView empty;
    String me;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        me = Repo.me();
        if (me == null || !Crypto.load(this, me)) {
            startActivity(new Intent(this, AuthActivity.class));
            finish();
            return;
        }
        getCacheDir();
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xFFFFFFFF);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Ui.BLUE);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 6), 0);
        TextView title = Ui.tv(this, "امن‌چت", 20, 0xFFFFFFFF, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1));
        TextView more = Ui.tv(this, "⋮", 26, 0xFFFFFFFF, true);
        more.setGravity(Gravity.CENTER);
        more.setOnClickListener(v -> menu(v));
        bar.addView(more, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 56)));
        root.addView(bar);

        ListView lv = new ListView(this);
        lv.setDivider(null);
        ad = new BaseAdapter() {
            public int getCount() {
                return rows.size();
            }

            public Object getItem(int i) {
                return rows.get(i);
            }

            public long getItemId(int i) {
                return i;
            }

            public View getView(int i, View cv, ViewGroup p) {
                return rowView(rows.get(i));
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, v, i, id) -> {
            Row r = rows.get(i);
            Intent it = new Intent(this, ChatActivity.class);
            it.putExtra("cid", r.id);
            startActivity(it);
        });
        root.addView(lv, new LinearLayout.LayoutParams(-1, 0, 1));
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));

        empty = Ui.tv(this, "هنوز گفتگویی ندارید.\nبا دکمه‌ی ✎ یک گفتگوی جدید شروع کنید.", 15, Ui.SUB, false);
        empty.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        frame.addView(empty, ep);

        TextView fab = Ui.tv(this, "✎", 24, 0xFFFFFFFF, true);
        fab.setGravity(Gravity.CENTER);
        fab.setBackground(Ui.oval(Ui.BLUE));
        fab.setElevation(Ui.dp(this, 6));
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58), Gravity.BOTTOM | Gravity.END);
        fp.setMargins(0, 0, Ui.dp(this, 18), Ui.dp(this, 18));
        frame.addView(fab, fp);
        fab.setOnClickListener(v -> newChat());
        setContentView(frame);

        reg = Repo.db().collection("chats").whereArrayContains("members", me).addSnapshotListener((qs, e) -> {
            if (e != null || qs == null) {
                if (e != null) Ui.toast(this, Repo.msg(e));
                return;
            }
            Set<String> alive = new LinkedHashSet<>();
            for (DocumentSnapshot d : qs.getDocuments()) {
                alive.add(d.getId());
                Row r = byId.get(d.getId());
                if (r == null) {
                    r = new Row();
                    r.id = d.getId();
                    byId.put(r.id, r);
                    rows.add(r);
                }
                r.group = !"dm".equals(d.getString("type"));
                Timestamp ts = d.getTimestamp("ts", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE);
                r.ts = ts == null ? System.currentTimeMillis() : ts.toDate().getTime();
                long seen = Crypto.sp(this).getLong("seen_" + r.id, 0);
                String ls = d.getString("ls");
                r.unread = ls != null && !ls.equals(me) && r.ts > seen;
                resolve(r, d);
            }
            for (int i = rows.size() - 1; i >= 0; i--)
                if (!alive.contains(rows.get(i).id)) byId.remove(rows.remove(i).id);
            sort();
        });
    }

    void resolve(Row r, DocumentSnapshot d) {
        final String lp = d.getString("lp"), t = d.getString("t");
        Repo.chatKey(this, d, new Repo.CB<SecretKey>() {
            public void ok(SecretKey k) {
                try {
                    if (lp != null)
                        r.preview = new String(Crypto.open(k, Repo.aad(r.id), Repo.unb64(lp)), "UTF-8");
                    else r.preview = "";
                } catch (Exception e) {
                    r.preview = "🔒 پیام رمزشده";
                }
                if (r.group) {
                    try {
                        r.title = new String(Crypto.open(k, Repo.aad(r.id), Repo.unb64(t)), "UTF-8");
                    } catch (Exception e) {
                        r.title = "گروه";
                    }
                    sort();
                } else {
                    Repo.user(MainActivity.this, Repo.otherOf(d), new Repo.CB<Repo.U>() {
                        public void ok(Repo.U u) {
                            r.title = u.name;
                            sort();
                        }

                        public void err(String m) {
                        }
                    });
                }
            }

            public void err(String m) {
                r.preview = "🔒 " + m;
                if (!r.group) {
                    Repo.user(MainActivity.this, Repo.otherOf(d), new Repo.CB<Repo.U>() {
                        public void ok(Repo.U u) {
                            r.title = u.name;
                            sort();
                        }

                        public void err(String mm) {
                        }
                    });
                }
                sort();
            }
        });
    }

    void sort() {
        Collections.sort(rows, (a, b) -> Long.compare(b.ts, a.ts));
        ad.notifyDataSetChanged();
        empty.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
    }

    View rowView(Row r) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        TextView av = Ui.avatar(this, r.title, 52);
        row.addView(av);
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView t = Ui.tv(this, (r.group ? "👥 " : "") + r.title, 16, 0xFF000000, true);
        t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView p = Ui.tv(this, r.preview, 14, Ui.SUB, false);
        p.setSingleLine();
        p.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(t);
        mid.addView(p);
        row.addView(mid, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        right.addView(Ui.tv(this, Ui.stamp(r.ts), 12, r.unread ? Ui.BLUE : Ui.SUB, false));
        if (r.unread) {
            TextView dot = Ui.tv(this, "●", 14, Ui.BLUE, false);
            right.addView(dot);
        }
        row.addView(right);
        return row;
    }

    void menu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, "گروه جدید");
        m.getMenu().add(0, 2, 1, "قفل برنامه (رمز)");
        m.getMenu().add(0, 3, 2, "کد امنیتی من");
        m.getMenu().add(0, 4, 3, "خروج از حساب");
        m.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1:
                    newGroup();
                    break;
                case 2:
                    pinDialog();
                    break;
                case 3:
                    new AlertDialog.Builder(this).setTitle("کد امنیتی من")
                            .setMessage(Crypto.fingerprint(Crypto.myPub()) + "\n\nمی‌توانید این کد را حضوری یا با تماس صوتی با مخاطب مقایسه کنید.")
                            .setPositiveButton("باشه", null).show();
                    break;
                case 4:
                    new AlertDialog.Builder(this).setTitle("خروج از حساب؟")
                            .setMessage("کلیدهای رمزنگاری روی همین گوشی می‌مانند و با ورود دوباره، پیام‌هایتان خوانده می‌شود.")
                            .setPositiveButton("خروج", (d, w) -> {
                                if (reg != null) reg.remove();
                                Repo.auth().signOut();
                                Repo.clearAll();
                                startActivity(new Intent(this, AuthActivity.class));
                                finish();
                            }).setNegativeButton("انصراف", null).show();
                    break;
            }
            return true;
        });
        m.show();
    }

    void pinDialog() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint("رمز عددی (حداقل ۴ رقم)");
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("قفل برنامه").setView(e)
                .setPositiveButton("ذخیره", (d, w) -> {
                    String s = e.getText().toString();
                    if (s.length() < 4) {
                        Ui.toast(this, "حداقل ۴ رقم");
                        return;
                    }
                    try {
                        Lock.setPin(this, s);
                        Ui.toast(this, "قفل فعال شد");
                    } catch (Exception ex) {
                        Ui.toast(this, "خطا");
                    }
                }).setNegativeButton("انصراف", null);
        if (Lock.hasPin(this)) b.setNeutralButton("حذف قفل", (d, w) -> Lock.clear(this));
        b.show();
    }

    void newChat() {
        EditText e = Ui.input(this, "نام کاربری مخاطب", false);
        new AlertDialog.Builder(this).setTitle("پیام جدید").setView(e)
                .setPositiveButton("شروع", (d, w) -> {
                    String u = e.getText().toString().trim().toLowerCase().replace("@", "");
                    Repo.userByName(this, u, new Repo.CB<Repo.U>() {
                        public void ok(Repo.U x) {
                            if (x.uid.equals(me)) {
                                Ui.toast(MainActivity.this, "این خودِ شماست!");
                                return;
                            }
                            Intent it = new Intent(MainActivity.this, ChatActivity.class);
                            it.putExtra("cid", Repo.dmId(me, x.uid));
                            it.putExtra("peer", x.uid);
                            startActivity(it);
                        }

                        public void err(String m) {
                            Ui.toast(MainActivity.this, m);
                        }
                    });
                }).setNegativeButton("انصراف", null).show();
    }

    void newGroup() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        l.setPadding(p, p / 2, p, 0);
        EditText nm = Ui.input(this, "نام گروه", false);
        EditText us = Ui.input(this, "نام‌کاربری اعضا، با کاما جدا کنید", false);
        l.addView(nm);
        l.addView(us);
        new AlertDialog.Builder(this).setTitle("گروه جدید").setView(l)
                .setPositiveButton("ساخت", (d, w) -> {
                    String title = nm.getText().toString().trim();
                    if (title.isEmpty()) {
                        Ui.toast(this, "نام گروه را بنویسید");
                        return;
                    }
                    List<String> names = new ArrayList<>();
                    for (String s : us.getText().toString().split("[,،\\s]+")) {
                        s = s.trim().toLowerCase().replace("@", "");
                        if (!s.isEmpty() && !names.contains(s)) names.add(s);
                    }
                    if (names.isEmpty() || names.size() > 40) {
                        Ui.toast(this, "حداقل یک و حداکثر ۴۰ عضو");
                        return;
                    }
                    collectMembers(title, names, 0, new ArrayList<>());
                }).setNegativeButton("انصراف", null).show();
    }

    void collectMembers(String title, List<String> names, int i, List<Repo.U> got) {
        if (i == names.size()) {
            createGroup(title, got);
            return;
        }
        Repo.userByName(this, names.get(i), new Repo.CB<Repo.U>() {
            public void ok(Repo.U u) {
                if (!u.uid.equals(me)) got.add(u);
                collectMembers(title, names, i + 1, got);
            }

            public void err(String m) {
                Ui.toast(MainActivity.this, names.get(i) + ": " + m);
            }
        });
    }

    void createGroup(String title, List<Repo.U> members) {
        if (members.isEmpty()) {
            Ui.toast(this, "عضوی انتخاب نشده");
            return;
        }
        try {
            String cid = Repo.db().collection("chats").document().getId();
            SecretKey gk = new javax.crypto.spec.SecretKeySpec(Crypto.randomKey(), "AES");
            List<String> uids = new ArrayList<>();
            Map<String, Object> keys = new HashMap<>();
            uids.add(me);
            keys.put(me, Repo.b64(Crypto.seal(Crypto.pairKey(Crypto.myPub(), "wrap:" + cid), Repo.aad(cid), gk.getEncoded())));
            for (Repo.U u : members) {
                uids.add(u.uid);
                keys.put(u.uid, Repo.b64(Crypto.seal(Crypto.pairKey(u.pub, "wrap:" + cid), Repo.aad(cid), gk.getEncoded())));
            }
            Map<String, Object> doc = new HashMap<>();
            doc.put("type", "group");
            doc.put("admin", me);
            doc.put("members", uids);
            doc.put("keys", keys);
            doc.put("t", Repo.b64(Crypto.seal(gk, Repo.aad(cid), title.getBytes("UTF-8"))));
            doc.put("lp", Repo.b64(Crypto.seal(gk, Repo.aad(cid), "گروه ساخته شد".getBytes("UTF-8"))));
            doc.put("ls", me);
            doc.put("ts", FieldValue.serverTimestamp());
            Repo.db().collection("chats").document(cid).set(doc).addOnSuccessListener(x -> {
                Intent it = new Intent(this, ChatActivity.class);
                it.putExtra("cid", cid);
                startActivity(it);
            }).addOnFailureListener(e -> Ui.toast(this, Repo.msg(e)));
        } catch (Exception e) {
            Ui.toast(this, "خطا در ساخت گروه");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ad != null) ad.notifyDataSetChanged();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (reg != null) reg.remove();
    }
}
