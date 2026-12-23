package ir.hamzah.audiosaver;

import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.downloader.Request;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Network layer for the YouTube extractor. */
final class Dl extends Downloader {
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0";

    @Override
    public Response execute(Request request) throws IOException, ReCaptchaException {
        HttpURLConnection c = (HttpURLConnection) new URL(request.url()).openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(30000);
        c.setRequestMethod(request.httpMethod());
        c.setRequestProperty("User-Agent", UA);
        for (Map.Entry<String, List<String>> h : request.headers().entrySet()) {
            c.setRequestProperty(h.getKey(), "");
            for (String v : h.getValue()) c.addRequestProperty(h.getKey(), v);
        }
        byte[] data = request.dataToSend();
        if (data != null) {
            c.setDoOutput(true);
            c.getOutputStream().write(data);
        }
        int code = c.getResponseCode();
        if (code == 429) throw new ReCaptchaException("captcha", request.url());
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String body = "";
        if (in != null) {
            try (InputStream i = in; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] b = new byte[8192];
                int n;
                while ((n = i.read(b)) > 0) out.write(b, 0, n);
                body = out.toString("UTF-8");
            }
        }
        Map<String, List<String>> hs = new HashMap<>();
        for (Map.Entry<String, List<String>> e : c.getHeaderFields().entrySet())
            if (e.getKey() != null) hs.put(e.getKey(), new ArrayList<>(e.getValue()));
        return new Response(code, c.getResponseMessage(), hs, body, c.getURL().toString());
    }
}
