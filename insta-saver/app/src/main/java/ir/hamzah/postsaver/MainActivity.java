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
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.MediaController;
import android.widget.VideoView;
import androidx.core.content.FileProvider;
import java.io.FileInputStream;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private EditText input;
    private TextView status, caption;
    private Button go, copy, share, store;
    private LinearLayout previews;
    private final ArrayList<File> files = new ArrayList<>();
    private final ArrayList<Boolean> isVideo = new ArrayList<>();
    private String lastCaption = "";

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private Button button(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setTextSize(16);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(12));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(40), dp(20), dp(24));
        root.setBackgroundColor(Color.parseColor("#101418"));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView title = new TextView(this);
        title.setText("دانلود پست و ریلز");
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("لینک رو بچسبون، یا از اینستاگرام «Share» رو بزن و این برنامه رو انتخاب کن. اول پیش‌نمایش می‌بینی و فقط وقتی «ذخیره در گالری» رو بزنی ذخیره می‌شه.");
        hint.setTextColor(Color.parseColor("#9aa8b6"));
        hint.setTextSize(14);
        hint.setPadding(0, dp(6), 0, dp(14));
        root.addView(hint);

        input = new EditText(this);
        input.setHint("https://www.instagram.com/reel/...");
        input.setHintTextColor(Color.parseColor("#667788"));
        input.setTextColor(Color.WHITE);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(Gravity.START);
        input.setSingleLine(false);
        input.setMinLines(2);
        GradientDrawable ib = new GradientDrawable();
        ib.setColor(Color.parseColor("#1b232c"));
        ib.setCornerRadius(dp(12));
        input.setBackground(ib);
        input.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.addView(input);

        Button paste = button("چسباندن از کلیپ‌بورد", Color.parseColor("#2c3a49"));
        paste.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (t != null) input.setText(t.toString());
            }
        });
        root.addView(paste);

        go = button("دانلود", Color.parseColor("#2f7fd1"));
        go.setOnClickListener(v -> start());
        root.addView(go);

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#cdd6df"));
        status.setTextSize(15);
        status.setPadding(0, dp(14), 0, dp(6));
        status.setTextIsSelectable(true);
        root.addView(status);

        previews = new LinearLayout(this);
        previews.setOrientation(LinearLayout.VERTICAL);
        root.addView(previews);

        store = button("ذخیره در گالری", Color.parseColor("#2f9d5a"));
        store.setVisibility(View.GONE);
        store.setOnClickListener(v -> saveToGallery());
        root.addView(store);

        caption = new TextView(this);
        caption.setTextColor(Color.WHITE);
        caption.setTextSize(15);
        caption.setTextIsSelectable(true);
        caption.setPadding(0, dp(10), 0, dp(6));
        root.addView(caption);

        copy = button("کپی کپشن", Color.parseColor("#2c3a49"));
        copy.setVisibility(View.GONE);
        copy.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("caption", lastCaption));
            Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show();
        });
        root.addView(copy);

        share = button("اشتراک‌گذاری فایل‌ها و کپشن", Color.parseColor("#2c3a49"));
        share.setVisibility(View.GONE);
        share.setOnClickListener(v -> shareAll());
        root.addView(share);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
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

    private void say(String s) { runOnUiThread(() -> status.setText(s)); }

    private void start() {
        final String link = link();
        if (link == null) { status.setText("اول لینک رو بچسبون."); return; }
        go.setEnabled(false);
        copy.setVisibility(View.GONE);
        share.setVisibility(View.GONE);
        store.setVisibility(View.GONE);
        previews.removeAllViews();
        caption.setText("");
        files.clear();
        isVideo.clear();
        say("در حال گرفتن اطلاعات پست...");
        pool.execute(() -> {
            try {
                File dir = new File(getCacheDir(), "posts");
                File[] old = dir.listFiles();
                if (old != null) for (File o : old) o.delete();
                dir.mkdirs();
                StringBuilder log = new StringBuilder();
                Fetcher.Post p = Fetcher.fetch(link, log);
                if (p.missingVideo && p.code != null) {
                    say("در حال پیدا کردن ویدیو با مرورگر داخلی...");
                    String vurl = null;
                    try { vurl = Sniffer.find(MainActivity.this, p.code); } catch (Exception ignored) { }
                    p.log += "webview: " + (vurl == null ? "پیدا نشد" : "ویدیو پیدا شد") + "\n";
                    if (vurl != null) {
                        p.items.clear();
                        p.items.add(new Fetcher.Item(vurl, true));
                        p.missingVideo = false;
                    }
                }
                int n = 0;
                for (Fetcher.Item it : p.items) {
                    n++;
                    say("در حال دانلود " + n + " از " + p.items.size() + "...");
                    File f = new File(dir, "ig_" + p.code + "_" + n + (it.video ? ".mp4" : ".jpg"));
                    try (OutputStream os = new FileOutputStream(f)) { download(it.url, os); }
                    files.add(f);
                    isVideo.add(it.video);
                }
                lastCaption = p.caption;
                runOnUiThread(() -> {
                    status.setText((p.missingVideo ? "⚠️ ویدیوی این پست پیدا نشد؛ فقط عکسش آمد.\nاینستاگرام لینک ویدیو رو نداد. گزارش زیر رو برای من بفرست:\n" + p.log + "\n" : "") + "آماده است: " + files.size() + " فایل" + (p.user.isEmpty() ? "" : " از " + p.user) + "\nهنوز توی گالری ذخیره نشده.");
                    caption.setText(lastCaption.isEmpty() ? "(کپشن پیدا نشد)" : lastCaption);
                    copy.setVisibility(lastCaption.isEmpty() ? View.GONE : View.VISIBLE);
                    share.setVisibility(View.VISIBLE);
                    store.setVisibility(View.VISIBLE);
                    store.setText("ذخیره در گالری");
                    store.setEnabled(true);
                    for (int i = 0; i < files.size(); i++) addPreview(files.get(i), isVideo.get(i));
                    go.setEnabled(true);
                });
            } catch (Exception e) {
                say("خطا: " + e.getMessage());
                runOnUiThread(() -> go.setEnabled(true));
            }
        });
    }

    private void addPreview(File f, boolean video) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, video ? dp(360) : ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        if (video) {
            VideoView vv = new VideoView(this);
            vv.setVideoPath(f.getAbsolutePath());
            MediaController mc = new MediaController(this);
            mc.setAnchorView(vv);
            vv.setMediaController(mc);
            vv.setOnPreparedListener(m -> vv.seekTo(1));
            previews.addView(vv, lp);
        } else {
            ImageView iv = new ImageView(this);
            iv.setAdjustViewBounds(true);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            if (b != null) iv.setImageBitmap(b);
            previews.addView(iv, lp);
        }
    }

    private void saveToGallery() {
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
            return;
        }
        store.setEnabled(false);
        pool.execute(() -> {
            try {
                for (int i = 0; i < files.size(); i++) save(files.get(i), isVideo.get(i));
                runOnUiThread(() -> {
                    store.setText("ذخیره شد ✓");
                    status.setText("توی گالری ذخیره شد (پوشه PostSaver).");
                });
            } catch (Exception e) {
                say("خطا در ذخیره: " + e.getMessage());
                runOnUiThread(() -> store.setEnabled(true));
            }
        });
    }

    private void shareAll() {
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) uris.add(FileProvider.getUriForFile(this, "ir.hamzah.postsaver.files", f));
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("*/*");
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.putExtra(Intent.EXTRA_TEXT, lastCaption);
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
