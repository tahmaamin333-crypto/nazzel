package com.amin.nazzel;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;

import androidx.annotation.Nullable;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * تسجيل صوت التشغيل الداخلي (AudioPlaybackCapture) — أندرويد ١٠+.
 * ده تسجيل مش تنزيل: بيسجل اللي بيتشغّل على الجهاز وقت التسجيل بس.
 */
public class CaptureService extends Service {

    public static final String ACTION_START = "com.amin.nazzel.CAPTURE_START";
    public static final String ACTION_STOP = "com.amin.nazzel.CAPTURE_STOP";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_RESULT_DATA = "result_data";
    public static final String EXTRA_NAME = "name";

    private static final String CHANNEL = "nazzel_capture";
    private static final int NOTIF_ID = 77;

    private MediaProjection projection;
    private VirtualDisplay display;
    private AudioRecord record;
    private MediaCodec codec;
    private MediaMuxer muxer;
    private Thread worker;
    private volatile boolean running = false;
    private File outFile;

    public static volatile boolean active = false;

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        if (ACTION_STOP.equals(intent.getAction())) {
            stopCapture();
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(intent.getAction())) {
            int code = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
            Intent data = intent.getParcelableExtra(EXTRA_RESULT_DATA);
            String name = intent.getStringExtra(EXTRA_NAME);
            if (name == null || name.trim().isEmpty()) name = "تسجيل-صوت";
            startForeground(NOTIF_ID, notification("بيسجّل الصوت — ده تسجيل مش تنزيل", name));
            begin(code, data, name);
        }
        return START_NOT_STICKY;
    }

    private Notification notification(String title, String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "تسجيل الصوت", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("إشعار أثناء تسجيل صوت التشغيل");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, CaptureService.class).setAction(ACTION_STOP);
        PendingIntent psi = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return b.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .setContentIntent(pi)
                .addAction(new Notification.Action.Builder(null, "وقّف التسجيل", psi).build())
                .build();
    }

    private void begin(int resultCode, Intent data, String name) {
        if (Build.VERSION.SDK_INT < 29 || data == null) {
            finish("التسجيل محتاج أندرويد ١٠ أو أحدث");
            return;
        }
        try {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(resultCode, data);
            if (projection == null) {
                finish("مفيش تصريح تسجيل");
                return;
            }
            // display صغير لازم لتشغيل الـprojection
            display = projection.createVirtualDisplay("nazzel-capture", 16, 16, 160,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, null);

            outFile = new File(getExternalFilesDir(null), "cap_" + System.currentTimeMillis() + ".m4a");
            running = true;
            active = true;

            worker = new Thread(() -> recordLoop(name));
            worker.start();
        } catch (Throwable t) {
            finish("التسجيل ماقدرش يبدأ: " + t);
        }
    }

    private void recordLoop(String name) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        try {
            int rate = 44100;
            int chMask = AudioFormat.CHANNEL_IN_STEREO;
            int chCount = 2;

            AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build();

            AudioFormat af = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(chMask)
                    .build();

            int minBuf = AudioRecord.getMinBufferSize(rate, chMask, AudioFormat.ENCODING_PCM_16BIT);
            int bufSize = Math.max(minBuf * 2, 16384);

            record = new AudioRecord.Builder()
                    .setAudioFormat(af)
                    .setBufferSizeInBytes(bufSize)
                    .setAudioPlaybackCaptureConfig(cfg)
                    .build();

            MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, chCount);
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            fmt.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
            fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();

            muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int track = -1;
            boolean muxStarted = false;
            long pts = 0;
            int bytesPerFrame = 2 * chCount;

            record.startRecording();
            byte[] buf = new byte[bufSize];

            while (running) {
                int n = record.read(buf, 0, buf.length);
                if (n <= 0) continue;
                pts += (n / bytesPerFrame) * 1000000L / rate;

                int inIdx = codec.dequeueInputBuffer(10000);
                if (inIdx >= 0) {
                    ByteBuffer in = codec.getInputBuffer(inIdx);
                    if (in != null) {
                        in.clear();
                        in.put(buf, 0, n);
                        codec.queueInputBuffer(inIdx, 0, n, pts, 0);
                    }
                }

                int outIdx = codec.dequeueOutputBuffer(info, 0);
                while (outIdx >= 0) {
                    ByteBuffer out = codec.getOutputBuffer(outIdx);
                    if (out != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        out.position(info.offset);
                        out.limit(info.offset + info.size);
                        if (!muxStarted) {
                            track = muxer.addTrack(codec.getOutputFormat());
                            muxer.start();
                            muxStarted = true;
                        }
                        muxer.writeSampleData(track, out, info);
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    outIdx = codec.dequeueOutputBuffer(info, 0);
                }
            }

            if (muxStarted) muxer.stop();
            finishSaved(name);
        } catch (Throwable t) {
            finish("التسجيل وقف بخطأ: " + t);
        } finally {
            releaseAll();
        }
    }

    /** يحوّل m4a لـmp3 لو ffmpeg المدمج متاح؛ لو فشل بيسيب m4a. */
    private File toMp3IfPossible(File m4a) {
        try {
            File ff = new File(getApplicationInfo().nativeLibraryDir, "libffmpeg.so");
            if (!ff.exists()) return m4a;
            File mp3 = new File(m4a.getParentFile(), m4a.getName().replaceAll("\\.m4a$", ".mp3"));
            Process p = new ProcessBuilder(ff.getAbsolutePath(), "-y", "-i", m4a.getAbsolutePath(),
                    "-codec:a", "libmp3lame", "-q:a", "2", mp3.getAbsolutePath())
                    .redirectErrorStream(true).start();
            p.waitFor();
            if (mp3.exists() && mp3.length() > 0) {
                m4a.delete();
                return mp3;
            }
        } catch (Throwable ignored) {
        }
        return m4a;
    }

    private void finishSaved(String name) {
        try {
            outFile = toMp3IfPossible(outFile);
            String fileName = name.replaceAll("[\\\\/:*?\"<>|]+", " ").trim();
            if (fileName.isEmpty()) fileName = "تسجيل-صوت";
            String ext = outFile.getName().toLowerCase().endsWith(".mp3") ? ".mp3" : ".m4a";
            if (!fileName.toLowerCase().endsWith(ext)) fileName = fileName + ext;

            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, fileName.toLowerCase().endsWith(".mp3") ? "audio/mpeg" : "audio/mp4");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/نزل");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    java.io.InputStream is = new java.io.FileInputStream(outFile);
                    java.io.OutputStream os = getContentResolver().openOutputStream(uri);
                    byte[] b = new byte[65536];
                    int n;
                    while ((n = is.read(b)) > 0) os.write(b, 0, n);
                    is.close();
                    os.close();
                    notifyDone("التسجيل اتحفظ في Download/نزل", fileName);
                    outFile.delete();
                }
            } else {
                File dest = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), fileName);
                java.io.InputStream is = new java.io.FileInputStream(outFile);
                java.io.OutputStream os = new java.io.FileOutputStream(dest);
                byte[] b = new byte[65536];
                int n;
                while ((n = is.read(b)) > 0) os.write(b, 0, n);
                is.close();
                os.close();
                outFile.delete();
                notifyDone("التسجيل اتحفظ", fileName);
            }
        } catch (Throwable t) {
            notifyDone("التسجيل خلص بس الحفظ فيه مشكلة", String.valueOf(t));
        }
    }

    private void notifyDone(String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
            nm.notify(NOTIF_ID + 1, b.setContentTitle(title).setContentText(text)
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now).setAutoCancel(true).build());
        } catch (Throwable ignored) {
        }
    }

    private void finish(String msg) {
        running = false;
        active = false;
        notifyDone("التسجيل", msg);
        stopForegroundCompat();
        stopSelf();
    }

    private void stopCapture() {
        running = false;
    }

    private void releaseAll() {
        active = false;
        try {
            if (record != null) {
                record.stop();
                record.release();
                record = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (codec != null) {
                codec.stop();
                codec.release();
                codec = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (muxer != null) {
                muxer.release();
                muxer = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (display != null) {
                display.release();
                display = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (projection != null) {
                projection.stop();
                projection = null;
            }
        } catch (Throwable ignored) {
        }
        stopForegroundCompat();
        stopSelf();
    }

    private void stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
            else stopForeground(true);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        releaseAll();
        super.onDestroy();
    }
}
