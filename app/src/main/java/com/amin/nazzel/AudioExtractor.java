package com.amin.nazzel;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * يسحب تراك الصوت من أي فيديو (أو ملف صوت) ويحفظه m4a **من غير إعادة ترميز**،
 * باستخدام MediaExtractor + MediaMuxer اللي جوه أندرويد نفسه (من غير ffmpeg).
 */
public final class AudioExtractor {

    public static final class Result {
        public final File file;
        public final String error;

        Result(File file, String error) {
            this.file = file;
            this.error = error;
        }
    }

    private AudioExtractor() {
    }

    /** مفيش عملية تحويل جارية بنوقفها هنا، بس بنسيب النداء شغال. */
    public static void cancel() {
    }

    public static Result extract(Context ctx, Uri uri, String displayName, File outDir) {
        MediaExtractor ex = null;
        try {
            ex = new MediaExtractor();
            ex.setDataSource(ctx, uri, null);
            return copy(ex, displayName, outDir);
        } catch (Throwable t) {
            return new Result(null, "قراءة الملف فشلت: " + cls(t) + " " + msg(t));
        } finally {
            try {
                if (ex != null) ex.release();
            } catch (Throwable ignored) {
            }
        }
    }

    public static Result extract(Context ctx, File in, String displayName, File outDir) {
        MediaExtractor ex = null;
        try {
            ex = new MediaExtractor();
            ex.setDataSource(in.getAbsolutePath());
            return copy(ex, displayName, outDir);
        } catch (Throwable t) {
            return new Result(null, "قراءة الملف فشلت: " + cls(t) + " " + msg(t));
        } finally {
            try {
                if (ex != null) ex.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Result copy(MediaExtractor ex, String displayName, File outDir) {
        if (outDir == null) return new Result(null, "مجلد الحفظ مش متاح.");
        if (!outDir.exists()) outDir.mkdirs();

        MediaMuxer mux = null;
        File out = null;
        try {
            int track = -1;
            MediaFormat fmt = null;
            int count = ex.getTrackCount();
            for (int i = 0; i < count; i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.containsKey(MediaFormat.KEY_MIME) ? f.getString(MediaFormat.KEY_MIME) : null;
                if (mime != null && mime.startsWith("audio/")) {
                    track = i;
                    fmt = f;
                    break;
                }
            }
            if (track < 0) {
                return new Result(null, "الملف ده مفيهوش تراك صوت (فيديو من غير صوت).");
            }
            ex.selectTrack(track);

            String base = displayName;
            if (base == null || base.trim().isEmpty()) base = "صوت";
            int dot = base.lastIndexOf('.');
            if (dot > 0) base = base.substring(0, dot);
            base = base.replaceAll("[\\\\/:*?\"<>|]+", " ").trim();
            if (base.isEmpty()) base = "صوت";
            if (base.length() > 80) base = base.substring(0, 80).trim();

            out = new File(outDir, base + ".m4a");
            if (out.exists()) out.delete();

            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int dst = mux.addTrack(fmt);
            mux.start();

            ByteBuffer buf = ByteBuffer.allocate(1024 * 1024);
            android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
            while (true) {
                int size = ex.readSampleData(buf, 0);
                if (size < 0) break;
                info.offset = 0;
                info.size = size;
                info.presentationTimeUs = ex.getSampleTime();
                info.flags = ex.getSampleFlags();
                mux.writeSampleData(dst, buf, info);
                ex.advance();
            }
            mux.stop();
            mux.release();
            mux = null;

            if (out.isFile() && out.length() > 1024) return new Result(out, null);
            return new Result(null, "الملف طلع فاضي بعد الاستخراج.");
        } catch (Throwable t) {
            return new Result(null, "فشل استخراج الصوت: " + cls(t) + " " + msg(t));
        } finally {
            try {
                if (mux != null) mux.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String cls(Throwable t) {
        return t == null ? "" : t.getClass().getSimpleName();
    }

    private static String msg(Throwable t) {
        if (t == null) return "";
        String m = t.getMessage();
        return m == null ? "" : m;
    }
}
