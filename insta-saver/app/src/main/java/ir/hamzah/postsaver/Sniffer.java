package ir.hamzah.postsaver;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Loads the reel's embed page in a hidden browser, plays it and catches the real video file address. */
final class Sniffer {
    static boolean isVideoUrl(String u) {
        return u.startsWith("https://") && u.contains(".mp4")
                && (u.contains("cdninstagram") || u.contains("fbcdn"));
    }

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
}
