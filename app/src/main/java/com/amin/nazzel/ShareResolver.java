package com.amin.nazzel;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * بيفكّ روابط المشاركة المختصرة (زي share.google و goo.gl): بيتابع التحويلات،
 * ولو الصفحة النهائية صفحة بحث جوجل بيسحب منها أول لينك فيديو يوتيوب.
 */
public final class ShareResolver {

    public static final class Result {
        /** الرابط اللي هننزّل منه. */
        public final String url;
        /** اتغيّر عن الرابط اللي المستخدم لصقه؟ */
        public final boolean converted;
        /** رسالة تظهر للمستخدم بدل ما نجرّب ننزّل حاجة مش فيديو. */
        public final String error;

        Result(String url, boolean converted, String error) {
            this.url = url;
            this.converted = converted;
            this.error = error;
        }
    }

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36";

    /** لينك يوتيوب عادي أو مختصر. */
    private static final Pattern YT_PLAIN = Pattern.compile(
            "(?:https?://)?(?:www\\.|m\\.)?(?:youtube\\.com/(?:watch\\?(?:[^\"'<>\\s]*&)?v=|shorts/|embed/)|youtu\\.be/)"
                    + "([A-Za-z0-9_-]{11})",
            Pattern.CASE_INSENSITIVE);

    /** نفس اللينك لكن مشفّر جوه HTML/JSON. */
    private static final Pattern YT_ENCODED = Pattern.compile(
            "(?:youtube\\.com|youtu\\.be)(?:%2F|%252F|/)(?:watch(?:%3F|\\?)[^\"'<>\\s]*?(?:v(?:%3D|=))|shorts(?:%2F|/)|embed(?:%2F|/))"
                    + "([A-Za-z0-9_-]{11})",
            Pattern.CASE_INSENSITIVE);

    private ShareResolver() {
    }

    /** رابط مختصر بتاع جوجل؟ */
    public static boolean isGoogleShort(String url) {
        String h = host(url);
        if (h == null) return false;
        return h.equals("share.google") || h.equals("goo.gl") || h.equals("g.co")
                || h.endsWith(".share.google") || h.endsWith(".goo.gl");
    }

    /** رابط يوتيوب؟ (السيرفر بيرفضه، فالتنزيل لازم من شبكة الموبايل) */
    public static boolean isYouTube(String url) {
        String h = host(url);
        if (h == null) return false;
        return h.equals("youtu.be") || h.endsWith(".youtu.be")
                || h.equals("youtube.com") || h.endsWith(".youtube.com")
                || h.endsWith("youtube-nocookie.com");
    }

    /** أول معرّف فيديو يوتيوب في نص (لينك أو صفحة). */
    public static String youTubeId(String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = YT_PLAIN.matcher(text);
        while (m.find()) {
            String id = m.group(1);
            if (id != null && id.length() == 11) return id;
        }
        Matcher e = YT_ENCODED.matcher(text);
        while (e.find()) {
            String id = e.group(1);
            if (id != null && id.length() == 11) return id;
        }
        return null;
    }

    /**
     * يفكّ الرابط لو كان مختصر جوجل. لو مش مختصر جوجل بيرجّع نفس الرابط من غير تحويل.
     */
    public static Result resolve(String url) {
        if (url == null || !isGoogleShort(url)) return new Result(url, false, null);

        String finalUrl = url;
        String html = null;
        try {
            for (int i = 0; i < 8; i++) {
                HttpURLConnection c = (HttpURLConnection) new URL(finalUrl).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(20000);
                c.setRequestProperty("User-Agent", UA);
                c.setRequestProperty("Accept-Language", "ar,en;q=0.8");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    c.disconnect();
                    if (loc == null || loc.isEmpty()) break;
                    finalUrl = new URL(new URL(finalUrl), loc).toString();
                    continue;
                }
                html = read(c, code);
                c.disconnect();
                break;
            }
        } catch (Throwable t) {
            // مفيش نت أو الصفحة رفضت: نكمّل بالرابط الأصلي زي الأول
            return new Result(url, false, null);
        }

        String id = youTubeId(finalUrl);
        if (id == null) id = youTubeId(html);
        if (id != null) {
            return new Result("https://www.youtube.com/watch?v=" + id, true, null);
        }

        boolean googlePage = finalUrl.contains("google.") || finalUrl.contains("share.google");
        if (googlePage) {
            return new Result(finalUrl, true, "اللينك ده صفحة بحث مش فيديو، ابعت لينك الفيديو نفسه");
        }
        return new Result(finalUrl, true, null);
    }

    private static String read(HttpURLConnection c, int code) {
        InputStream is = null;
        try {
            is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (is == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
                total += n;
                if (total > 600000) break;
            }
            return new String(bos.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static String host(String url) {
        if (url == null) return null;
        try {
            String h = new URL(url).getHost();
            return h == null ? null : h.toLowerCase();
        } catch (Throwable t) {
            return null;
        }
    }
}
