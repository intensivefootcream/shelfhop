package app.shelfhop;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Tiny HTTP helper on top of HttpURLConnection (part of Android itself).
 * Every request goes straight from the device to Amazon/Audible: there is no
 * ShelfHop server in between.
 */
final class Http {
    private static final int MAX_BYTES = 40 * 1024 * 1024;

    static final class Response {
        int code;
        String body;
    }

    private Http() {}

    static Response request(String method, String url, String body, String contentType,
                            Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setRequestMethod(method);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Accept-Charset", "utf-8");
            if (headers != null) {
                for (Map.Entry<String, String> h : headers.entrySet()) {
                    c.setRequestProperty(h.getKey(), h.getValue());
                }
            }
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", contentType);
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(b.length);
                try (OutputStream os = c.getOutputStream()) {
                    os.write(b);
                }
            }
            Response r = new Response();
            r.code = c.getResponseCode();
            InputStream in = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
            r.body = in == null ? "" : new String(readAll(in, MAX_BYTES), StandardCharsets.UTF_8);
            return r;
        } finally {
            c.disconnect();
        }
    }

    static byte[] readAll(InputStream in, int max) throws IOException {
        try (InputStream is = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) throw new IOException("Response too large");
            }
            return out.toByteArray();
        }
    }

    static String form(String... kv) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (sb.length() > 0) sb.append('&');
            sb.append(enc(kv[i])).append('=').append(enc(kv[i + 1]));
        }
        return sb.toString();
    }

    static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    /** A short, readable reason from an error body (Amazon sends JSON or HTML). */
    static String brief(Response r) {
        String b = r.body == null ? "" : r.body.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
        if (b.length() > 160) b = b.substring(0, 160) + "…";
        return "HTTP " + r.code + (b.isEmpty() ? "" : ": " + b);
    }
}
