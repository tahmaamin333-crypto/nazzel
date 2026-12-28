package com.amin.nazzel;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/**
 * كلّم الجسر (Apps Script) اللي بيشغّل الـworkflow على جيت هب.
 * الجسر هو اللي شايل التوكن — التطبيق عمره ما يشوفه.
 */
public final class ServerBridge {

    /** بيتحط وقت البناء من إعداد المشروع. */
    public static final String ENDPOINT = BuildConfig.BRIDGE_URL;

    public interface Listener {
        void onLink(String title, String link, long size);

        void onProgress(String status);

        void onFailed(String reason);
    }

    private ServerBridge() {
    }

    public static boolean configured() {
        return ENDPOINT != null && ENDPOINT.startsWith("http");
    }

    public static String start(String url, String fmt) throws Exception {
        String q = ENDPOINT + (ENDPOINT.contains("?") ? "&" : "?")
                + "action=start&format=" + URLEncoder.encode(fmt, "UTF-8")
                + "&url=" + URLEncoder.encode(url, "UTF-8");
        return get(q);
    }

    public static String poll(String runId) throws Exception {
        String q = ENDPOINT + (ENDPOINT.contains("?") ? "&" : "?")
                + "action=poll&run_id=" + URLEncoder.encode(runId, "UTF-8");
        return get(q);
    }

    public static String cancel(String runId) throws Exception {
        String q = ENDPOINT + (ENDPOINT.contains("?") ? "&" : "?")
                + "action=cancel&run_id=" + URLEncoder.encode(runId, "UTF-8");
        return get(q);
    }

    private static String get(String u) throws Exception {
        // كسر الكاش: جوجل بتخزّن ردود /exec مؤقتاً، فكل طلب لازم يبقى مختلف
        String sep = u.contains("?") ? "&" : "?";
        u = u + sep + "t=" + System.currentTimeMillis();
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(20000);
        c.setReadTimeout(40000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "nazzel-android");
        try {
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            StringBuilder sb = new StringBuilder();
            if (is != null) {
                BufferedReader r = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();
            }
            if (code >= 400) throw new Exception("الجسر رجّع " + code + ": " + sb);
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }
}
