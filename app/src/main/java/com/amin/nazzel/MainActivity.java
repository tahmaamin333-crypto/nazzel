package com.amin.nazzel;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaScannerConnection;
import android.media.projection.MediaProjectionManager;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    private static final int REQ_PROJECTION = 4242;
    private static final int REQ_STORAGE = 7;
    private static final int REQ_PICK = 5150;

    private EditText etUrl;
    private Spinner spFormat;
    private Button btnGo;
    private Button btnStop;
    private Button btnOpen;
    private Button btnCopy;
    private Button btnRecord;
    private Button btnPick;
    private TextView tvPick;
    private final java.util.ArrayDeque<String> pickLog = new java.util.ArrayDeque<>();
    private ProgressBar pb;
    private TextView tvStatus;
    private TextView tvResult;
    private TextView tvEngine;
    private LinearLayout list;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;
    private volatile boolean engineReady = false;
    private volatile String bundledVersion = "";
    private volatile String lastDiag = "";
    private volatile boolean stopRequested = false;
    private volatile String lastLine = "";
    private String lastError = "";
    private Uri lastUri = null;
    private String phase = "";
    private String serverRunId = "";
    private HttpURLConnection activeHttp = null;
    private final String processId = "nazzel";

    private final Function3<Float, Long, String, Unit> progressCallback = (progress, eta, line) -> {
        if (line != null && !line.trim().isEmpty()) lastLine = line.trim();
        final float p = progress == null ? -1f : progress;
        final String shown = lastLine;
        ui.post(() -> {
            if (p >= 0) {
                pb.setIndeterminate(false);
                pb.setProgress((int) p);
            }
            if (!shown.isEmpty()) {
                tvStatus.setText(shown.length() > 200 ? shown.substring(shown.length() - 200) : shown);
            }
        });
        return Unit.INSTANCE;
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        renderList();
        initEngine();
    }

    // ---------- واجهة ----------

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

    private LinearLayout.LayoutParams lp(int w, int h, int t, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(0, t, 0, b);
        return p;
    }

    private Button button(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackground(box(color, 14));
        return b;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(20), dp(26), dp(20), dp(26));
        root.setBackgroundColor(BG);

        root.addView(label("نزل أي فيديو أو صوت من هنا", 23, TEXT, true), lp(-1, -2, 0, 6));
        root.addView(label("الصق الرابط أو نص المشاركة، اختار الصيغة، واضغط نزّل.", 14, MUTED, false), lp(-1, -2, 0, 8));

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
        etUrl.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_VARIATION_URI);
        etUrl.setBackground(box(CARD, 14));
        etUrl.setPadding(dp(14), dp(14), dp(14), dp(14));
        root.addView(etUrl, lp(-1, -2, 0, 14));

        spFormat = new Spinner(this);
        spFormat.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"صوت (m4a)", "فيديو (mp4)"}));
        spFormat.setBackground(box(CARD, 14));
        spFormat.setPadding(dp(10), dp(6), dp(10), dp(6));
        root.addView(spFormat, lp(-1, dp(56), 0, 14));

        btnGo = button("نزّل", ACCENT);
        btnGo.setTextSize(16);
        btnGo.setTypeface(Typeface.DEFAULT_BOLD);
        btnGo.setOnClickListener(v -> startDownload());
        root.addView(btnGo, lp(-1, dp(54), 0, 10));

        btnStop = button("إيقاف", 0xFFB03A3A);
        btnStop.setVisibility(View.GONE);
        btnStop.setOnClickListener(v -> requestStop());
        root.addView(btnStop, lp(-1, dp(48), 0, 14));

        pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setVisibility(View.GONE);
        root.addView(pb, lp(-1, dp(10), 0, 10));

        tvStatus = label("", 12, MUTED, false);
        tvStatus.setTextIsSelectable(true);
        root.addView(tvStatus, lp(-1, -2, 0, 6));

        tvEngine = label("المحرك: بيتجهّز...", 12, MUTED, false);
        root.addView(tvEngine, lp(-1, -2, 0, 8));

        tvResult = label("", 14, TEXT, false);
        tvResult.setTextIsSelectable(true);
        tvResult.setVisibility(View.GONE);
        root.addView(tvResult, lp(-1, -2, 0, 8));

        btnOpen = button("افتح الملف", 0xFF2A3A52);
        btnOpen.setVisibility(View.GONE);
        btnOpen.setOnClickListener(v -> openLast());
        root.addView(btnOpen, lp(-1, dp(48), 0, 8));

        btnCopy = button("انسخ رسالة الخطأ", 0xFF7A2E2E);
        btnCopy.setVisibility(View.GONE);
        btnCopy.setOnClickListener(v -> copyError());
        root.addView(btnCopy, lp(-1, dp(46), 0, 8));

        root.addView(label("", 10, MUTED, false), lp(-1, dp(8), 0, 0));

        btnRecord = button("سجّل الصوت من الموقع", 0xFF4A3A7A);
        btnRecord.setOnClickListener(v -> startRecording());
        root.addView(btnRecord, lp(-1, dp(50), 0, 6));
        root.addView(label("التسجيل بيشتغل بس وهو شغال قدامك، والجودة على قد اللي بيتشغّل — وده تسجيل مش تنزيل.",
                11, MUTED, false), lp(-1, -2, 0, 14));

        btnPick = button("اختار ملف من الموبايل", 0xFF1F5F4A);
        btnPick.setOnClickListener(v -> pickFile());
        root.addView(btnPick, lp(-1, dp(50), 0, 6));
        root.addView(label("اختار فيديو أو صوت من التليفون، والتطبيق يستخرج الصوت ويحفظه في Download/نزل.",
                11, MUTED, false), lp(-1, -2, 0, 4));
        tvPick = label("", 11, MUTED, false);
        tvPick.setTextIsSelectable(true);
        tvPick.setVisibility(View.GONE);
        root.addView(tvPick, lp(-1, -2, 0, 14));

        root.addView(label("اللي اتنزّل", 16, TEXT, true), lp(-1, -2, 0, 8));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list, lp(-1, -2, 0, 12));

        Button btnDiag = button("تشخيص", 0x00000000);
        btnDiag.setTextSize(12);
        btnDiag.setTextColor(MUTED);
        btnDiag.setOnClickListener(v -> showDiagnostics());
        root.addView(btnDiag, lp(-1, dp(44), 0, 0));

        Button btnUpdate = button("تحديث المحرك", 0x00000000);
        btnUpdate.setTextSize(12);
        btnUpdate.setTextColor(MUTED);
        btnUpdate.setOnClickListener(v -> updateEngine(true));
        root.addView(btnUpdate, lp(-1, dp(44), 0, 0));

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

    private void setWorking(boolean working, String phaseName) {
        busy = working;
        phase = working ? phaseName : "";
        btnStop.setVisibility(working ? View.VISIBLE : View.GONE);
        btnGo.setVisibility(working ? View.GONE : View.VISIBLE);
        pb.setVisibility(working ? View.VISIBLE : View.GONE);
        if (working) {
            pb.setIndeterminate(true);
            pb.setProgress(0);
        }
    }

    // ---------- المحرك ----------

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
        if (v.isEmpty()) tvEngine.setText("المحرك: جاهز");
        else tvEngine.setText(v.toLowerCase().startsWith("yt-dlp") ? "المحرك: " + v : "المحرك: yt-dlp " + v);
    }

    /** أحدث نسخة منشورة من yt-dlp على جيت هب، أو null لو مفيش نت. */
    private String latestEngineTag() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest").openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "nazzel-android");
            if (c.getResponseCode() != 200) return null;
            InputStream is = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = is.read(b)) > 0 && bos.size() < 131072) bos.write(b, 0, n);
            is.close();
            String s = bos.toString("UTF-8");
            Matcher m = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(s);
            if (m.find()) return m.group(1).trim();
            return null;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                if (c != null) c.disconnect();
            } catch (Throwable ignored) {
            }
        }
    }

    /** مقارنة نسخ زي 2026.12.12 (رقمية نقطة نقطة). */
    private boolean isOlder(String have, String latest) {
        if (have == null || latest == null) return false;
        int[] a = verParts(have);
        int[] b = verParts(latest);
        if (a.length == 0 || b.length == 0) return false;
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x < y) return true;
            if (x > y) return false;
        }
        return false;
    }

    private int[] verParts(String v) {
        try {
            String t = v.toLowerCase().replace("yt-dlp", "").trim();
            String[] parts = t.split("[^0-9]+");
            List<Integer> out = new java.util.ArrayList<>();
            for (String p : parts) {
                if (!p.isEmpty()) out.add(Integer.parseInt(p));
            }
            int[] r = new int[out.size()];
            for (int i = 0; i < r.length; i++) r[i] = out.get(i);
            return r;
        } catch (Throwable t) {
            return new int[0];
        }
    }

    private void initEngine() {
        setStatus("بجهّز المحرك... أول مرة بتاخد شوية ثواني", MUTED);
        engineReady = false;
        new Thread(() -> {
            try {
                YoutubeDL.getInstance().init(getApplicationContext());
                final String bundled = version();
                bundledVersion = bundled;
                ui.post(() -> {
                    showEngine();
                    setStatus("بتأكد من نسخة المحرك...", MUTED);
                });
                String latest = latestEngineTag();
                if (latest == null) {
                    ui.post(() -> {
                        showEngine();
                        setStatus("مش قادر أتأكد من نسخة المحرك (نت) — هينزّل بالنسخة المدمجة " + bundled, MUTED);
                    });
                    engineReady = true;
                    return;
                }
                if (!isOlder(bundled, latest)) {
                    ui.post(() -> {
                        showEngine();
                        setStatus("المحرك محدّث (" + bundled + ")", OK);
                    });
                    engineReady = true;
                    return;
                }
                ui.post(() -> setStatus("المحرك قديم (" + bundled + ") — بنزّل التحديث لحوالي ٦ ميجا…", MUTED));
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(getApplicationContext(), YoutubeDL.UpdateChannel._STABLE);
                } catch (Throwable t) {
                    final String msg = describe(t);
                    ui.post(() -> {
                        showEngine();
                        setStatus("تحديث المحرك فشل: " + msg + " — مش هينزّل لحد ما التحديث ينجح", ERR);
                    });
                    engineReady = false;
                    return;
                }
                final String after = version();
                ui.post(() -> {
                    showEngine();
                    setStatus("المحرك اتحدّث (" + after + ")", OK);
                });
                engineReady = true;
            } catch (Throwable t) {
                final String msg = describe(t);
                ui.post(() -> {
                    tvEngine.setText("المحرك: فشل التجهيز");
                    setStatus("المحرك مشتغلش: " + msg, ERR);
                });
            }
        }).start();
    }

    private void updateEngine(boolean manual) {
        if (busy) {
            toast("فيه عملية شغالة دلوقتي");
            return;
        }
        if (manual) setStatus("بحدّث المحرك...", MUTED);
        new Thread(() -> {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(getApplicationContext(), YoutubeDL.UpdateChannel._STABLE);
                ui.post(() -> {
                    showEngine();
                    if (manual) setStatus("المحرك محدّث", OK);
                });
            } catch (Throwable t) {
                final String msg = describe(t);
                ui.post(() -> {
                    if (manual) setStatus("التحديث ماقدرش يكمل: " + msg, ERR);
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

    // ---------- التنزيل ----------

    private String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? url : h;
        } catch (Throwable t) {
            return url;
        }
    }

    private boolean isSuno(String url) {
        String h = hostOf(url).toLowerCase();
        return h.contains("suno.com") || h.contains("suno.ai");
    }

    private void startDownload() {
        if (busy) return;
        if (!engineReady) {
            toast("المحرك لسه بيجهّز، استنى ثانية وجرب تاني");
            return;
        }
        final String pasted = etUrl.getText().toString().trim();
        if (TextUtils.isEmpty(pasted)) {
            toast("حط الرابط الأول");
            return;
        }
        List<String> found = UrlExtract.all(pasted);
        if (found.isEmpty()) {
            showResult("مفيش رابط في الكلام اللي لصقته.\nانسخ الرابط نفسه من زرار المشاركة وارجع الصقه.", ERR);
            return;
        }
        final String rawUrl = found.get(0);
        etUrl.setText(rawUrl);
        if (found.size() > 1) setStatus("لقيت " + found.size() + " روابط، هينزّل الأول: " + rawUrl, MUTED);
        else if (!rawUrl.equals(pasted)) setStatus("الرابط اللي هينزّله: " + rawUrl, MUTED);

        if (isSuno(rawUrl)) {
            showResult("سونو مش موقع تنزيل: ملفاته مشفّرة ومش بنكسر التشفير.\n"
                    + "البديل: افتح الأغنية في سونو وشغّلها، وارجع هنا واضغط «سجّل الصوت من الموقع» — هيسجّل اللي بيتشغّل.", MUTED);
            setStatus("استخدم التسجيل مع سونو", MUTED);
            return;
        }

        final String fmt;
        int pos = spFormat.getSelectedItemPosition();
        if (pos == 1) fmt = "mp4";
        else fmt = "m4a";

        if (Build.VERSION.SDK_INT < 29
                && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }

        stopRequested = false;
        serverRunId = "";
        lastLine = "";
        lastError = "";
        btnCopy.setVisibility(View.GONE);
        btnOpen.setVisibility(View.GONE);
        tvResult.setVisibility(View.GONE);
        setWorking(true, "direct");
        setStatus("بجهّز الرابط...", MUTED);

        new Thread(() -> directThenServer(rawUrl, fmt)).start();
    }

    private void directThenServer(String rawUrl, String fmt) {
        String err = null;
        try {
            downloadDirect(rawUrl, fmt);
            return;
        } catch (Throwable t) {
            if (stopRequested) {
                ui.post(() -> {
                    setWorking(false, "");
                    setStatus("اتلغى", MUTED);
                });
                return;
            }
            if (t instanceof UserFacingException) {
                final String m = t.getMessage() == null ? "" : t.getMessage();
                if (!m.contains("بايظ")) {
                    ui.post(() -> {
                        setWorking(false, "");
                        showResult(m, ERR);
                    });
                    return;
                }
                err = m;
            } else {
                err = describe(t);
            }
        }
        if (stopRequested) {
            ui.post(() -> {
                setWorking(false, "");
                setStatus("اتلغى", MUTED);
            });
            return;
        }
        boolean badFile = err != null && err.contains("بايظ");
        if (ShareResolver.isYouTube(rawUrl) && !badFile) {
            final String e = err == null ? "" : err;
            ui.post(() -> {
                setWorking(false, "");
                showResult("يوتيوب بيرفض التنزيل من السيرفر، فلازم التنزيل من شبكة الموبايل.\n"
                        + e + "\n\nجرّب تاني على الشبكة، ولو فضل بيفشل تقدر تسجّل الصوت من الموقع.", ERR);
                btnCopy.setVisibility(View.VISIBLE);
                lastError = e;
            });
            return;
        }
        if (!ServerBridge.configured()) {
            final String e = err;
            ui.post(() -> {
                setWorking(false, "");
                showResult("فشل التنزيل المباشر: " + e + "\n\nالجسر مش مضبوط في النسخة دي، فمفيش محاولة تانية.", ERR);
                btnCopy.setVisibility(View.VISIBLE);
                lastError = e == null ? "" : e;
            });
            return;
        }
        try {
            ui.post(() -> {
                phase = "server";
                setStatus("التنزيل المباشر فشل — بجرّب السيرفر...", MUTED);
            });
            serverFetch(rawUrl, fmt);
        } catch (Throwable t) {
            final String e1 = err == null ? "" : err;
            final String e2 = describe(t);
            ui.post(() -> {
                setWorking(false, "");
                showResult("فشل التنزيل المباشر: " + e1 + "\nوفشل السيرفر كمان: " + e2
                        + "\n\nتقدر تسجّل الصوت من الموقع بدل التنزيل.", ERR);
                btnCopy.setVisibility(View.VISIBLE);
                lastError = "مباشر: " + e1 + "\nسيرفر: " + e2;
            });
        }
    }

    private void downloadDirect(String rawUrl, String fmt) throws Exception {
        ShareResolver.Result share = ShareResolver.resolve(rawUrl);
        if (share.error != null) throw new UserFacingException(share.error);
        String url = share.url;
        if (!url.equals(rawUrl)) ui.post(() -> setStatus("الرابط اللي هينزّله: " + url, MUTED));

        File dir = new File(getExternalFilesDir(null), "dl");
        if (dir.exists()) {
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();
        } else dir.mkdirs();

        ui.post(() -> setStatus("بدأت التنزيل...", MUTED));
        YoutubeDLResponse resp = YoutubeDL.getInstance().execute(buildReq(url, dir, fmt, true), processId, progressCallback);

        if (stopRequested) {
            deleteChildren(dir);
            throw new Exception("اتلغى");
        }
        if (resp != null && resp.getExitCode() != 0) {
            String errText = resp.getErr() == null ? "" : resp.getErr();
            throw new Exception("المحرك رجع خطأ (كود " + resp.getExitCode() + ")\n" + tailOf(errText, 500));
        }

        File out = newestFile(dir);
        if (out == null) throw new Exception("التنزيل خلص من غير ملف");

        String ext = extensionOf(out.getName());
        MediaCheck.Result chk = MediaCheck.check(this, out, ext);
        if (!chk.ok) {
            long bad = out.length();
            out.delete();
            deleteChildren(dir);
            throw new UserFacingException("الملف اللي نزل بايظ (مش صوت) — جرّب تاني.\n"
                    + "الحجم اللي نزل: " + bad + " بايت، والسبب: " + chk.reason);
        }
        String title = titleOf(out.getName());
        Uri uri = publish(out, ext, out.getName());
        addRecord(title, out.getName(), out.length(), uri);
        final long size = out.length();
        final String extFinal = ext;
        ui.post(() -> {
            setWorking(false, "");
            lastUri = uri;
            showResult("خلص: " + title + "\n" + human(size) + " (" + extFinal + ") — اتحفظ في Download/نزل", OK);
            if (uri != null) btnOpen.setVisibility(View.VISIBLE);
            setStatus("تم", OK);
            renderList();
        });
    }

    /**
     * يبني طلب التنزيل. المحرك بينزّل الملف زي ما هو بس — من غير أي تحويل ولا دمج،
     * عشان ما يحتاجش ffmpeg خالص. التحويل بيحصل بعدين بـffmpeg بتاعنا.
     */
    private YoutubeDLRequest buildReq(String url, File dir, String fmt, boolean withPost) {
        YoutubeDLRequest req = new YoutubeDLRequest(url);
        req.addOption("--no-mtime");
        req.addOption("--no-playlist");
        req.addOption("--socket-timeout", "30");
        req.addOption("--retries", "5");
        req.addOption("-o", dir.getAbsolutePath() + "/%(title)s [%(id)s].%(ext)s");
        File qjs = qjsBinary();
        if (qjs != null) req.addOption("--js-runtimes", "quickjs:" + qjs.getAbsolutePath());
        if ("mp4".equals(fmt)) {
            req.addOption("-f", "b[ext=mp4]/b");
        } else {
            req.addOption("-f", "bestaudio[ext=m4a]/bestaudio/best");
        }
        return req;
    }

    /** مسار ffmpeg لو اتنزّل جوّه التطبيق، وإلا null. */
    /** بينسخ libqjs.so كملف اسمه qjs قابل للتنفيذ (yt-dlp بيدور على الاسم ده بالظبط). */
    private File qjsBinary() {
        try {
            File src = new File(getApplicationInfo().nativeLibraryDir, "libqjs.so");
            if (!src.isFile()) return null;
            File dir = new File(getFilesDir(), "bin");
            if (!dir.exists()) dir.mkdirs();
            File dst = new File(dir, "qjs");
            if (!dst.isFile() || dst.length() != src.length()) {
                copyFile(src, dst);
            }
            dst.setExecutable(true, false);
            dst.setReadable(true, false);
            return dst.isFile() ? dst : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private void copyFile(File src, File dst) throws Exception {
        try (InputStream is = new FileInputStream(src); OutputStream os = new FileOutputStream(dst)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = is.read(b)) > 0) os.write(b, 0, n);
        }
    }

    // ---------- التشخيص ----------

    private void showDiagnostics() {
        final TextView tv = new TextView(this);
        tv.setTextSize(11);
        tv.setTextColor(TEXT);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(12), dp(12), dp(12), dp(12));
        tv.setText(diagText(lastDiag));

        ScrollView sc = new ScrollView(this);
        sc.addView(tv);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("تشخيص")
                .setView(sc)
                .setPositiveButton("اختبر", null)
                .setNegativeButton("إغلاق", null)
                .create();
        dlg.setOnShowListener(d -> {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                tv.setText(diagText("بختبر دلوقتي… (لينك يوتيوب تجريبي، ممكن ياخد دقيقة)"));
                new Thread(() -> {
                    String res = runDiagTest();
                    lastDiag = res;
                    ui.post(() -> tv.setText(diagText(res)));
                }).start();
            });
        });
        dlg.show();
    }

    private String diagText(String test) {
        File qjs = qjsBinary();
        StringBuilder sb = new StringBuilder();
        sb.append("النسخة المدمجة: ").append(bundledVersion.isEmpty() ? "—" : bundledVersion).append("\n");
        sb.append("النسخة الحالية: ").append(version()).append("\n");
        sb.append("جاهز للتنزيل: ").append(engineReady ? "أيوه" : "لأ").append("\n");
        sb.append("JS runtime: ").append(qjs == null ? "مش موجود" : qjs.getAbsolutePath()).append("\n");
        sb.append("  موجود: ").append(qjs != null && qjs.isFile()).append(" | قابل للتنفيذ: ").append(qjs != null && qjs.canExecute()).append("\n");
        sb.append("ejs: مع المحرك اللي بيتحدّث (الـzipapp فيه ejs) — الاختبار بيأكد\n");
        if (test != null && !test.isEmpty()) {
            sb.append("\n--- الاختبار ---\n").append(test);
        }
        return sb.toString();
    }

    /** تنزيل تجريبي على لينك ثابت، بيرجّع تقرير كامل. */
    private String runDiagTest() {
        StringBuilder sb = new StringBuilder();
        File dir = new File(getExternalFilesDir(null), "diag");
        try {
            if (dir.exists()) {
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
            } else dir.mkdirs();

            String url = "https://www.youtube.com/shorts/32szoMFojAk";
            YoutubeDLRequest req = buildReq(url, dir, "m4a", false);
            req.addOption("-v");
            sb.append("الأمر: ").append(url).append("  [m4a]\n");
            sb.append("الخيارات: --no-playlist --socket-timeout 30 --retries 5 -o %(title)s [%(id)s].%(ext)s");
            File qjs = qjsBinary();
            if (qjs != null) sb.append(" --js-runtimes quickjs:").append(qjs.getAbsolutePath());
            sb.append(" -v\n\n");

            YoutubeDLResponse resp = YoutubeDL.getInstance().execute(req, "diag", null);
            sb.append("exit code: ").append(resp == null ? "null" : resp.getExitCode()).append("\n\n");
            String err = resp == null ? "" : resp.getErr();
            sb.append("آخر ٥ سطور من المخرجات:\n").append(lastLines(err, 5)).append("\n\n");

            File out = newestFile(dir);
            if (out == null) {
                sb.append("النتيجة: مفيش ملف نزل\n");
            } else {
                MediaCheck.Result c = MediaCheck.check(this, out, extensionOf(out.getName()));
                sb.append("الملف: ").append(out.getName()).append(" (").append(out.length()).append(" بايت)\n");
                sb.append("MediaCheck: ").append(c.ok ? "سليم ✅" : "بايظ ❌ — " + c.reason).append("\n");
            }
        } catch (Throwable t) {
            sb.append("استثناء: ").append(describe(t)).append("\n");
        }
        return sb.toString();
    }

    private String lastLines(String s, int n) {
        if (s == null || s.trim().isEmpty()) return "(مفيش مخرجات)";
        String[] lines = s.trim().split("\n");
        StringBuilder sb = new StringBuilder();
        int start = Math.max(0, lines.length - n);
        for (int i = start; i < lines.length; i++) {
            sb.append(lines[i]).append("\n");
        }
        return sb.toString().trim();
    }

    private String extensionOf(String name) {
        if (name == null) return "m4a";
        int i = name.lastIndexOf('.');
        if (i < 0 || i == name.length() - 1) return "m4a";
        return name.substring(i + 1).toLowerCase();
    }

    private void serverFetch(String rawUrl, String fmt) throws Exception {
        String startJson = ServerBridge.start(rawUrl, fmt);
        String runId = new JSONObject(startJson).optString("run_id", "");
        if (runId.isEmpty()) throw new Exception("الجسر مش راجع رقم تشغيل: " + startJson);
        serverRunId = runId;
        ui.post(() -> setStatus("اتشغّل على السيرفر (تشغيل " + runId + ") — بستنى النتيجة...", MUTED));

        long deadline = System.currentTimeMillis() + 8 * 60 * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (stopRequested) {
                try {
                    ServerBridge.cancel(runId);
                } catch (Throwable ignored) {
                }
                throw new Exception("اتلغى عندك — التشغيل على السيرفر يمكن لسه بيمشي");
            }
            Thread.sleep(5000);
            String pj = ServerBridge.poll(runId);
            JSONObject o = new JSONObject(pj);
            String state = o.optString("state", "");
            if ("done".equals(state)) {
                String link = o.optString("link", "");
                String title = o.optString("title", "");
                long size = o.optLong("size", 0);
                if (link.isEmpty()) throw new Exception("التشغيل خلص من غير لينك");
                if (title.isEmpty()) title = titleOf(o.optString("asset", "media"));
                downloadFromLink(link, title, size);
                return;
            }
            if ("failed".equals(state)) throw new Exception(o.optString("error", "التشغيل فشل على السيرفر"));
            String msg = o.optString("status", "");
            if (!msg.isEmpty()) ui.post(() -> setStatus(msg, MUTED));
        }
        throw new Exception("السيرفر خد وقت أطول من ٨ دقايق");
    }

    private void downloadFromLink(String link, String title, long expected) throws Exception {
        ui.post(() -> setStatus("بنزّل الملف من السيرفر...", MUTED));
        File dir = new File(getExternalFilesDir(null), "dl");
        dir.mkdirs();
        String safe = title.replaceAll("[\\\\/:*?\"<>|]+", " ").trim();
        if (safe.isEmpty()) safe = "media";
        if (safe.length() > 60) safe = safe.substring(0, 60);
        String ext = "mp3";
        if (link.toLowerCase().contains(".mp4")) ext = "mp4";
        else if (link.toLowerCase().contains(".wav")) ext = "wav";
        File out = new File(dir, safe + "." + ext);

        HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
        activeHttp = c;
        c.setConnectTimeout(20000);
        c.setReadTimeout(60000);
        c.setInstanceFollowRedirects(true);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("لينك السيرفر رجّع " + code);
            long total = c.getContentLength();
            InputStream is = c.getInputStream();
            OutputStream os = new FileOutputStream(out);
            byte[] buf = new byte[65536];
            long got = 0;
            int n;
            while ((n = is.read(buf)) > 0) {
                if (stopRequested) {
                    os.close();
                    is.close();
                    out.delete();
                    throw new Exception("اتلغى عندك — التشغيل على السيرفر يمكن لسه بيمشي");
                }
                os.write(buf, 0, n);
                got += n;
                if (total > 0) {
                    final int pct = (int) (got * 100 / total);
                    ui.post(() -> {
                        pb.setIndeterminate(false);
                        pb.setProgress(pct);
                    });
                }
            }
            os.close();
            is.close();
            if (out.length() == 0) throw new Exception("الملف نزل فاضي");
        } finally {
            activeHttp = null;
            c.disconnect();
        }

        MediaCheck.Result chk = MediaCheck.check(this, out, ext);
        if (!chk.ok) {
            out.delete();
            throw new UserFacingException("الملف اللي نزل من السيرفر بايظ (مش صوت) — جرّب تاني.\nالسبب: " + chk.reason);
        }
        Uri uri = publish(out, ext, safe + "." + ext);
        addRecord(title, safe + "." + ext, out.length(), uri);
        final long size = out.length();
        ui.post(() -> {
            setWorking(false, "");
            lastUri = uri;
            showResult("خلص من السيرفر: " + title + "\n" + human(size) + " — اتحفظ في Download/نزل", OK);
            if (uri != null) btnOpen.setVisibility(View.VISIBLE);
            setStatus("تم", OK);
            renderList();
        });
    }

    private void requestStop() {
        stopRequested = true;
        setStatus("بوقف...", MUTED);
        AudioExtractor.cancel();
        try {
            YoutubeDL.getInstance().destroyProcessById(processId);
        } catch (Throwable ignored) {
        }
        try {
            if (activeHttp != null) activeHttp.disconnect();
        } catch (Throwable ignored) {
        }
        if (!serverRunId.isEmpty()) {
            new Thread(() -> {
                try {
                    ServerBridge.cancel(serverRunId);
                    ui.post(() -> setStatus("اتلغى عندك وعند السيرفر", MUTED));
                } catch (Throwable t) {
                    ui.post(() -> setStatus("اتلغى عندك — التشغيل على السيرفر يمكن لسه بيمشي", MUTED));
                }
            }).start();
        }
    }

    // ---------- التسجيل ----------

    private void startRecording() {
        if (Build.VERSION.SDK_INT < 29) {
            toast("التسجيل محتاج أندرويد ١٠ أو أحدث");
            return;
        }
        if (CaptureService.active) {
            toast("فيه تسجيل شغال بالفعل");
            return;
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK) {
            handlePickedFile(resultCode, data);
            return;
        }
        if (requestCode != REQ_PROJECTION) return;
        if (resultCode != Activity.RESULT_OK || data == null) {
            toast("التسجيل محتاج موافقتك على تصريح التسجيل");
            return;
        }
        String name = "تسجيل-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(new java.util.Date());
        Intent i = new Intent(this, CaptureService.class);
        i.setAction(CaptureService.ACTION_START);
        i.putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode);
        i.putExtra(CaptureService.EXTRA_RESULT_DATA, data);
        i.putExtra(CaptureService.EXTRA_NAME, name);
        ContextCompat.startForegroundService(this, i);
        setStatus("التسجيل بدأ — شغّل الأغنية من سونو دلوقتي", OK);
        toast("التسجيل بدأ. شغّل الصوت دلوقتي، ولما تخلص ارجع ووقّفه من الإشعار.");
    }

    // ---------- اختيار ملف من الموبايل ----------

    private void pickFile() {
        pickStep("فتحت الملفات…");
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("video/*");
            i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"});
            startActivityForResult(i, REQ_PICK);
        } catch (Throwable t) {
            pickStep("GET_CONTENT مش متاح (" + describe(t) + ") — بجرّب منتقي تاني…");
            try {
                Intent i2 = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i2.addCategory(Intent.CATEGORY_OPENABLE);
                i2.setType("video/*");
                i2.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "audio/*"});
                startActivityForResult(i2, REQ_PICK);
            } catch (Throwable t2) {
                pickStep("فشل فتح ملفات التليفون: " + describe(t2));
                showResult("مش قادر أفتح ملفات التليفون على الجهاز ده.\n" + describe(t2), ERR);
            }
        }
    }

    /** سطر الحالة تحت الزرار الأخضر: آخر خطوات وصلها التطبيق. */
    private void pickStep(String step) {
        ui.post(() -> {
            if (tvPick == null) return;
            pickLog.addLast(step);
            while (pickLog.size() > 4) pickLog.removeFirst();
            StringBuilder sb = new StringBuilder();
            for (String x : pickLog) {
                if (sb.length() > 0) sb.append("\n");
                sb.append("• ").append(x);
            }
            tvPick.setText(sb.toString());
            tvPick.setVisibility(View.VISIBLE);
        });
    }

    private void handlePickedFile(int resultCode, Intent data) {
        pickStep("رجعت من الملفات (نتيجة " + resultCode + ")");

        Uri uri = null;
        try {
            if (data != null && data.getData() != null) {
                uri = data.getData();
            } else if (data != null && data.getClipData() != null && data.getClipData().getItemCount() > 0) {
                uri = data.getClipData().getItemAt(0).getUri();
                pickStep("الملف جه من ClipData");
            }
        } catch (Throwable t) {
            pickStep("قراءة الـURI فشلت: " + describe(t));
        }

        if (resultCode != Activity.RESULT_OK) {
            pickStep(resultCode == Activity.RESULT_CANCELED ? "اتلغى من المنتقي" : "المنتقي رجّع نتيجة " + resultCode);
            return;
        }
        if (uri == null) {
            pickStep("المنتقي رجّع من غير ملف");
            showResult("منتقي الملفات رجّع من غير ملف (نتيجة " + resultCode + ").\nجرّب تاني واختار الفيديو من «التنزيلات» أو «الفيديوهات».", ERR);
            return;
        }

        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable ignored) {
        }

        final Uri furi = uri;
        final String shown = displayNameOf(uri);
        long size = 0;
        try {
            size = sizeOf(uri);
        } catch (Throwable ignored) {
        }
        pickStep("الملف: " + shown + (size > 0 ? " (" + human(size) + ")" : ""));

        setWorking(true, "pick");
        setStatus("بستخرج الصوت من الملف...", MUTED);

        new Thread(() -> {
            try {
                File dir = new File(getExternalFilesDir(null), "dl");
                if (!dir.exists()) dir.mkdirs();
                pickStep("بدأت الاستخراج…");
                AudioExtractor.Result r = AudioExtractor.extract(this, furi, shown, dir);
                if (r.file == null) {
                    final String e = r.error == null ? "مقدرتش أستخرج الصوت." : r.error;
                    ui.post(() -> {
                        setWorking(false, "");
                        pickStep("فشل: " + e);
                        showResult("مقدرتش أستخرج الصوت من الملف ده.\n" + e, ERR);
                        setStatus("فشل", ERR);
                    });
                    return;
                }
                String name = r.file.getName();
                Uri saved = publish(r.file, extensionOf(name), name);
                addRecord(titleOf(name), name, r.file.length(), saved);
                final long sz = r.file.length();
                final String title = titleOf(name);
                ui.post(() -> {
                    setWorking(false, "");
                    lastUri = saved;
                    pickStep("خلص: " + name);
                    showResult("استخرجت الصوت: " + title + "\n" + human(sz) + " — اتحفظ في Download/نزل", OK);
                    if (saved != null) btnOpen.setVisibility(View.VISIBLE);
                    setStatus("تم", OK);
                    renderList();
                });
            } catch (Throwable t) {
                final String msg = describe(t);
                ui.post(() -> {
                    setWorking(false, "");
                    pickStep("فشل: " + msg);
                    showResult("حصل خطأ وأنا بستخرج الصوت:\n" + msg, ERR);
                    setStatus("فشل", ERR);
                });
            }
        }).start();
    }

    private long sizeOf(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx);
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private File copyToCache(Uri uri) throws Exception {
        File dest = new File(getCacheDir(), "pick_" + System.currentTimeMillis());
        InputStream is = getContentResolver().openInputStream(uri);
        if (is == null) throw new Exception("مش قادر أقرا الملف");
        try (OutputStream os = new FileOutputStream(dest)) {
            byte[] b = new byte[65536];
            int n;
            while ((n = is.read(b)) > 0) os.write(b, 0, n);
        } finally {
            is.close();
        }
        return dest;
    }

    private String displayNameOf(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = c.getString(idx);
                    if (n != null && !n.trim().isEmpty()) return n.trim();
                }
            }
        } catch (Throwable ignored) {
        }
        return "ملف";
    }

    private boolean isVideoExt(String ext) {
        if (ext == null) return false;
        String e = ext.toLowerCase();
        return e.equals("mp4") || e.equals("mkv") || e.equals("webm") || e.equals("mov")
                || e.equals("flv") || e.equals("avi") || e.equals("3gp") || e.equals("m4v") || e.equals("ts");
    }

    // ---------- الحفظ والقائمة ----------

    private File itemsFile() {
        return new File(getFilesDir(), "items.json");
    }

    private void addRecord(String title, String name, long size, Uri uri) {
        try {
            JSONArray arr = readItems();
            JSONObject o = new JSONObject();
            o.put("title", title);
            o.put("name", name);
            o.put("size", size);
            o.put("uri", uri == null ? "" : uri.toString());
            o.put("ts", System.currentTimeMillis());
            arr.put(o);
            writeItems(arr);
        } catch (Throwable ignored) {
        }
    }

    private JSONArray readItems() {
        try {
            File f = itemsFile();
            if (!f.exists()) return new JSONArray();
            byte[] b = new byte[(int) f.length()];
            FileInputStream in = new FileInputStream(f);
            in.read(b);
            in.close();
            return new JSONArray(new String(b, "UTF-8"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private void writeItems(JSONArray arr) {
        try {
            FileOutputStream out = new FileOutputStream(itemsFile());
            out.write(arr.toString().getBytes("UTF-8"));
            out.close();
        } catch (Throwable ignored) {
        }
    }

    private void renderList() {
        if (list == null) return;
        list.removeAllViews();
        JSONArray arr = readItems();
        if (arr.length() == 0) {
            list.addView(label("لسه مفيش حاجة اتنزّلت", 13, MUTED, false));
            return;
        }
        for (int i = arr.length() - 1; i >= 0; i--) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final String name = o.optString("name");
            final String title = o.optString("title", name);
            final long size = o.optLong("size", 0);
            final Uri uri = o.optString("uri").isEmpty() ? null : Uri.parse(o.optString("uri"));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setBackground(box(CARD, 12));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            TextView t = label(title + "\n" + human(size), 12, TEXT, false);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1f);
            row.addView(t, tp);

            Button del = button("امسح", 0xFF7A2E2E);
            del.setTextSize(11);
            del.setOnClickListener(v -> deleteItem(name, uri));
            row.addView(del, new LinearLayout.LayoutParams(dp(76), dp(40)));

            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
            rp.setMargins(0, 0, 0, dp(8));
            list.addView(row, rp);
        }
    }

    private void deleteItem(String name, Uri uri) {
        boolean ok = false;
        try {
            if (uri != null) {
                int n = getContentResolver().delete(uri, null, null);
                ok = n > 0;
            }
        } catch (Throwable ignored) {
        }
        if (!ok) {
            try {
                File f = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name);
                ok = f.delete();
            } catch (Throwable ignored) {
            }
        }
        try {
            JSONArray arr = readItems();
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && name.equals(o.optString("name"))) continue;
                if (o != null) out.put(o);
            }
            writeItems(out);
        } catch (Throwable ignored) {
        }
        toast(ok ? "اتمسح" : "اتشال من القائمة، بس يمكن الملف مش موجود");
        renderList();
    }

    private String titleOf(String fileName) {
        String stem = fileName;
        int dot = stem.lastIndexOf('.');
        if (dot > 0) stem = stem.substring(0, dot);
        return stem.replaceAll("\\s*\\[[A-Za-z0-9_-]+\\]\\s*$", "").trim();
    }

    private void showResult(String text, int color) {
        tvResult.setVisibility(View.VISIBLE);
        tvResult.setTextColor(color);
        tvResult.setText(text);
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

    private void deleteChildren(File dir) {
        File[] fs = dir.listFiles();
        if (fs != null) for (File f : fs) f.delete();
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

    private String tailOf(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        if (s.isEmpty()) return "";
        return s.length() > max ? s.substring(s.length() - max) : s;
    }

    /** رسالة جاهزة تظهر للمستخدم بدل رسالة المحرك الخام. */
    static class UserFacingException extends Exception {
        UserFacingException(String msg) {
            super(msg);
        }
    }

    private String resolveFinal(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) Chrome/120 Mobile Safari/537.36");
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

    private Uri publish(File src, String fmt, String displayName) throws Exception {
        String f = fmt == null ? "" : fmt.toLowerCase();
        String mime = "audio/mpeg";
        if ("wav".equals(f)) mime = "audio/wav";
        else if ("mp4".equals(f)) mime = "video/mp4";
        else if ("m4a".equals(f)) mime = "audio/mp4";
        else if ("webm".equals(f)) mime = "audio/webm";
        else if ("opus".equals(f) || "ogg".equals(f)) mime = "audio/ogg";

        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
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
        File dest = new File(downloads, displayName);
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
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(lastUri, getContentResolver().getType(lastUri));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Throwable t) {
            toast("مش لاقي تطبيق يفتح الملف ده");
        }
    }
}
