package com.amin.nazzel;

import android.Manifest;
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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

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
    private ProgressBar pb;
    private TextView tvStatus;
    private TextView tvResult;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;
    private volatile String lastLine = "";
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

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        root.setBackgroundColor(BG);

        TextView title = label("نزل أي فيديو أو صوت من هنا", 23, TEXT, true);
        root.addView(title, lp(-1, -2, 0, 0, 0, 6));

        TextView sub = label("الصق رابط الفيديو أو الأغنية، اختار الصيغة، واضغط نزّل.", 14, MUTED, false);
        root.addView(sub, lp(-1, -2, 0, 0, 0, 18));

        etUrl = new EditText(this);
        etUrl.setHint("https://...");
        etUrl.setHintTextColor(0xFF6B7C93);
        etUrl.setTextColor(TEXT);
        etUrl.setTextSize(14);
        etUrl.setSingleLine(true);
        etUrl.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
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

    private LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    private void setStatus(String s, int color) {
        tvStatus.setTextColor(color);
        tvStatus.setText(s);
    }

    private void initEngine() {
        setStatus("بجهّز المحرك... أول مرة بتاخد شوية ثواني", MUTED);
        btnGo.setEnabled(false);
        new Thread(() -> {
            try {
                YoutubeDL.getInstance().init(getApplicationContext());
                String v = "";
                try {
                    v = YoutubeDL.getInstance().versionName(getApplicationContext());
                } catch (Throwable ignored) {
                }
                final String ver = v == null ? "" : v;
                ui.post(() -> {
                    setStatus(ver.isEmpty() ? "المحرك جاهز" : "المحرك جاهز (yt-dlp " + ver + ")", OK);
                    btnGo.setEnabled(true);
                });
                updateEngine(false);
            } catch (Throwable t) {
                final String msg = describe(t);
                ui.post(() -> setStatus("المحرك مشتغلش: " + msg, ERR));
            }
        }).start();
    }

    private void updateEngine(boolean manual) {
        if (manual) ui.post(() -> setStatus("بحدّث المحرك...", MUTED));
        new Thread(() -> {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(getApplicationContext(), YoutubeDL.UpdateChannel._STABLE);
                String v = "";
                try {
                    v = YoutubeDL.getInstance().versionName(getApplicationContext());
                } catch (Throwable ignored) {
                }
                final String ver = v == null ? "" : v;
                ui.post(() -> {
                    if (manual) setStatus(ver.isEmpty() ? "المحرك محدّث" : "المحرك محدّث (yt-dlp " + ver + ")", OK);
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
        if (m.length() > 300) m = m.substring(0, 300);
        return m;
    }

    private void startDownload() {
        if (busy) {
            toast("فيه تنزيل شغال دلوقتي");
            return;
        }
        final String url = etUrl.getText().toString().trim();
        if (TextUtils.isEmpty(url)) {
            toast("حط الرابط الأول");
            return;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            toast("الرابط لازم يبدأ بـ http أو https");
            return;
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
        btnGo.setEnabled(false);
        btnOpen.setVisibility(View.GONE);
        tvResult.setVisibility(View.GONE);
        pb.setVisibility(View.VISIBLE);
        pb.setIndeterminate(true);
        pb.setProgress(0);
        setStatus("بدأت التنزيل...", MUTED);

        new Thread(() -> {
            try {
                File dir = new File(getExternalFilesDir(null), "dl");
                if (dir.exists()) {
                    File[] old = dir.listFiles();
                    if (old != null) for (File f : old) f.delete();
                } else {
                    dir.mkdirs();
                }

                YoutubeDLRequest req = new YoutubeDLRequest(url);
                req.addOption("--no-mtime");
                req.addOption("--no-playlist");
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

                YoutubeDL.getInstance().execute(req, processId, progressCallback);

                File out = newestFile(dir);
                if (out == null) {
                    throw new Exception("مفيش ملف نزل — الموقع يمكن بيرفض التنزيل");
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
                final String site = hostOf(url);
                final String line = lastLine;
                ui.post(() -> {
                    tvResult.setVisibility(View.VISIBLE);
                    tvResult.setTextColor(ERR);
                    String body = "فشل التنزيل من " + site + "\n" + msg;
                    if (!line.isEmpty() && !msg.contains(line)) body += "\n" + line;
                    tvResult.setText(body);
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

    private String hostOf(String url) {
        try {
            return Uri.parse(url).getHost() == null ? url : Uri.parse(url).getHost();
        } catch (Throwable t) {
            return url;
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
