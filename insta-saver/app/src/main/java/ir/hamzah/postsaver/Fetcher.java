package ir.hamzah.postsaver;

import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the photos, videos and caption of a public post or reel from its link. */
final class Fetcher {
    static final String UA_MOBILE = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    static final String UA_BOT = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)";

    static final class Item {
        final String url;
        final boolean video;
        Item(String url, boolean video) { this.url = url; this.video = video; }
    }

    static final class Post {
        String code = "";
        String user = "";
        String caption = "";
        boolean missingVideo = false;
        final List<Item> items = new ArrayList<>();
    }

    static String shortcode(String link) {
        Matcher m = Pattern.compile("instagram\\.com/(?:[A-Za-z0-9_.]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)").matcher(link);
        return m.find() ? m.group(1) : null;
    }

    static Post fetch(String link, StringBuilder log) throws Exception {
        String code = shortcode(link);
        if (code == null) {
            if (link.contains("/stories/")) throw new Exception("استوری پشتیبانی نمی‌شه. فقط پست و ریلز عمومی.");
            throw new Exception("این لینک پست یا ریلز نیست.");
        }
        Post p = null;
        try {
            p = fromEmbed(code);
            log.append("embed: ").append(p.items.size()).append(" فایل\n");
        } catch (Exception e) {
            log.append("embed: ").append(e.getMessage()).append("\n");
        }
        if (p == null || p.items.isEmpty() || p.missingVideo) {
            try {
                Post q = fromOg(link, code);
                log.append("og: ").append(q.items.size()).append(" فایل\n");
                if (!q.items.isEmpty()) {
                    if (p != null) {
                        if (q.caption.isEmpty()) q.caption = p.caption;
                        if (q.user.isEmpty()) q.user = p.user;
                        if (!p.items.isEmpty() && !p.missingVideo) q = p;
                    }
                    p = q;
                }
            } catch (Exception e) {
                log.append("og: ").append(e.getMessage()).append("\n");
            }
        }
        if (p == null || p.items.isEmpty()) {
            throw new Exception("نتونستم محتوا رو بگیرم. پست خصوصیه یا اینستاگرام جلوش رو گرفته. VPN روشنه؟\n\n" + log);
        }
        p.code = code;
        return p;
    }

    static String get(String url, String ua) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml");
        int status = c.getResponseCode();
        if (status >= 400) throw new IOException("HTTP " + status);
        if (c.getURL().toString().contains("/accounts/login")) throw new IOException("نیاز به ورود");
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }

    static String decode(String s) {
        return Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString();
    }

    // ---- embed page ----
    static Post fromEmbed(String code) throws Exception {
        String html = get("https://www.instagram.com/p/" + code + "/embed/captioned/", UA_MOBILE);
        Post p = new Post();
        JSONObject media = null;
        Matcher m = Pattern.compile("\"contextJSON\":\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(html);
        if (m.find()) {
            try {
                String js = (String) new JSONTokener("\"" + m.group(1) + "\"").nextValue();
                media = findKey(new JSONObject(js), "shortcode_media", "xdt_shortcode_media");
            } catch (Exception ignored) { }
        }
        if (media == null) {
            m = Pattern.compile("__additionalDataLoaded\\('extra',(\\{.*?\\})\\);", Pattern.DOTALL).matcher(html);
            if (m.find()) {
                try { media = findKey(new JSONObject(m.group(1)), "shortcode_media", "xdt_shortcode_media"); } catch (Exception ignored) { }
            }
        }
        if (media != null) {
            fill(p, media);
            return p;
        }
        // last resort: read the visible page
        Matcher v = Pattern.compile("<video[^>]+src=\"([^\"]+)\"").matcher(html);
        if (v.find()) p.items.add(new Item(decode(v.group(1)), true));
        else {
            Matcher im = Pattern.compile("EmbeddedMediaImage[^>]*?src=\"([^\"]+)\"").matcher(html);
            if (im.find()) p.items.add(new Item(decode(im.group(1)), false));
        }
        Matcher cap = Pattern.compile("<div class=\"Caption\">(.*?)</div>", Pattern.DOTALL).matcher(html);
        if (cap.find()) p.caption = decode(cap.group(1).replaceAll("(?i)<br\\s*/?>", "\n")).trim();
        return p;
    }

    static JSONObject findKey(Object o, String... keys) {
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            for (String k : keys) {
                JSONObject v = j.optJSONObject(k);
                if (v != null) return v;
            }
            Iterator<String> it = j.keys();
            while (it.hasNext()) {
                JSONObject r = findKey(j.opt(it.next()), keys);
                if (r != null) return r;
            }
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = findKey(a.opt(i), keys);
                if (r != null) return r;
            }
        }
        return null;
    }

    static void fill(Post p, JSONObject m) {
        JSONObject cap = m.optJSONObject("edge_media_to_caption");
        if (cap != null) {
            JSONArray e = cap.optJSONArray("edges");
            if (e != null && e.length() > 0) {
                JSONObject first = e.optJSONObject(0);
                JSONObject n = first == null ? null : first.optJSONObject("node");
                if (n != null) p.caption = n.optString("text", "");
            }
        }
        JSONObject ow = m.optJSONObject("owner");
        if (ow != null) p.user = ow.optString("username", "");
        JSONObject sc = m.optJSONObject("edge_sidecar_to_children");
        JSONArray edges = sc == null ? null : sc.optJSONArray("edges");
        if (edges != null && edges.length() > 0) {
            for (int i = 0; i < edges.length(); i++) {
                JSONObject e = edges.optJSONObject(i);
                JSONObject n = e == null ? null : e.optJSONObject("node");
                if (n != null) addNode(p, n);
            }
        } else {
            addNode(p, m);
        }
    }

    static String best(JSONObject n) {
        String d = n.optString("display_url", "");
        int bw = 0;
        JSONArray r = n.optJSONArray("display_resources");
        if (r != null) {
            for (int i = 0; i < r.length(); i++) {
                JSONObject o = r.optJSONObject(i);
                if (o != null && o.optInt("config_width", 0) > bw && !o.optString("src", "").isEmpty()) {
                    bw = o.optInt("config_width", 0);
                    d = o.optString("src", "");
                }
            }
        }
        return d;
    }

    static void addNode(Post p, JSONObject n) {
        boolean vid = n.optBoolean("is_video", false);
        String v = n.optString("video_url", "");
        String d = best(n);
        if (vid) {
            if (!v.isEmpty()) p.items.add(new Item(v, true));
            else {
                p.missingVideo = true;
                if (!d.isEmpty()) p.items.add(new Item(d, false));
            }
        } else if (!d.isEmpty()) {
            p.items.add(new Item(d, false));
        }
    }

    // ---- link preview tags (what Instagram shows to apps that preview links) ----
    static Post fromOg(String link, String code) throws Exception {
        String kind = link.contains("/reel") ? "reel" : "p";
        String html = get("https://www.instagram.com/" + kind + "/" + code + "/", UA_BOT);
        Post p = new Post();
        String v = meta(html, "og:video");
        if (v == null) v = meta(html, "og:video:secure_url");
        String im = meta(html, "og:image");
        if (v != null) p.items.add(new Item(v, true));
        else if (im != null) p.items.add(new Item(im, false));
        String d = meta(html, "og:description");
        if (d != null) {
            int i = d.indexOf(": \"");
            String cap = d;
            if (i > 0) {
                cap = d.substring(i + 3);
                if (cap.endsWith("\".")) cap = cap.substring(0, cap.length() - 2);
                else if (cap.endsWith("\"")) cap = cap.substring(0, cap.length() - 1);
                Matcher u = Pattern.compile(" - ([A-Za-z0-9_.]+) on ").matcher(d.substring(0, i + 1));
                if (u.find()) p.user = u.group(1);
            }
            p.caption = cap.trim();
        }
        return p;
    }

    static String meta(String html, String prop) {
        String q = Pattern.quote(prop);
        Matcher a = Pattern.compile("<meta[^>]*property=\"" + q + "\"[^>]*content=\"([^\"]*)\"").matcher(html);
        if (a.find()) return decode(a.group(1));
        Matcher b = Pattern.compile("<meta[^>]*content=\"([^\"]*)\"[^>]*property=\"" + q + "\"").matcher(html);
        if (b.find()) return decode(b.group(1));
        return null;
    }
}
