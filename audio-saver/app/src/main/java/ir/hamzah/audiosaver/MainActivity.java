package ir.hamzah.audiosaver;

import android.Manifest;
import android.app.Activity;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Chat-style tool: send a link (YouTube / TikTok / Instagram) or a video file, get its audio back. */
public class MainActivity extends Activity {
    private static final int BG = 0xFF0E1621, BOT = 0xFF182533, ME = 0xFF2B5278, BAR = 0xFF17212B, BLUE = 0xFF5288C1;
    private static final int PICK = 7;

    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private EditText input;
    private TextView sendBtn;
    private LinearLayout chat;
    private ScrollView sv;
    private MediaPlayer player;
    private TextView playingChip;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    private GradientDrawable bg(int color, boolean mine) {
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

    private LinearLayout bubble(boolean mine) {
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(mine ? Gravity.END : Gravity.START);
        row.setPadding(dp(10), dp(3), dp(10), dp(3));
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setBackground(bg(mine ? ME : BOT, mine));
        b.setPadding(dp(12), dp(9), dp(12), dp(9));
        b.setTag((int) (getResources().getDisplayMetrics().widthPixels * 0.82f));
        row.addView(b, new LinearLayout.LayoutParams(-2, -2));
        chat.addView(row);
        down();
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

    private void down() { sv.post(() -> sv.fullScroll(View.FOCUS_DOWN)); }

    private void say(TextView t, String s) { runOnUiThread(() -> t.setText(s)); }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BAR);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        TextView title = new TextView(this);
        title.setText("  آهنگ‌گیر");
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
        bar.addView(paste, new LinearLayout.LayoutParams(dp(42), dp(44)));
        TextView file = new TextView(this);
        file.setText("📁");
        file.setTextSize(22);
        file.setGravity(Gravity.CENTER);
        file.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("*/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"});
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "انتخاب ویدیو"), PICK);
        });
        bar.addView(file, new LinearLayout.LayoutParams(dp(42), dp(44)));
        input = new EditText(this);
        input.setHint("لینک یوتیوب، تیک‌تاک، اینستاگرام...");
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
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(BLUE);
        sendBtn.setBackground(circle);
        sendBtn.setOnClickListener(v -> startLink());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(44), dp(44));
        sp.setMarginStart(dp(6));
        bar.addView(sendBtn, sp);
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);

        botSay("سلام! 🎵\nلینک یوتیوب، تیک‌تاک یا اینستاگرام رو بفرست، یا با 📁 یک ویدیو از گوشی انتخاب کن. صدای کاملش رو برات درمیارم.\nتا «ذخیره» نزنی چیزی توی گوشی ذخیره نمی‌شه.");
        handle(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        handle(i);
    }

    private void handle(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
        if (u != null) {
            fromFile(u);
            return;
        }
        String t = i.getStringExtra(Intent.EXTRA_TEXT);
        if (t != null) {
            input.setText(t);
            startLink();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == PICK && res == RESULT_OK && data != null && data.getData() != null) fromFile(data.getData());
    }

    private File workDir() {
        File d = new File(getCacheDir(), "audio");
        d.mkdirs();
        return d;
    }

    private void cleanOld(File keep) {
        File[] fs = workDir().listFiles();
        if (fs == null) return;
        for (File f : fs) if (!f.equals(keep) && System.currentTimeMillis() - f.lastModified() > 6 * 3600_000L) f.delete();
    }

    private String safe(String s) {
        String t = s.replaceAll("[^\\p{L}\\p{N} _.-]", "_").trim();
        if (t.length() > 60) t = t.substring(0, 60);
        return t.isEmpty() ? "audio" : t;
    }

    private void startLink() {
        Matcher m = Pattern.compile("https?://\\S+").matcher(input.getText().toString());
        if (!m.find()) {
            botSay("اول لینک رو بچسبون.");
            return;
        }
        final String link = m.group();
        input.setText("");
        text(bubble(true), link, false).setTextDirection(View.TEXT_DIRECTION_LTR);
        final TextView st = botSay("در حال بررسی لینک...");
        sendBtn.setEnabled(false);
        pool.execute(() -> {
            StringBuilder log = new StringBuilder();
            try {
                Sources.Src s = Sources.resolve(this, link, log);
                String base = safe(s.title);
                File raw = new File(workDir(), base + "_src." + s.ext);
                Sources.download(s, raw, b -> say(st, "در حال دانلود... " + (b / 1024 / 1024) + " MB"));
                File out;
                if (s.audioOnly) {
                    out = new File(workDir(), base + "." + s.ext);
                    if (!raw.equals(out)) raw.renameTo(out);
                } else {
                    say(st, "در حال جدا کردن صدا...");
                    out = new File(workDir(), base + ".m4a");
                    AudioTools.extract(raw, out);
                    raw.delete();
                }
                cleanOld(out);
                final File fo = out;
                final String name = s.title;
                runOnUiThread(() -> {
                    st.setText("✅ آماده شد");
                    result(fo, name, log.toString());
                    sendBtn.setEnabled(true);
                });
            } catch (Exception e) {
                say(st, "خطا: " + e.getMessage());
                runOnUiThread(() -> {
                    report(log.toString());
                    sendBtn.setEnabled(true);
                });
            }
        });
    }

    private void fromFile(Uri uri) {
        text(bubble(true), "📁 فایل انتخاب‌شده", false);
        final TextView st = botSay("در حال خواندن فایل...");
        sendBtn.setEnabled(false);
        pool.execute(() -> {
            try {
                File raw = new File(workDir(), "picked_" + System.currentTimeMillis() + ".bin");
                try (InputStream in = getContentResolver().openInputStream(uri); OutputStream os = new FileOutputStream(raw)) {
                    byte[] b = new byte[65536];
                    int n;
                    while ((n = in.read(b)) > 0) os.write(b, 0, n);
                }
                say(st, "در حال جدا کردن صدا...");
                File out = new File(workDir(), "audio_" + System.currentTimeMillis() + ".m4a");
                AudioTools.extract(raw, out);
                raw.delete();
                runOnUiThread(() -> {
                    st.setText("✅ آماده شد");
                    result(out, "audio", "");
                    sendBtn.setEnabled(true);
                });
            } catch (Exception e) {
                say(st, "خطا: " + e.getMessage());
                runOnUiThread(() -> sendBtn.setEnabled(true));
            }
        });
    }

    private void result(File f, String title, String log) {
        LinearLayout b = bubble(false);
        text(b, "🎵 " + title, true).setTypeface(null, Typeface.BOLD);
        TextView info = text(b, (f.length() / 1024) + " KB", false);
        info.setTextSize(12);
        info.setTextColor(0xFF9FB2C4);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(8), 0, 0);
        TextView play = chip("▶ پخش", 0xFF2C3A49);
        play.setOnClickListener(v -> toggle(play, f));
        TextView save = chip("ذخیره", BLUE);
        save.setOnClickListener(v -> save(f, title, save));
        TextView share = chip("اشتراک", 0xFF2C3A49);
        share.setOnClickListener(v -> share(f));
        row.addView(play);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(8));
        row.addView(save, lp);
        row.addView(share, lp);
        b.addView(row);
        report(log);
    }

    private void report(String log) {
        if (log.isEmpty()) return;
        LinearLayout rb = bubble(false);
        TextView head = text(rb, "گزارش فنی ▾", false);
        head.setTextSize(12);
        head.setTextColor(0xFF9FB2C4);
        TextView body = text(rb, log, true);
        body.setTextSize(12);
        body.setTextColor(0xFF9FB2C4);
        body.setVisibility(View.GONE);
        head.setOnClickListener(v -> body.setVisibility(body.getVisibility() == View.GONE ? View.VISIBLE : View.GONE));
    }

    private void toggle(TextView chip, File f) {
        try {
            if (player != null && playingChip == chip) {
                player.release();
                player = null;
                chip.setText("▶ پخش");
                return;
            }
            if (player != null) {
                player.release();
                if (playingChip != null) playingChip.setText("▶ پخش");
            }
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            player.setOnCompletionListener(mp -> chip.setText("▶ پخش"));
            player.start();
            playingChip = chip;
            chip.setText("⏸ توقف");
        } catch (Exception e) {
            Toast.makeText(this, "پخش نشد: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void save(File f, String title, TextView btn) {
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 2);
            Toast.makeText(this, "اجازه رو بده و دوباره «ذخیره» بزن", Toast.LENGTH_LONG).show();
            return;
        }
        btn.setEnabled(false);
        pool.execute(() -> {
            try {
                String name = f.getName();
                String mime = name.endsWith(".m4a") ? "audio/mp4" : name.endsWith(".mp3") ? "audio/mpeg" : name.endsWith(".webm") ? "audio/webm" : "audio/*";
                ContentResolver cr = getContentResolver();
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/AudioSaver");
                    v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    Uri uri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                    if (uri == null) throw new Exception("ذخیره‌سازی ممکن نشد");
                    try (OutputStream os = cr.openOutputStream(uri)) { copy(f, os); }
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    cr.update(uri, done, null, null);
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "AudioSaver");
                    dir.mkdirs();
                    File dst = new File(dir, name);
                    try (OutputStream os = new FileOutputStream(dst)) { copy(f, os); }
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                    v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                    v.put(MediaStore.MediaColumns.DATA, dst.getAbsolutePath());
                    cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                }
                runOnUiThread(() -> btn.setText("ذخیره شد ✓ (Music/AudioSaver)"));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btn.setEnabled(true);
                    Toast.makeText(this, "خطا در ذخیره: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void share(File f) {
        Uri u = FileProvider.getUriForFile(this, "ir.hamzah.audiosaver.files", f);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("audio/*");
        i.putExtra(Intent.EXTRA_STREAM, u);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "ارسال با..."));
    }

    private void copy(File src, OutputStream os) throws Exception {
        try (InputStream in = new FileInputStream(src)) {
            byte[] b = new byte[16384];
            int n;
            while ((n = in.read(b)) > 0) os.write(b, 0, n);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (player != null) player.release();
    }
}
