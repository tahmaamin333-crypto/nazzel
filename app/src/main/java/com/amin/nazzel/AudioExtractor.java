package com.amin.nazzel;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * يستخرج الصوت من أي فيديو (أو ملف صوت) باستخدام ffmpeg المدمج في التطبيق.
 * بيجرّب MP3 الأول (لو libmp3lame موجود)، ولو فشل بيطلع m4a/AAC.
 */
public final class AudioExtractor {

    private AudioExtractor() {
    }

    /** مسار ffmpeg المدمج، أو null لو مش موجود. */
    public static File ffmpegBinary(Context ctx) {
        try {
            File f = new File(ctx.getApplicationInfo().nativeLibraryDir, "libffmpeg.so");
            if (f.isFile()) return f;
        } catch (Throwable ignored) {
        }
        try {
            File base = ctx.getNoBackupFilesDir();
            File direct = new File(base, "ffmpeg");
            if (direct.isFile()) return direct;
            File[] list = base.listFiles();
            if (list != null) {
                for (File x : list) {
                    if (x.isFile() && x.getName().toLowerCase().contains("ffmpeg")) return x;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static boolean available(Context ctx) {
        return ffmpegBinary(ctx) != null;
    }

    /**
     * يستخرج الصوت من in ويحفظه في outDir. بيرجّع الملف الجديد أو null.
     */
    public static File extract(Context ctx, File in, File outDir) {
        return extract(ctx, in, outDir, null);
    }

    /** نفس الحاجة لكن باسم ظاهر تحدده إنت (من غير امتداد). */
    public static File extract(Context ctx, File in, File outDir, String nameBase) {
        File ff = ffmpegBinary(ctx);
        if (ff == null || in == null || !in.isFile()) return null;
        if (outDir == null) return null;
        if (!outDir.exists()) outDir.mkdirs();

        String base = nameBase;
        if (base == null || base.trim().isEmpty()) {
            base = in.getName();
            int dot = base.lastIndexOf('.');
            if (dot > 0) base = base.substring(0, dot);
        }
        base = base.replaceAll("[\\\\/:*?\"<>|]+", " ").trim();
        if (base.isEmpty()) base = "صوت";
        if (base.length() > 80) base = base.substring(0, 80).trim();

        File mp3 = new File(outDir, base + ".mp3");
        if (run(ff, in, mp3, "libmp3lame")) return mp3;

        File m4a = new File(outDir, base + ".m4a");
        if (run(ff, in, m4a, "aac")) return m4a;

        return null;
    }

    private static boolean run(File ff, File in, File out, String codec) {
        try {
            if (out.exists()) out.delete();
            List<String> cmd = new ArrayList<>();
            cmd.add(ff.getAbsolutePath());
            cmd.add("-y");
            cmd.add("-i");
            cmd.add(in.getAbsolutePath());
            cmd.add("-vn");
            cmd.add("-c:a");
            cmd.add(codec);
            if ("libmp3lame".equals(codec)) {
                cmd.add("-q:a");
                cmd.add("2");
            } else {
                cmd.add("-b:a");
                cmd.add("192k");
            }
            cmd.add(out.getAbsolutePath());
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.waitFor();
            if (out.isFile() && out.length() > 1024) return true;
            out.delete();
        } catch (Throwable ignored) {
        }
        return false;
    }
}
