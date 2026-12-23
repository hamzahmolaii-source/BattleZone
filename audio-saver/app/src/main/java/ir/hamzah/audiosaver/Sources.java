package ir.hamzah.audiosaver;

import android.app.Activity;

import org.json.JSONObject;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a link (YouTube, TikTok, Instagram, direct file) into a downloadable audio or video address. */
final class Sources {
    static final String UA_WEB = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    static final class Src {
        String title = "";
        String url;
        boolean audioOnly;
        boolean chunked;
        String ext = "mp4";
        final Map<String, String> headers = new HashMap<>();
    }

    interface Progress {
        void on(long bytes);
    }

    static Src resolve(Activity a, String link, StringBuilder log) throws Exception {
        String l = link.toLowerCase();
        if (l.contains("youtube.com") || l.contains("youtu.be")) return youtube(link, log);
        if (l.contains("tiktok.com")) return tiktok(link, log);
        if (l.contains("instagram.com")) return instagram(a, link, log);
        String path = Fetcher.stem(l);
        if (path.matches(".*\\.(mp4|m4a|mp3|webm|aac|mov|mkv)$")) {
            Src s = new Src();
            s.url = link;
            s.title = "audio";
            s.ext = path.substring(path.lastIndexOf('.') + 1);
            s.audioOnly = s.ext.matches("m4a|mp3|aac");
            return s;
        }
        throw new Exception("این لینک پشتیبانی نمی‌شود. یوتیوب، تیک‌تاک، اینستاگرام یا لینک مستقیم فایل بفرست.");
    }

    // ---------------- YouTube ----------------
    private static boolean inited = false;

    static Src youtube(String link, StringBuilder log) throws Exception {
        if (!inited) {
            NewPipe.init(new Dl());
            inited = true;
        }
        StreamInfo info = StreamInfo.getInfo(link);
        AudioStream best = null;
        int bestScore = -1;
        List<AudioStream> list = info.getAudioStreams();
        log.append("youtube: ").append(list.size()).append(" جریان صوتی\n");
        for (AudioStream s : list) {
            if (s.getDeliveryMethod() != DeliveryMethod.PROGRESSIVE_HTTP) continue;
            if (!s.isUrl()) continue;
            int score = Math.max(s.getAverageBitrate(), 0) + (s.getFormat() == MediaFormat.M4A ? 1_000_000 : 0);
            if (score > bestScore) {
                bestScore = score;
                best = s;
            }
        }
        if (best == null) throw new Exception("یوتیوب فایل صوتی مستقیم نداد.");
        Src s = new Src();
        s.title = info.getName() + (info.getUploaderName() == null ? "" : " - " + info.getUploaderName());
        s.url = best.getContent();
        s.audioOnly = true;
        s.chunked = true;
        s.ext = best.getFormat() == MediaFormat.M4A ? "m4a" : (best.getFormat() != null ? best.getFormat().getSuffix() : "m4a");
        log.append("youtube: ").append(s.ext).append(" ").append(best.getAverageBitrate()).append("kbps\n");
        return s;
    }

    // ---------------- TikTok ----------------
    static Src tiktok(String link, StringBuilder log) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA_WEB);
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        int code = c.getResponseCode();
        if (code >= 400) throw new Exception("تیک‌تاک HTTP " + code);
        StringBuilder cookie = new StringBuilder();
        List<String> sc = c.getHeaderFields().get("Set-Cookie");
        if (sc != null) for (String x : sc) {
            if (cookie.length() > 0) cookie.append("; ");
            cookie.append(x.split(";", 2)[0]);
        }
        String html;
        try (InputStream in = c.getInputStream(); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            html = out.toString("UTF-8");
        }
        Matcher m = Pattern.compile("<script id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\"[^>]*>(.*?)</script>", Pattern.DOTALL).matcher(html);
        if (!m.find()) throw new Exception("اطلاعات ویدیوی تیک‌تاک در صفحه نبود");
        JSONObject root = new JSONObject(m.group(1)).getJSONObject("__DEFAULT_SCOPE__");
        JSONObject item = root.getJSONObject("webapp.video-detail").getJSONObject("itemInfo").getJSONObject("itemStruct");
        JSONObject music = item.optJSONObject("music");
        Src s = new Src();
        s.headers.put("User-Agent", UA_WEB);
        s.headers.put("Referer", "https://www.tiktok.com/");
        if (cookie.length() > 0) s.headers.put("Cookie", cookie.toString());
        String author = item.optJSONObject("author") == null ? "" : item.optJSONObject("author").optString("uniqueId", "");
        if (music != null && !music.optString("playUrl", "").isEmpty()) {
            s.url = music.optString("playUrl");
            s.audioOnly = true;
            s.ext = "m4a";
            s.title = music.optString("title", "tiktok") + (music.optString("authorName", "").isEmpty() ? "" : " - " + music.optString("authorName"));
            log.append("tiktok: صدای اصلی (music.playUrl)\n");
        } else {
            JSONObject v = item.getJSONObject("video");
            s.url = v.optString("playAddr", v.optString("downloadAddr", ""));
            if (s.url.isEmpty()) throw new Exception("آدرس ویدیوی تیک‌تاک پیدا نشد");
            s.title = "tiktok " + author;
            log.append("tiktok: ویدیو\n");
        }
        return s;
    }

    // ---------------- Instagram ----------------
    static Src instagram(Activity a, String link, StringBuilder log) throws Exception {
        Fetcher.Post p = Fetcher.fetch(link, log);
        String url = null;
        for (Fetcher.Item it : p.items) if (it.video) { url = it.url; break; }
        if (url == null && p.code != null) {
            log.append("اینستاگرام: ویدیو پیدا نشد، مرورگر داخلی...\n");
            url = Sniffer.find(a, p.code);
        }
        if (url == null) throw new Exception("ویدیوی این پست پیدا نشد (شاید پست فقط عکس دارد).\n" + log);
        Src s = new Src();
        s.url = url;
        s.title = "instagram " + (p.user.isEmpty() ? p.code : p.user);
        s.headers.put("User-Agent", Fetcher.UA_MOBILE);
        return s;
    }

    // ---------------- download ----------------
    static void download(Src s, File out, Progress pr) throws Exception {
        try (OutputStream os = new FileOutputStream(out)) {
            if (!s.chunked) {
                get(s, s.url, os, pr, 0);
                return;
            }
            long done = 0;
            final long step = 3_000_000L;
            while (true) {
                String u = s.url + (s.url.contains("?") ? "&" : "?") + "range=" + done + "-" + (done + step - 1);
                long got = get(s, u, os, pr, done);
                done += got;
                if (got < step) break;
            }
        }
    }

    private static long get(Src s, String url, OutputStream os, Progress pr, long base) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(40000);
        c.setRequestProperty("User-Agent", UA_WEB);
        for (Map.Entry<String, String> h : s.headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        int code = c.getResponseCode();
        if (code == 416) return 0;
        if (code >= 400) throw new Exception("دانلود ناموفق بود (HTTP " + code + ")");
        long n = 0;
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[32768];
            int r;
            while ((r = in.read(b)) > 0) {
                os.write(b, 0, r);
                n += r;
                pr.on(base + n);
            }
        }
        return n;
    }
}
