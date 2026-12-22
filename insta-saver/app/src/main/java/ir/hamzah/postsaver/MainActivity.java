package ir.hamzah.postsaver;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Telegram-style chat: paste a link, the "bot" answers with one message per photo/video of the post. */
public class MainActivity extends Activity {
    private static final int BG = 0xFF0E1621, BOT = 0xFF182533, ME = 0xFF2B5278, BAR = 0xFF17212B, BLUE = 0xFF5288C1;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private EditText input;
    private TextView sendBtn;
    private LinearLayout chat;
    private ScrollView sv;

    /** One finished download: the files of a post plus its caption. */
    private static final class Result {
        final ArrayList<File> files = new ArrayList<>();
        final ArrayList<Boolean> video = new ArrayList<>();
        String caption = "";
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable bubbleBg(int color, boolean mine) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        float r = dp(16), s = dp(4);
        g.setCornerRadii(mine ? new float[]{r, r, r, r, s, s, r, r} : new float[]{r, r, r, r, r, r, s, s});
        return g;
    }

    private TextView chip(String text, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(14);
        t.setTypeface(null, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(9), dp(14), dp(9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(18));
        t.setBackground(g);
        return t;
    }

    /** Adds a bubble to the chat and returns its inner column so callers can put things in it. */
    private LinearLayout bubble(boolean mine) {
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(mine ? Gravity.END : Gravity.START);
        row.setPadding(dp(10), dp(3), dp(10), dp(3));
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(bubbleBg(mine ? ME : BOT, mine));
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        int max = (int) (getResources().getDisplayMetrics().widthPixels * 0.82f);
        row.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setMinimumWidth(Math.min(max, dp(120)));
        b.setTag(max);
        chat.addView(row);
        scrollDown();
        return b;
    }

    private TextView text(LinearLayout b, String s, boolean selectable) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        t.setMaxWidth((int) b.getTag());
        if (selectable) t.setTextIsSelectable(true);
        b.addView(t);
        return t;
    }

    private TextView botSay(String s) { return text(bubble(false), s, false); }

    private void scrollDown() { sv.post(() -> sv.fullScroll(View.FOCUS_DOWN)); }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BAR);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        TextView title = new TextView(this);
        title.setText("  دانلود پست و ریلز");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setBackgroundColor(BAR);
        title.setPadding(dp(14), 0, dp(14), 0);
        root.addView(title, new LinearLayout.LayoutParams(-1, dp(56)));

        sv = new ScrollView(this);
        chat = new LinearLayout(this);
        chat.setOrientation(LinearLayout.VERTICAL);
        chat.setPadding(0, dp(8), 0, dp(8));
        sv.addView(chat);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(BAR);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        TextView paste = new TextView(this);
        paste.setText("📋");
        paste.setTextSize(22);
        paste.setGravity(Gravity.CENTER);
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (t != null) input.setText(t.toString());
            }
        });
        bar.addView(paste, new LinearLayout.LayoutParams(dp(44), dp(44)));
        input = new EditText(this);
        input.setHint("لینک پست یا ریلز...");
        input.setHintTextColor(0xFF6D7F8F);
        input.setTextColor(Color.WHITE);
        input.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        input.setMaxLines(3);
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(0xFF0E1621);
        ib.setCornerRadius(dp(22));
        input.setBackground(ib);
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setTextSize(20);
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setBackground(bubbleBg(BLUE, true));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(BLUE);
        sendBtn.setBackground(circle);
        sendBtn.setOnClickListener(v -> start());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(44), dp(44));
        sp.setMarginStart(dp(6));
        bar.addView(sendBtn, sp);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        botSay("سلام! 👋\nلینک پست یا ریلز اینستاگرام رو بفرست. هر عکس و ویدیوی پست رو جدا برات می‌فرستم.\nفقط وقتی «ذخیره» بزنی توی گالری ذخیره می‌شه.");
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handle(i);
    }

    private void handle(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction())) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t != null) {
                input.setText(t);
                start();
            }
        }
    }

    private String link() {
        Matcher m = Pattern.compile("https?://\\S+").matcher(input.getText().toString());
        return m.find() ? m.group() : null;
    }

    private void say(TextView t, String s) { runOnUiThread(() -> t.setText(s)); }

    private void start() {
        final String link = link();
        if (link == null) {
            botSay("اول لینک رو بچسبون.");
            return;
        }
        input.setText("");
        text(bubble(true), link, false).setTextDirection(View.TEXT_DIRECTION_LTR);
        final TextView st = botSay("در حال گرفتن اطلاعات پست...");
        sendBtn.setEnabled(false);
        pool.execute(() -> {
            try {
                File root = new File(getCacheDir(), "posts");
                File[] old = root.listFiles();
                if (old != null && old.length > 6) {
                    Arrays.sort(old);
                    for (int i = 0; i < old.length - 6; i++) deleteTree(old[i]);
                }
                File dir = new File(root, String.format("%013d", System.currentTimeMillis()));
                dir.mkdirs();
                StringBuilder log = new StringBuilder();
                Fetcher.Post p = Fetcher.fetch(link, log);
                boolean reel = link.contains("/reel") || link.contains("/tv/");
                if (p.code != null && !reel && (p.missingVideo || !Fetcher.hasVideo(p))) {
                    // look at the post like a browser would; slideshows may hide videos from the quick sources
                    say(st, "در حال بررسی همه‌ی اسلایدها با مرورگر داخلی (ممکنه ۳۰ ثانیه طول بکشه)...");
                    List<Sniffer.Found> fl = new ArrayList<>();
                    try { fl = Sniffer.slides(MainActivity.this, p.code); } catch (Exception ignored) { }
                    List<String> vids = new ArrayList<>();
                    int photos = 0;
                    for (Sniffer.Found x : fl) { if (x.video) vids.add(x.url); else photos++; }
                    int holders = 0;
                    for (Fetcher.Item it : p.items) if (it.placeholder) holders++;
                    p.log += "api: " + p.items.size() + " مورد (" + holders + " ویدیوی بدون فایل)\n"
                            + "webview: " + photos + " عکس، " + vids.size() + " ویدیو\n"
                            + (vids.isEmpty() ? "آدرس‌های دیگر: " + Sniffer.others + "\n" : "");
                    if (!vids.isEmpty()) {
                        if (holders > 0) {
                            int vi = 0;
                            for (int i = 0; i < p.items.size() && vi < vids.size(); i++)
                                if (p.items.get(i).placeholder) p.items.set(i, new Fetcher.Item(vids.get(vi++), true));
                            while (vi < vids.size()) p.items.add(new Fetcher.Item(vids.get(vi++), true));
                        } else {
                            // keep the browser's slide order, but use only photos the api already knows (others are video posters)
                            java.util.Map<String, Fetcher.Item> known = new java.util.LinkedHashMap<>();
                            for (Fetcher.Item it : p.items) known.put(Fetcher.stem(it.url), it);
                            ArrayList<Fetcher.Item> built = new ArrayList<>();
                            java.util.Set<String> used = new java.util.HashSet<>();
                            for (Sniffer.Found x : fl) {
                                if (x.video) built.add(new Fetcher.Item(x.url, true));
                                else {
                                    String k = Fetcher.stem(x.url);
                                    if (known.containsKey(k) && used.add(k)) built.add(known.get(k));
                                }
                            }
                            for (java.util.Map.Entry<String, Fetcher.Item> e : known.entrySet())
                                if (!used.contains(e.getKey())) built.add(e.getValue());
                            p.items.clear();
                            p.items.addAll(built);
                        }
                        boolean left = false;
                        for (Fetcher.Item it : p.items) if (it.placeholder) left = true;
                        p.missingVideo = left;
                    } else if (p.items.size() <= 1 && photos > p.items.size()) {
                        p.items.clear();
                        for (Sniffer.Found x : fl) p.items.add(new Fetcher.Item(x.url, false));
                    }
                }
                if (p.missingVideo && p.code != null && p.items.size() == 1) {
                    say(st, "در حال پیدا کردن ویدیو با مرورگر داخلی...");
                    String vurl = null;
                    try { vurl = Sniffer.find(MainActivity.this, p.code); } catch (Exception ignored) { }
                    p.log += "webview-video: " + (vurl == null ? "پیدا نشد" : "پیدا شد") + "\n";
                    if (vurl != null) {
                        p.items.clear();
                        p.items.add(new Fetcher.Item(vurl, true));
                        p.missingVideo = false;
                    }
                }
                final Result res = new Result();
                res.caption = p.caption;
                int n = 0;
                for (Fetcher.Item it : p.items) {
                    n++;
                    say(st, "در حال دانلود " + n + " از " + p.items.size() + "...");
                    File f = new File(dir, "ig_" + p.code + "_" + n + (it.video ? ".mp4" : ".jpg"));
                    try (OutputStream os = new FileOutputStream(f)) { download(it.url, os); }
                    res.files.add(f);
                    res.video.add(it.video);
                }
                final String report = p.log;
                final boolean warn = p.missingVideo;
                final String user = p.user;
                runOnUiThread(() -> {
                    st.setText((warn ? "⚠️ ویدیوی این پست پیدا نشد، فقط عکسش آمد.\n" : "✅ ")
                            + res.files.size() + " مورد پیدا شد" + (user.isEmpty() ? "" : " از " + user));
                    showResult(res, report);
                    sendBtn.setEnabled(true);
                });
            } catch (Exception e) {
                say(st, "خطا: " + e.getMessage());
                runOnUiThread(() -> sendBtn.setEnabled(true));
            }
        });
    }

    private void deleteTree(File f) {
        File[] c = f.listFiles();
        if (c != null) for (File x : c) deleteTree(x);
        f.delete();
    }

    private void showResult(Result res, String report) {
        int total = res.files.size();
        for (int i = 0; i < total; i++) {
            final File f = res.files.get(i);
            final boolean vid = res.video.get(i);
            LinearLayout b = bubble(false);
            addPreview(b, f, vid);
            if (total > 1) {
                TextView c = text(b, (vid ? "🎬 " : "🖼 ") + (i + 1) + " از " + total, false);
                c.setTextSize(13);
                c.setTextColor(0xFF9FB2C4);
                c.setPadding(0, dp(6), 0, 0);
            }
            LinearLayout actions = new LinearLayout(this);
            actions.setPadding(0, dp(8), 0, 0);
            TextView save = chip("ذخیره", BLUE);
            save.setOnClickListener(v -> saveFiles(Arrays.asList(f), Arrays.asList(vid), save));
            TextView sh = chip("اشتراک", 0xFF2C3A49);
            sh.setOnClickListener(v -> shareFiles(Arrays.asList(f), ""));
            actions.addView(save);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(dp(8));
            actions.addView(sh, lp);
            b.addView(actions);
        }
        if (!res.caption.isEmpty()) {
            LinearLayout b = bubble(false);
            text(b, res.caption, true);
            TextView cp = chip("کپی کپشن", 0xFF2C3A49);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = dp(8);
            cp.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("caption", res.caption));
                Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show();
            });
            b.addView(cp, lp);
        } else {
            botSay("(کپشن پیدا نشد)");
        }
        LinearLayout all = bubble(false);
        TextView saveAll = chip(total > 1 ? "ذخیره‌ی همه (" + total + ")" : "ذخیره در گالری", BLUE);
        saveAll.setOnClickListener(v -> saveFiles(res.files, res.video, saveAll));
        all.addView(saveAll);
        TextView shareAll = chip("اشتراک همه با کپشن", 0xFF2C3A49);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-2, -2);
        lp2.topMargin = dp(8);
        shareAll.setOnClickListener(v -> shareFiles(res.files, res.caption));
        all.addView(shareAll, lp2);
        // technical report, tap to open
        LinearLayout rb = bubble(false);
        TextView head = text(rb, "گزارش فنی ▾", false);
        head.setTextSize(12);
        head.setTextColor(0xFF9FB2C4);
        TextView body = text(rb, report, true);
        body.setTextSize(12);
        body.setTextColor(0xFF9FB2C4);
        body.setVisibility(View.GONE);
        head.setOnClickListener(v -> body.setVisibility(body.getVisibility() == View.GONE ? View.VISIBLE : View.GONE));
    }

    private void addPreview(LinearLayout b, File f, boolean video) {
        int w = Math.min((int) b.getTag(), dp(300));
        if (video) {
            VideoView vv = new VideoView(this);
            vv.setVideoPath(f.getAbsolutePath());
            MediaController mc = new MediaController(this);
            mc.setAnchorView(vv);
            vv.setMediaController(mc);
            vv.setOnPreparedListener(m -> vv.seekTo(1));
            b.addView(vv, new LinearLayout.LayoutParams(w, dp(400)));
        } else {
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            Bitmap bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (bm != null) iv.setImageBitmap(bm);
            b.addView(iv, new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void saveFiles(List<File> fs, List<Boolean> vs, TextView btn) {
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
            Toast.makeText(this, "اجازه رو بده و دوباره «ذخیره» بزن", Toast.LENGTH_LONG).show();
            return;
        }
        btn.setEnabled(false);
        pool.execute(() -> {
            try {
                for (int i = 0; i < fs.size(); i++) save(fs.get(i), vs.get(i));
                runOnUiThread(() -> btn.setText("ذخیره شد ✓ (پوشه PostSaver)"));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btn.setEnabled(true);
                    Toast.makeText(this, "خطا در ذخیره: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void shareFiles(List<File> fs, String caption) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : fs) uris.add(FileProvider.getUriForFile(this, "ir.hamzah.postsaver.files", f));
        Intent i = new Intent(uris.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        i.setType("*/*");
        if (uris.size() > 1) i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        else i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        if (!caption.isEmpty()) i.putExtra(Intent.EXTRA_TEXT, caption);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "ارسال با..."));
    }

    private Uri save(File src, boolean video) throws Exception {
        String name = src.getName();
        String mime = video ? "video/mp4" : "image/jpeg";
        ContentResolver cr = getContentResolver();
        Uri collection = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        String dirName = video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, dirName + "/PostSaver");
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = cr.insert(collection, v);
            if (uri == null) throw new Exception("ذخیره‌سازی ممکن نشد");
            try (OutputStream os = cr.openOutputStream(uri)) { copy(src, os); }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, done, null, null);
            return uri;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(dirName), "PostSaver");
        dir.mkdirs();
        File f = new File(dir, name);
        try (OutputStream os = new FileOutputStream(f)) { copy(src, os); }
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.DATA, f.getAbsolutePath());
        Uri uri = cr.insert(collection, v);
        if (uri == null) throw new Exception("ذخیره‌سازی ممکن نشد");
        return uri;
    }

    private void copy(File src, OutputStream os) throws Exception {
        try (InputStream in = new FileInputStream(src)) {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
        }
    }

    private void download(String url, OutputStream os) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", Fetcher.UA_MOBILE);
        if (c.getResponseCode() >= 400) throw new Exception("دانلود فایل ناموفق بود (HTTP " + c.getResponseCode() + ")");
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
        }
    }
}
