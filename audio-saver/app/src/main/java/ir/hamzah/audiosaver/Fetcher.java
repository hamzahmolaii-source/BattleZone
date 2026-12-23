package ir.hamzah.audiosaver;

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
        boolean placeholder; // a video slide for which we only have its picture
        Item(String url, boolean video) { this.url = url; this.video = video; }
    }

    static final class Post {
        String code = "";
        String user = "";
        String caption = "";
        boolean missingVideo = false;
        String log = "";
        final List<Item> items = new ArrayList<>();
    }

    static String shortcode(String link) {
        Matcher m = Pattern.compile("instagram\\.com/(?:[A-Za-z0-9_.]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)").matcher(link);
        return m.find() ? m.group(1) : null;
    }

    static boolean hasVideo(Post p) {
        if (p == null) return false;
        for (Item i : p.items) if (i.video) return true;
        return false;
    }

    /** True when we still lack a video that the post is supposed to have. */
    static boolean needVideo(Post p, boolean reelLink) {
        if (p == null || p.items.isEmpty()) return true;
        return (reelLink || p.missingVideo) && !hasVideo(p);
    }

    static void merge(Post dst, Post src) {
        if (dst.caption.isEmpty()) dst.caption = src.caption;
        if (dst.user.isEmpty()) dst.user = src.user;
    }

    static Post fetch(String link, StringBuilder log) throws Exception {
        String code = shortcode(link);
        if (code == null) {
            if (link.contains("/stories/")) throw new Exception("استوری پشتیبانی نمی‌شه. فقط پست و ریلز عمومی.");
            throw new Exception("این لینک پست یا ریلز نیست.");
        }
        boolean reel = link.contains("/reel") || link.contains("/tv/");
        Post best = null;
        String[] names = {"graphql", "embed-p", "embed-reel", "page-mobile", "og-bot"};
        for (String name : names) {
            if (best != null && !needVideo(best, reel) && (reel || !name.equals("embed-reel") && !name.equals("page-mobile") && !name.equals("og-bot"))) break;
            Post q = null;
            try {
                switch (name) {
                    case "embed-p": q = fromEmbed("https://www.instagram.com/p/" + code + "/embed/captioned/"); break;
                    case "embed-reel": q = fromEmbed("https://www.instagram.com/reel/" + code + "/embed/captioned/"); break;
                    case "graphql": q = fromGraphql(code); break;
                    case "page-mobile": q = fromPage(link, code, UA_MOBILE); break;
                    default: q = fromOg(link, code); break;
                }
                log.append(name).append(": ").append(q.items.size()).append(" فایل")
                        .append(hasVideo(q) ? " (با ویدیو)" : "").append("\n");
            } catch (Exception e) {
                log.append(name).append(": ").append(e.getMessage()).append("\n");
            }
            if (q == null || q.items.isEmpty()) continue;
            if (best == null) { best = q; continue; }
            // keep whichever has the video; fill missing caption/user from the other
            if ((hasVideo(q) && !hasVideo(best)) || (q.items.size() > best.items.size() && !(hasVideo(best) && !hasVideo(q)))) { merge(q, best); best = q; }
            else merge(best, q);
        }
        if (best != null && !reel && best.items.size() == 1 && !hasVideo(best)) {
            try {
                int before = best.items.size();
                probeSlides(code, best);
                log.append("slides: ").append(best.items.size() - before).append(" عکس بیشتر\n");
            } catch (Exception e) {
                log.append("slides: ").append(e.getMessage()).append("\n");
            }
        }
        if (best == null || best.items.isEmpty()) {
            throw new Exception("نتونستم محتوا رو بگیرم. پست خصوصیه یا اینستاگرام جلوش رو گرفته. VPN روشنه؟\n\n" + log);
        }
        best.code = code;
        best.missingVideo = needVideo(best, reel);
        best.log = log.toString();
        return best;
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
    static Post fromEmbed(String url) throws Exception {
        String html = get(url, UA_MOBILE);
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
            if (p.missingVideo || (!hasVideo(p) && html.contains("video"))) {
                String v = scanVideo(html);
                if (v != null) { p.items.clear(); p.items.add(new Item(v, true)); p.missingVideo = false; }
            }
            return p;
        }
        // last resort: read the visible page
        String sv = scanVideo(html);
        if (sv != null) p.items.add(new Item(sv, true));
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
                if (!d.isEmpty()) { Item pi = new Item(d, false); pi.placeholder = true; p.items.add(pi); }
            }
        } else if (!d.isEmpty()) {
            p.items.add(new Item(d, false));
        }
    }

    static String stem(String u) {
        int q = u.indexOf('?');
        return q < 0 ? u : u.substring(0, q);
    }

    /** The embed page can show slide N of a carousel (?img_index=N); walk through them. */
    static void probeSlides(String code, Post p) throws Exception {
        String first = stem(p.items.get(0).url);
        List<Item> extra = new ArrayList<>();
        for (int i = 2; i <= 20; i++) {
            Post q;
            try {
                q = fromEmbed("https://www.instagram.com/p/" + code + "/embed/captioned/?img_index=" + i);
            } catch (Exception e) {
                break;
            }
            if (q.items.isEmpty()) break;
            Item it = q.items.get(0);
            String st = stem(it.url);
            boolean dup = st.equals(first);
            for (Item x : extra) if (stem(x.url).equals(st)) dup = true;
            if (dup) break;
            extra.add(it);
        }
        p.items.addAll(extra);
    }

    // ---- helpers for raw page text ----
    static String unesc(String s) {
        return s.replace("\\u0026", "&").replace("\\/", "/").replace("&amp;", "&");
    }

    /** Looks for a video file link anywhere in the page text (JSON blobs, ld+json, video tags). */
    static String scanVideo(String html) {
        String[] pats = {
            "\"video_url\"\\s*:\\s*\"(https:[^\"]+)\"",
            "\"video_versions\"\\s*:\\s*\\[\\s*\\{[^\\]]*?\"url\"\\s*:\\s*\"(https:[^\"]+)\"",
            "\"contentUrl\"\\s*:\\s*\"(https:[^\"]+)\"",
            "<video[^>]+src=\"(https:[^\"]+)\"",
            "property=\"og:video(?::secure_url)?\"[^>]*content=\"(https:[^\"]+)\"",
            "content=\"(https:[^\"]+)\"[^>]*property=\"og:video(?::secure_url)?\""
        };
        for (String pt : pats) {
            Matcher m = Pattern.compile(pt, Pattern.DOTALL).matcher(html);
            while (m.find()) {
                String u = unesc(m.group(1));
                if (u.contains(".mp4") || u.contains("video") || u.contains("/v/")) return u;
            }
        }
        return null;
    }

    static String post(String url, String body, String ua) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("User-Agent", ua);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        c.setRequestProperty("X-IG-App-ID", "936619743392459");
        c.setRequestProperty("X-Requested-With", "XMLHttpRequest");
        c.setRequestProperty("Referer", "https://www.instagram.com/");
        c.getOutputStream().write(body.getBytes("UTF-8"));
        int status = c.getResponseCode();
        if (status >= 400) throw new IOException("HTTP " + status);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }

    // ---- Instagram web GraphQL (no login, public posts) ----
    static Post fromGraphql(String code) throws Exception {
        String vars = "{\"shortcode\":\"" + code + "\",\"fetch_tagged_user_count\":null,\"hoisted_comment_id\":null,\"hoisted_reply_id\":null}";
        String body = "variables=" + java.net.URLEncoder.encode(vars, "UTF-8") + "&doc_id=8845758582119845";
        String txt = post("https://www.instagram.com/graphql/query", body, UA_MOBILE);
        JSONObject media = findKey(new JSONObject(txt), "xdt_shortcode_media", "shortcode_media");
        if (media == null) throw new Exception("پاسخ بدون پست");
        Post p = new Post();
        fill(p, media);
        return p;
    }

    // ---- the normal post page ----
    static Post fromPage(String link, String code, String ua) throws Exception {
        String kind = link.contains("/reel") ? "reel" : "p";
        String html = get("https://www.instagram.com/" + kind + "/" + code + "/", ua);
        Post p = new Post();
        String v = scanVideo(html);
        if (v != null) p.items.add(new Item(v, true));
        else {
            String im = meta(html, "og:image");
            if (im != null) p.items.add(new Item(im, false));
        }
        return p;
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
