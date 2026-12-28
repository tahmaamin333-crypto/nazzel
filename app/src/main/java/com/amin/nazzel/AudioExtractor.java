package com.amin.nazzel;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * يستخرج/يحوّل الصوت باستخدام ffmpeg المدمج في التطبيق نفسه (مش ffmpeg بتاع yt-dlp).
 * بيدّي المسار للمكتبة اللي جوه الـAPK (libffmpeg.so) وبيظبط LD_LIBRARY_PATH
 * على مكتبات ffmpeg اللي بتتفك في مجلد التطبيق.
 */
public final class AudioExtractor {

    private static volatile Process current;

    private AudioExtractor() {
    }

    /** يوقف التحويل الجاري (زرار «إيقاف»). */
    public static void cancel() {
        try {
            Process p = current;
            if (p != null) p.destroy();
        } catch (Throwable ignored) {
        }
    }

    /** المسار التنفيذي لـffmpeg، أو null لو مش موجود. */
    public static File ffmpegBinary(Context ctx) {
        try {
            File f = new File(ctx.getApplicationInfo().nativeLibraryDir, "libffmpeg.so");
            if (f.isFile()) return f;
        } catch (Throwable ignored) {
        }
        try {
            File dir = ffmpegDir(ctx);
            if (dir != null) {
                File direct = new File(dir, "ffmpeg");
                if (direct.isFile()) return direct;
                File[] list = dir.listFiles();
                if (list != null) {
                    for (File x : list) {
                        if (x.isFile() && x.getName().toLowerCase().contains("ffmpeg")) return x;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** مجلد ffmpeg اللي المكتبة بتفك فيه الملفات (usr/lib). */
    private static File ffmpegDir(Context ctx) {
        try {
            File base = new File(ctx.getNoBackupFilesDir(), "youtubedl-android");
            File packages = new File(base, "packages");
            File ff = new File(packages, "ffmpeg");
            if (ff.isDirectory()) return ff;
            if (packages.isDirectory()) {
                File[] list = packages.listFiles();
                if (list != null) {
                    for (File x : list) {
                        if (x.isDirectory() && x.getName().toLowerCase().contains("ffmpeg")) return x;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** مجلد مكتبات ffmpeg المشتركة (LD_LIBRARY_PATH). */
    private static String libPath(Context ctx) {
        File dir = ffmpegDir(ctx);
        if (dir != null) {
            File lib = new File(dir, "usr/lib");
            if (lib.isDirectory()) return lib.getAbsolutePath();
            File lib2 = new File(dir, "lib");
            if (lib2.isDirectory()) return lib2.getAbsolutePath();
        }
        return null;
    }

    public static boolean available(Context ctx) {
        return ffmpegBinary(ctx) != null;
    }

    /** بيحوّل لأي صيغة (mp3 / m4a / wav). لو targetExt فاضي: mp3 الأول وبعدها m4a. */
    public static File extractTo(Context ctx, File in, File outDir, String nameBase, String targetExt) {
        if (targetExt != null && !targetExt.isEmpty()) {
            return convert(ctx, in, outDir, nameBase, targetExt);
        }
        File mp3 = convert(ctx, in, outDir, nameBase, "mp3");
        if (mp3 != null) return mp3;
        return convert(ctx, in, outDir, nameBase, "m4a");
    }

    /** توافق مع النداء القديم. */
    public static File extract(Context ctx, File in, File outDir) {
        return extractTo(ctx, in, outDir, null, null);
    }

    public static File extract(Context ctx, File in, File outDir, String nameBase) {
        return extractTo(ctx, in, outDir, nameBase, null);
    }

    private static File convert(Context ctx, File in, File outDir, String nameBase, String ext) {
        File ff = ffmpegBinary(ctx);
        if (ff == null || in == null || !in.isFile() || outDir == null) return null;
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

        File out = new File(outDir, base + "." + ext);
        try {
            if (out.exists()) out.delete();
            List<String> cmd = new ArrayList<>();
            cmd.add(ff.getAbsolutePath());
            cmd.add("-y");
            cmd.add("-i");
            cmd.add(in.getAbsolutePath());
            cmd.add("-vn");
            if ("mp3".equals(ext)) {
                cmd.add("-c:a");
                cmd.add("libmp3lame");
                cmd.add("-q:a");
                cmd.add("2");
            } else if ("wav".equals(ext)) {
                cmd.add("-c:a");
                cmd.add("pcm_s16le");
            } else {
                cmd.add("-c:a");
                cmd.add("aac");
                cmd.add("-b:a");
                cmd.add("192k");
            }
            cmd.add(out.getAbsolutePath());

            ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
            try {
                Map<String, String> env = pb.environment();
                String libs = libPath(ctx);
                if (libs != null) {
                    String old = env.get("LD_LIBRARY_PATH");
                    env.put("LD_LIBRARY_PATH", old == null || old.isEmpty() ? libs : libs + ":" + old);
                }
                env.put("HOME", ctx.getCacheDir().getAbsolutePath());
                env.put("TMPDIR", ctx.getCacheDir().getAbsolutePath());
            } catch (Throwable ignored) {
            }
            Process p = pb.start();
            current = p;
            p.waitFor();
            current = null;
            if (out.isFile() && out.length() > 1024) return out;
            out.delete();
        } catch (Throwable ignored) {
        }
        return null;
    }
}
