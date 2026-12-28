package com.amin.nazzel;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import kotlin.Unit;
import kotlin.jvm.functions.Function3;

public class MainActivity extends AppCompatActivity {

    private static final int BG = 0xFF0B1220;
    private static final int CARD = 0xFF16202E;
    private static final int ACCENT = 0xFF2F6FED;
    private static final int TEXT = 0xFFF2F6FC;
    private static final int MUTED = 0xFF9FB0C7;
    private static final int ERR = 0xFFFF6B6B;
    private static final int OK = 0xFF3DDC84;

    private EditText etUrl;
    private Spinner spFormat;
    private Button btnGo;
    private Button btnOpen;
    private Button btnCopy;
    private ProgressBar pb;
    private TextView tvStatus;
    private TextView tvResult;
    private TextView tvEngine;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;
    private volatile boolean engineReady = false;
    private volatile String lastLine = "";
    private String lastError = "";
    private Uri lastUri = null;
    private final String processId = "nazzel";

    private final Function3<Float, Long, String, Unit> progressCallback = (progress, eta, line) -> {
        if (line != null && !line.trim().isEmpty()) {
            lastLine = line.trim();
        }
        final float p = progress == null ? -1f : progress;
        final String shown = lastLine;
        ui.post(() -> {
            if (p >= 0) {
                pb.setIndeterminate(false);
                pb.setProgress((int) p);
            }
            if (!shown.isEmpty()) {
                tvStatus.setText(shown.length() > 220 ? shown.substring(shown.length() - 220) : shown);
            }
        });
        return Unit.INSTANCE;
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        initEngine();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable box(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView label(String text, int sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        root.setBackgroundColor(BG);

        root.addView(label("نزل أي فيديو أو صوت من هنا", 23, TEXT, true), lp(-1, -2, 0, 0, 0, 6));
        root.addView(label("الصق رابط الفيديو أو الأغنية، اختار الصيغة، واضغط نزّل.", 14, MUTED, false), lp(-1, -2, 0, 0, 0, 10));

        tvEngine = label("المحرك: بيتجهّز...", 12, MUTED, false);
        root.addView(tvEngine, lp(-1, -2, 0, 0, 0, 16));

        etUrl = new EditText(this);
        etUrl.setHint("https://...");
        etUrl.setHintTextColor(0xFF6B7C93);
        etUrl.setTextColor(TEXT);
        etUrl.setTextSize(14);
        etUrl.setSingleLine(false);
        etUrl.setMinLines(1);
        etUrl.setMaxLines(5);
        etUrl.setHorizontallyScrolling(false);
        etUrl.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        etUrl.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_VARIATION_URI);
        etUrl.setBackground(box(CARD, 14));
        etUrl.setPadding(dp(14), dp(14), dp(14), dp(14));
        root.addView(etUrl, lp(-1, -2, 0, 0, 0, 14));

        spFormat = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"MP3 — صوت", "WAV — صوت بجودة عالية", "MP4 — فيديو"});
        spFormat.setAdapter(ad);
        spFormat.setBackground(box(CARD, 14));
        spFormat.setPadding(dp(10), dp(6), dp(10), dp(6));
        root.addView(spFormat, lp(-1, dp(56), 0, 0, 0, 14));

        btnGo = new Button(this);
        btnGo.setText("نزّل");
        btnGo.setTextSize(16);
        btnGo.setTextColor(Color.WHITE);
        btnGo.setTypeface(Typeface.DEFAULT_BOLD);
        btnGo.setBackground(box(ACCENT, 14));
        btnGo.setEnabled(false);
        btnGo.setOnClickListener(v -> startDownload());
        root.addView(btnGo, lp(-1, dp(54), 0, 0, 0, 18));

        pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setVisibility(View.GONE);
        root.addView(pb, lp(-1, dp(10), 0, 0, 0, 10));

        tvStatus = label("", 12, MUTED, false);
        tvStatus.setTextIsSelectable(true);
        root.addView(tvStatus, lp(-1, -2, 0, 0, 0, 10));

        tvResult = label("", 14, TEXT, false);
        tvResult.setTextIsSelectable(true);
        tvResult.setVisibility(View.GONE);
        root.addView(tvResult, lp(-1, -2, 0, 0, 0, 10));

        btnOpen = new Button(this);
        btnOpen.setText("افتح الملف");
        btnOpen.setTextColor(Color.WHITE);
        btnOpen.setBackground(box(0xFF2A3A52, 14));
        btnOpen.setVisibility(View.GONE);
        btnOpen.setOnClickListener(v -> openLast());
        root.addView(btnOpen, lp(-1, dp(50), 0, 0, 0, 8));

        btnCopy = new Button(this);
        btnCopy.setText("انسخ رسالة الخطأ");
        btnCopy.setTextColor(Color.WHITE);
        btnCopy.setBackground(box(0xFF7A2E2E, 14));
        btnCopy.setVisibility(View.GONE);
        btnCopy.setOnClickListener(v -> copyError());
        root.addView(btnCopy, lp(-1, dp(48), 0, 0, 0, 8));

        Button btnUpdate = new Button(this);
        btnUpdate.setText("تحديث المحرك");
        btnUpdate.setTextSize(12);
        btnUpdate.setTextColor(MUTED);
        btnUpdate.setBackground(box(0x00000000, 0));
        btnUpdate.setOnClickListener(v -> updateEngine(true));
        root.addView(btnUpdate, lp(-1, dp(44), 0, 0, 0, 0));

        scroll.addView(root);
        setContentView(scroll);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void setStatus(String s, int color) {
        tvStatus.setTextColor(color);
        tvStatus.setText(s);
    }

    private String version() {
        try {
            String v = YoutubeDL.getInstance().versionName(getApplicationContext());
            return v == null ? "" : v;
        } catch (Throwable t) {
            return "";
        }
    }

    private void showEngine() {
        String v = version();
        if (v.isEmpty()) {
            tvEngine.setText("المحرك: جاهز");
        } else {
            tvEngine.setText(v.toLowerCase().startsWith("yt-dlp") ? "المحرك: " + v : "المحرك: yt-dlp " + v);
        }
    }

    private void initEngine() {
        setStatus("بجهّز المحرك... أول مرة بتاخد شوية ثواني", MUTED);
        btnGo.setEnabled(true);
        engineReady = false;
        new Thread(() -> {
            try {
                YoutubeDL.getInstance().init(getApplicationContext());
                ui.post(() -> {
                    showEngine();
                    setStatus("بحدّث المحرك لأحدث نسخة...", MUTED);
                });
                String updateNote = "المحرك محدّث";
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(getApplicationContext(), YoutubeDL.UpdateChannel._STABLE);
                } catch (Throwable t) {
                    updateNote = "التحديث ماحصلش (" + describe(t) + ") — هينزّل بالمحرك الحالي";
                }
                final String note = updateNote;
                ui.post(() -> {
                    showEngine();
                    setStatus(note, OK);
                    engineReady = true;
                    btnGo.setEnabled(true);
                });
            } catch (Throwable t) {
                final String msg = describe(t);
                ui.post(() -> {
                    tvEngine.setText("المحرك: فشل التجهيز");
                    setStatus("المحرك مشتغلش: " + msg, ERR);
                    engineReady = false;
                    btnGo.setEnabled(true);
                });
            }
        }).start();
    }

    private void updateEngine(boolean manual) {
        if (busy) {
            toast("فيه تنزيل شغال دلوقتي");
            return;
        }
        if (manual) setStatus("بحدّث المحرك...", MUTED);
        new Thread(() -> {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(getApplicationContext(), YoutubeDL.UpdateChannel._STABLE);
                ui.post(() -> {
                    showEngine();
                    if (manual) setStatus("المحرك محدّث", OK);
                    btnGo.setEnabled(true);
                });
            } catch (Throwable t) {
                final String msg = describe(t);
                ui.post(() -> {
                    if (manual) setStatus("التحديث ماقدرش يكمل: " + msg, ERR);
                    btnGo.setEnabled(true);
                });
            }
        }).start();
    }

    private String describe(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.trim().isEmpty()) m = t.toString();
        if (m.length() > 400) m = m.substring(0, 400);
        return m;
    }

    private String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? url : h;
        } catch (Throwable t) {
            return url;
        }
    }

    /** Follows redirects for short links (on.soundcloud.com, bit.ly, fb.watch...) before handing it to the engine. */
    private String resolveFinal(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36");
            c.setRequestMethod("GET");
            c.connect();
            int code = c.getResponseCode();
            String finalUrl = c.getURL().toString();
            if (code >= 200 && finalUrl != null && finalUrl.startsWith("http")) return finalUrl;
            return url;
        } catch (Throwable t) {
            return url;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void startDownload() {
        if (busy) {
            toast("فيه تنزيل شغال دلوقتي");
            return;
        }
        if (!engineReady) {
            toast("المحرك لسه بيجهّز، استنى ثانية وجرب تاني");
            setStatus("المحرك لسه بيجهّز...", MUTED);
            return;
        }
        final String pasted = etUrl.getText().toString().trim();
        if (TextUtils.isEmpty(pasted)) {
            toast("حط الرابط الأول");
            return;
        }
        java.util.List<String> found = UrlExtract.all(pasted);
        if (found.isEmpty()) {
            tvResult.setVisibility(View.VISIBLE);
            tvResult.setTextColor(ERR);
            tvResult.setText("مفيش رابط في الكلام اللي لصقته.\nانسخ الرابط نفسه من زرار المشاركة وارجع الصقه.");
            setStatus("مفيش رابط في النص", ERR);
            return;
        }
        final String rawUrl = found.get(0);
        etUrl.setText(rawUrl);
        if (found.size() > 1) {
            setStatus("لقيت " + found.size() + " روابط، هينزّل الأول: " + rawUrl, MUTED);
        } else if (!rawUrl.equals(pasted)) {
            setStatus("الرابط اللي هينزّله: " + rawUrl, MUTED);
        }
        if (Build.VERSION.SDK_INT < 29
                && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 7);
            return;
        }

        final String fmt;
        int pos = spFormat.getSelectedItemPosition();
        if (pos == 2) fmt = "mp4";
        else if (pos == 1) fmt = "wav";
        else fmt = "mp3";

        busy = true;
        lastUri = null;
        lastLine = "";
        lastError = "";
        btnGo.setEnabled(false);
        btnOpen.setVisibility(View.GONE);
        btnCopy.setVisibility(View.GONE);
        tvResult.setVisibility(View.GONE);
        pb.setVisibility(View.VISIBLE);
        pb.setIndeterminate(true);
        pb.setProgress(0);
        setStatus("بجهّز الرابط...", MUTED);

        new Thread(() -> {
            try {
                String url = resolveFinal(rawUrl);
                if (!url.equals(rawUrl)) {
                    ui.post(() -> setStatus("الرابط المختصر اتحوّل لـ: " + url, MUTED));
                }
                final String finalUrl = url;

                File dir = new File(getExternalFilesDir(null), "dl");
                if (dir.exists()) {
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                } else {
                    dir.mkdirs();
                }

                YoutubeDLRequest req = new YoutubeDLRequest(finalUrl);
                req.addOption("--no-mtime");
                req.addOption("--no-playlist");
                req.addOption("--socket-timeout", "30");
                req.addOption("--retries", "5");
                req.addOption("-o", dir.getAbsolutePath() + "/%(title).80B [%(id)s].%(ext)s");
                if ("mp4".equals(fmt)) {
                    req.addOption("-f", "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b");
                    req.addOption("--merge-output-format", "mp4");
                } else {
                    req.addOption("-f", "bestaudio/best");
                    req.addOption("-x");
                    req.addOption("--audio-format", fmt);
                    req.addOption("--audio-quality", "0");
                }

                ui.post(() -> setStatus("بدأت التنزيل...", MUTED));
                YoutubeDLResponse resp = YoutubeDL.getInstance().execute(req, processId, progressCallback);

                if (resp != null && resp.getExitCode() != 0) {
                    String err = resp.getErr();
                    String tail = tailOf(err, 600);
                    throw new Exception("المحرك رجع خطأ (كود " + resp.getExitCode() + ")"
                            + (tail.isEmpty() ? "" : "\n" + tail));
                }

                File out = newestFile(dir);
                if (out == null) {
                    String err = resp == null ? "" : tailOf(resp.getErr(), 400);
                    throw new Exception("التنزيل خلص من غير ملف" + (err.isEmpty() ? "" : "\n" + err));
                }
                final Uri uri = publish(out, fmt);
                final String name = out.getName();
                final long size = out.length();
                ui.post(() -> {
                    lastUri = uri;
                    tvResult.setVisibility(View.VISIBLE);
                    tvResult.setTextColor(OK);
                    tvResult.setText("خلص: " + name + "\n" + human(size) + " — اتحفظ في مجلد Download/نزل");
                    if (uri != null) btnOpen.setVisibility(View.VISIBLE);
                    setStatus("تم", OK);
                });
            } catch (Throwable t) {
                final String msg = describe(t);
                final String site = hostOf(rawUrl);
                final String line = lastLine;
                ui.post(() -> {
                    lastError = "الموقع: " + site + "\nالرابط: " + rawUrl + "\nالخطأ: " + msg
                            + (line.isEmpty() ? "" : "\nآخر سطر: " + line)
                            + "\nإصدار المحرك: " + version();
                    tvResult.setVisibility(View.VISIBLE);
                    tvResult.setTextColor(ERR);
                    tvResult.setText("فشل التنزيل من " + site + "\n" + msg);
                    btnCopy.setVisibility(View.VISIBLE);
                    setStatus("وقف", ERR);
                });
            } finally {
                busy = false;
                ui.post(() -> {
                    pb.setVisibility(View.GONE);
                    pb.setIndeterminate(false);
                    btnGo.setEnabled(true);
                });
            }
        }).start();
    }

    private String tailOf(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        if (s.isEmpty()) return "";
        if (s.length() > max) s = s.substring(s.length() - max);
        return s;
    }

    private void copyError() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("نزل - خطأ", lastError));
            toast("اتنسخت — الصقها في تيليجرام");
        } catch (Throwable t) {
            toast("مش قادر أنسخ");
        }
    }

    private String human(long b) {
        if (b > 1024 * 1024) return String.format("%.1f MB", b / 1048576.0);
        if (b > 1024) return String.format("%.0f KB", b / 1024.0);
        return b + " B";
    }

    private File newestFile(File dir) {
        File best = null;
        File[] fs = dir.listFiles();
        if (fs == null) return null;
        for (File f : fs) {
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase();
            if (n.endsWith(".part") || n.endsWith(".ytdl") || n.endsWith(".tmp")) continue;
            if (best == null || f.lastModified() > best.lastModified()) best = f;
        }
        return best;
    }

    private Uri publish(File src, String fmt) throws Exception {
        String mime = "audio/mpeg";
        if ("wav".equals(fmt)) mime = "audio/wav";
        if ("mp4".equals(fmt)) mime = "video/mp4";

        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, src.getName());
            cv.put(MediaStore.Downloads.MIME_TYPE, mime);
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/نزل");
            cv.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("مش قادر أوصل لمكان الحفظ في التنزيلات");
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) throw new Exception("مش قادر أكتب الملف في التنزيلات");
            copy(src, os);
            cv.clear();
            cv.put(MediaStore.Downloads.IS_PENDING, 0);
            getContentResolver().update(uri, cv, null, null);
            return uri;
        }

        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File dest = new File(downloads, src.getName());
        OutputStream os = new FileOutputStream(dest);
        copy(src, os);
        final Uri[] holder = new Uri[1];
        try {
            MediaScannerConnection.scanFile(this, new String[]{dest.getAbsolutePath()}, null,
                    (path, uri) -> holder[0] = uri);
        } catch (Throwable ignored) {
        }
        return holder[0];
    }

    private void copy(File src, OutputStream os) throws Exception {
        try (InputStream is = new FileInputStream(src)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
        } finally {
            try {
                os.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void openLast() {
        if (lastUri == null) return;
        try {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
            i.setDataAndType(lastUri, getContentResolver().getType(lastUri));
            i.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Throwable t) {
            toast("مش لاقي تطبيق يفتح الملف ده");
        }
    }
}
