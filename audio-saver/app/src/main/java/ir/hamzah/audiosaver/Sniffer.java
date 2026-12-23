package ir.hamzah.audiosaver;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Loads the reel's embed page in a hidden browser, plays it and catches the real video file address. */
final class Sniffer {
    static boolean isCdn(String u) {
        return u.startsWith("https://") && (u.contains("cdninstagram") || u.contains("fbcdn"));
    }

    static boolean isVideoUrl(String u) {
        if (!isCdn(u)) return false;
        String st = Fetcher.stem(u);
        return st.contains(".mp4") || st.contains("/o1/v/") || st.contains("t50.2886-16") || st.contains("t66.30100-16")
                || st.contains("/v/t16/") || st.contains("/v/t2/") || u.contains("bytestart=");
    }

    static final List<String> others = new ArrayList<>();

    static String clean(String u) {
        return u.replaceAll("[&?]bytestart=\\d+", "").replaceAll("[&?]byteend=\\d+", "");
    }

    static String find(Activity a, String code) throws InterruptedException {
        final CountDownLatch latch = new CountDownLatch(1);
        final String[] res = {null};
        final WebView[] holder = {null};
        final Handler h = new Handler(Looper.getMainLooper());
        a.runOnUiThread(() -> {
            WebView w = new WebView(a);
            holder[0] = w;
            WebSettings s = w.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setUserAgentString(Fetcher.UA_MOBILE);
            ((ViewGroup) a.getWindow().getDecorView()).addView(w, new ViewGroup.LayoutParams(4, 4));
            w.setAlpha(0.01f);
            w.setWebViewClient(new WebViewClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    String u = r.getUrl().toString();
                    if (res[0] == null && isVideoUrl(u)) {
                        res[0] = clean(u);
                        latch.countDown();
                    }
                    return null;
                }

                @Override
                public void onPageFinished(WebView v, String url) {
                    poll(v, h, res, latch, 0);
                }
            });
            w.loadUrl("https://www.instagram.com/reel/" + code + "/embed/");
        });
        latch.await(25, TimeUnit.SECONDS);
        a.runOnUiThread(() -> {
            WebView w = holder[0];
            if (w != null) {
                w.stopLoading();
                ((ViewGroup) a.getWindow().getDecorView()).removeView(w);
                w.destroy();
            }
        });
        return res[0];
    }

    private static void poll(WebView v, Handler h, String[] res, CountDownLatch latch, int n) {
        if (res[0] != null || n > 18) return;
        String js = "(function(){try{var b=document.querySelector('[class*=PlayButton],[class*=playButton],[aria-label*=Play]');"
                + "if(b)b.click();var x=document.querySelector('video');if(!x)return '';x.muted=true;x.play();"
                + "return x.currentSrc||x.src||'';}catch(e){return '';}})()";
        v.evaluateJavascript(js, val -> {
            if (val != null && res[0] == null) {
                String u = val.replace("\"", "").replace("\\u0026", "&").replace("\\/", "/");
                if (u.startsWith("https://") && !u.startsWith("blob:")) {
                    res[0] = clean(u);
                    latch.countDown();
                }
            }
        });
        h.postDelayed(() -> poll(v, h, res, latch, n + 1), 1200);
    }

    // ---------- photos of a multi-photo post ----------
    static boolean isPostPhoto(String u) {
        if (!u.startsWith("https://") || !(u.contains("cdninstagram") || u.contains("fbcdn"))) return false;
        String st = Fetcher.stem(u);
        if (!st.endsWith(".jpg") && !st.endsWith(".jpeg") && !st.endsWith(".webp")) return false;
        if (!st.contains("-15/")) return false; // posts; profile pictures use another path
        return !(u.contains("s150x150") || u.contains("s240x240") || u.contains("s320x320") || u.contains("p100x100"));
    }

    static int sizeOf(String u) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[sp](\\d+)x\\d+").matcher(u);
        return m.find() ? Integer.parseInt(m.group(1)) : 100000;
    }

    static final class Found {
        String url;
        boolean video;
        int tick;
    }

    static void collect(Map<String, Found> found, String u, int tick) {
        boolean vid = isVideoUrl(u);
        if (!vid && !isPostPhoto(u)) {
            if (isCdn(u) && others.size() < 10) {
                String t = Fetcher.stem(u);
                int sl = t.indexOf('/', 10);
                t = sl > 0 ? t.substring(sl) : t;
                if (t.length() > 70) t = t.substring(0, 70);
                if (!others.contains(t)) others.add(t);
            }
            return;
        }
        if (vid) u = clean(u);
        String st = Fetcher.stem(u);
        Found old = found.get(st);
        if (old == null) {
            Found f = new Found();
            f.url = u;
            f.video = vid;
            f.tick = tick;
            found.put(st, f);
        } else if (!vid && sizeOf(u) > sizeOf(old.url)) {
            old.url = u;
        }
    }

    /** Opens the post in a hidden browser, taps "next" through the carousel and returns every photo address it saw. */
    static List<Found> slides(Activity a, String code) throws InterruptedException {
        final CountDownLatch latch = new CountDownLatch(1);
        final Map<String, Found> found = new LinkedHashMap<>();
        final int[] tick = {0};
        synchronized (others) { others.clear(); }
        final WebView[] holder = {null};
        final Handler h = new Handler(Looper.getMainLooper());
        a.runOnUiThread(() -> {
            WebView w = new WebView(a);
            holder[0] = w;
            WebSettings s = w.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setUserAgentString(Fetcher.UA_MOBILE);
            ((ViewGroup) a.getWindow().getDecorView()).addView(w, new ViewGroup.LayoutParams(400, 600));
            w.setAlpha(0.01f);
            w.setWebViewClient(new WebViewClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    synchronized (found) { collect(found, r.getUrl().toString(), tick[0]); }
                    return null;
                }

                @Override
                public void onPageFinished(WebView v, String url) {
                    slidePoll(v, h, found, tick, latch, 0, 0, -1);
                }
            });
            w.loadUrl("https://www.instagram.com/p/" + code + "/embed/");
        });
        latch.await(40, TimeUnit.SECONDS);
        a.runOnUiThread(() -> {
            WebView w = holder[0];
            if (w != null) {
                w.stopLoading();
                ((ViewGroup) a.getWindow().getDecorView()).removeView(w);
                w.destroy();
            }
        });
        synchronized (found) { return new ArrayList<>(found.values()); }
    }

    private static void slidePoll(WebView v, Handler h, Map<String, Found> found, int[] tick, CountDownLatch latch, int n, int still, int lastCount) {
        tick[0] = n;
        int count;
        synchronized (found) { count = found.size(); }
        still = (count == lastCount) ? still + 1 : 0;
        if (n > 34 || (n >= 12 && still >= 6)) {
            latch.countDown();
            return;
        }
        final int st2 = still;
        String js = "(function(){try{var out=[];document.querySelectorAll('[class*=PlayButton],[class*=playButton],[aria-label*=Play]').forEach(function(x){try{x.click();}catch(e){}});document.querySelectorAll('video').forEach(function(x){x.muted=true;try{x.play();}catch(e){}out.push(x.currentSrc||x.src);});document.querySelectorAll('img').forEach(function(i){out.push(i.currentSrc||i.src);"
                + "if(i.srcset)i.srcset.split(',').forEach(function(p){out.push(p.trim().split(' ')[0]);});});"
                + "var sels=['button[aria-label=\"Next\"]','[aria-label*=\"next\" i]','[aria-label*=\"بعد\"]','[class*=Chevron]','[class*=arrow]','[aria-label*=Next]','[class*=RightChevron]','[class*=rightChevron]','[class*=NextButton]','[class*=nextButton]','[class*=Next]'];"
                + "for(var k=0;k<sels.length;k++){var b=document.querySelector(sels[k]);if(b){b.click();break;}}try{document.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight',keyCode:39,bubbles:true}));}catch(e){}"
                + "return out.join('\\n');}catch(e){return '';}})()";
        v.evaluateJavascript(js, val -> {
            try {
                if (val != null && !val.equals("null")) {
                    Object o = new JSONTokener(val).nextValue();
                    if (o instanceof String) {
                        for (String u : ((String) o).split("\\n")) {
                            synchronized (found) { collect(found, u.trim(), n); }
                        }
                    }
                }
            } catch (Exception ignored) { }
        });
        h.postDelayed(() -> slidePoll(v, h, found, tick, latch, n + 1, st2, count), 1300);
    }
}
