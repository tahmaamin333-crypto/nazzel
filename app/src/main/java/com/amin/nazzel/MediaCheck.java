package com.amin.nazzel;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

/**
 * بيتأكد إن الملف اللي اتنزّل فعلاً ملف صوت/فيديو سليم قبل ما نقوله «اتنزّل».
 * لو الملف بلوب مشفّر (زي اللي يوتيوب بيرجّعه للمحرك القديم) الفحص ده بيمسكه.
 */
public final class MediaCheck {

    public static final class Result {
        public final boolean ok;
        public final String reason;

        Result(boolean ok, String reason) {
            this.ok = ok;
            this.reason = reason;
        }
    }

    private MediaCheck() {
    }

    public static Result check(Context ctx, File f, String ext) {
        if (f == null || !f.isFile()) return new Result(false, "الملف مش موجود");
        long len = f.length();
        if (len < 1024) return new Result(false, "حجم الملف صغير جداً (" + len + " بايت)");

        byte[] head = new byte[64];
        int read = 0;
        try (InputStream is = new FileInputStream(f)) {
            int n;
            while (read < head.length) {
                n = is.read(head, read, head.length - read);
                if (n <= 0) break;
                read += n;
            }
        } catch (Throwable t) {
            return new Result(false, "مش قادر أقرا الملف");
        }
        if (read < 12) return new Result(false, "الملف قصير جداً");

        String e = ext == null ? "" : ext.toLowerCase();
        boolean headerOk;
        if (e.equals("mp4") || e.equals("m4a") || e.equals("m4v") || e.equals("mov")) {
            headerOk = ascii(head, 4, 4).equals("ftyp");
        } else if (e.equals("webm") || e.equals("mkv")) {
            headerOk = (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45
                    && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3;
        } else if (e.equals("ogg") || e.equals("opus") || e.equals("oga")) {
            headerOk = ascii(head, 0, 4).equals("OggS");
        } else if (e.equals("mp3")) {
            headerOk = ascii(head, 0, 3).equals("ID3")
                    || ((head[0] & 0xFF) == 0xFF && (head[1] & 0xE0) == 0xE0);
        } else {
            headerOk = true;
        }
        if (!headerOk) {
            return new Result(false, "الملف مش بصيغة صوت معروفة (مفيش هيدر " + e + ")");
        }

        // فحص حقيقي: نفتحه بمحلل النظام
        MediaExtractor ex = null;
        try {
            ex = new MediaExtractor();
            ex.setDataSource(f.getAbsolutePath());
            int tracks = ex.getTrackCount();
            if (tracks <= 0) return new Result(false, "الملف مفتوح لكن مفيهوش أي مسار صوت/فيديو");
            for (int i = 0; i < tracks; i++) {
                MediaFormat mf = ex.getTrackFormat(i);
                String mime = mf.containsKey(MediaFormat.KEY_MIME) ? mf.getString(MediaFormat.KEY_MIME) : null;
                if (mime != null && (mime.startsWith("audio/") || mime.startsWith("video/"))) {
                    return new Result(true, "");
                }
            }
            return new Result(false, "الملف مفتوح لكن مفيهوش صوت");
        } catch (Throwable t) {
            return new Result(false, "النظام مش قادر يفتح الملف (" + t.getClass().getSimpleName() + ")");
        } finally {
            try {
                if (ex != null) ex.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String ascii(byte[] b, int off, int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = off; i < off + len && i < b.length; i++) sb.append((char) (b[i] & 0xFF));
        return sb.toString();
    }
}
