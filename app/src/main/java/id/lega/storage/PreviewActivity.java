package id.lega.storage;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfRenderer;
import android.media.AudioManager;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.util.Xml;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PreviewActivity extends Activity {
    private static final Set<String> TEXT_EXTS = new HashSet<>(Arrays.asList(
        "txt", "md", "csv", "tsv", "log", "json", "xml", "srt", "vtt",
        "html", "htm", "css", "js", "ts", "java", "kt", "py", "sh", "bat",
        "yaml", "yml", "ini", "conf", "properties", "sql", "svg"
    ));

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private int paper, surface, ink, muted, darkStage, forest, lime, limeInk, danger, line;

    private File file;
    private long expectedBytes, expectedModified, position;
    private int revision = -1, fileId = -1;
    private String kind, ext;

    private TextView titleView, subView, status;
    private FrameLayout stage;
    private LinearLayout controls, triageRow, navRow, utilityRow;
    private Button protectBtn, selectBtn, prevBtn, nextBtn, openOtherBtn, copyPathBtn;

    private ExoPlayer player;
    private SurfaceView videoSurface;
    private ImageView videoPoster;
    private SeekBar seek;
    private Button playBtn, muteBtn;
    private int pdfPage, loadId, videoW, videoH;
    private float videoRatio = 1f;
    private boolean prepared, seeking, started, mutedAudio, autoStartPending;
    private Animatable animation;

    private String t(String id, String en) { return Lang.t(this, id, en); }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        applyThemePalette();

        String path = getIntent().getStringExtra("path");
        expectedBytes = getIntent().getLongExtra("bytes", -1);
        expectedModified = getIntent().getLongExtra("modified", -1);
        revision = getIntent().getIntExtra("revision", -1);
        fileId = getIntent().getIntExtra("id", -1);

        if (saved != null) {
            position = saved.getLong("position");
            pdfPage = saved.getInt("page");
            mutedAudio = saved.getBoolean("muted");
        }
        if (path == null) { finish(); return; }

        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        buildLayout();
        bindFile(new File(path), expectedBytes, expectedModified, fileId, saved == null);
    }

    private void applyThemePalette() {
        boolean darkTheme = "dark".equals(getSharedPreferences("local", MODE_PRIVATE).getString("theme", "light"));
        if (darkTheme) {
            paper = 0xff121a15;
            surface = 0xff19241d;
            ink = 0xffedf2e9;
            muted = 0xffa8b8ac;
            darkStage = 0xff0b100d;
            forest = 0xff2d634a;
            lime = 0xffd7ec8d;
            limeInk = 0xff18291d;
            danger = 0xffc94d3f;
            line = 0xff33483b;
        } else {
            paper = 0xfff6f6ef;
            surface = 0xffffffff;
            ink = 0xff1c2b22;
            muted = 0xff506055;
            darkStage = 0xff16221a;
            forest = 0xff234c39;
            lime = 0xffddf097;
            limeInk = 0xff233722;
            danger = 0xff91382d;
            line = 0xffd7dbcf;
        }
        Window window = getWindow();
        window.setStatusBarColor(paper);
        window.setNavigationBarColor(surface);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (darkTheme) {
            flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    private void buildLayout() {
        LinearLayout base = column();
        base.setBackgroundColor(paper);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(8), dp(10), dp(8));
        head.setBackgroundColor(paper);
        base.addView(head);

        head.addView(pillButton(t("Kembali", "Back"), surface, ink, line, v -> finish()));

        LinearLayout titleBox = column();
        titleBox.setPadding(dp(10), 0, dp(8), 0);
        titleView = label("", 16, ink);
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        subView = label("", 12, muted);
        subView.setMaxLines(1);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(titleView);
        titleBox.addView(subView);
        head.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1));

        head.addView(pillButton(t("Bagikan", "Share"), surface, ink, line, v -> shareFile()));

        stage = new FrameLayout(this);
        stage.setBackgroundColor(darkStage);
        stage.addOnLayoutChangeListener((v, l, t0, r, b, ol, ot, or0, ob) -> fitVideoSurface());
        base.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        View divider = new View(this);
        divider.setBackgroundColor(line);
        base.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout foot = column();
        foot.setBackgroundColor(surface);
        foot.setPadding(dp(14), dp(10), dp(14), dp(12));
        base.addView(foot);

        status = label(t("Membuka pratinjau...", "Opening preview..."), 13, muted);
        status.setPadding(0, 0, 0, dp(6));
        foot.addView(status);

        controls = column();
        foot.addView(controls);

        triageRow = new LinearLayout(this);
        triageRow.setPadding(0, dp(6), 0, 0);
        protectBtn = pillButton(t("Lindungi", "Protect"), surface, ink, line, v -> onToggleProtect());
        selectBtn = pillButton(t("Pilih hapus", "Select"), forest, Color.WHITE, 0, v -> onToggleSelect());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1);
        half.setMargins(0, 0, dp(6), 0);
        triageRow.addView(protectBtn, half);
        triageRow.addView(selectBtn, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(triageRow);

        navRow = new LinearLayout(this);
        navRow.setPadding(0, dp(6), 0, 0);
        prevBtn = pillButton(t("Sebelumnya", "Previous"), surface, ink, line, v -> stepQueue(-1));
        nextBtn = pillButton(t("Berikutnya", "Next"), surface, ink, line, v -> stepQueue(1));
        LinearLayout.LayoutParams navHalf = new LinearLayout.LayoutParams(0, -2, 1);
        navHalf.setMargins(0, 0, dp(6), 0);
        navRow.addView(prevBtn, navHalf);
        navRow.addView(nextBtn, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(navRow);

        utilityRow = new LinearLayout(this);
        utilityRow.setPadding(0, dp(6), 0, 0);
        copyPathBtn = pillButton(t("Salin jalur", "Copy path"), paper, ink, line, v -> copyPath());
        openOtherBtn = pillButton(t("Buka di app lain", "Open in other app"), paper, ink, line, v -> openElsewhere());
        LinearLayout.LayoutParams utilHalf = new LinearLayout.LayoutParams(0, -2, 1);
        utilHalf.setMargins(0, 0, dp(6), 0);
        utilityRow.addView(copyPathBtn, utilHalf);
        utilityRow.addView(openOtherBtn, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(utilityRow);

        setContentView(base);
    }

    private void bindFile(File target, long bytes, long modified, int id, boolean allowAutoPlay) {
        releasePlayer();
        animation = null;
        loadId++;
        file = target;
        expectedBytes = bytes;
        expectedModified = modified;
        fileId = id;
        pdfPage = 0;
        position = 0;
        videoW = 0;
        videoH = 0;
        videoRatio = 1f;
        autoStartPending = allowAutoPlay;

        kind = FileIndex.category(file.getName());
        ext = FileIndex.extension(file.getName());

        titleView.setText(file.getName());
        openOtherBtn.setVisibility(kind.equals("apk") ? View.GONE : View.VISIBLE);
        updateTriageButtons();
        stage.removeAllViews();
        controls.removeAllViews();

        if (started) openCurrent();
    }

    private void updateTriageButtons() {
        boolean hasSession = PreviewSession.matches(revision) && fileId >= 0;
        triageRow.setVisibility(hasSession ? View.VISIBLE : View.GONE);
        int total = PreviewSession.count(revision);
        int cursor = PreviewSession.cursor(revision);
        String sizeText = Formatter.formatShortFileSize(this, Math.max(0, expectedBytes));
        if (hasSession && total > 1) {
            subView.setText((cursor + 1) + " / " + total + " · " + sizeText);
            navRow.setVisibility(View.VISIBLE);
            prevBtn.setEnabled(cursor > 0);
            nextBtn.setEnabled(cursor + 1 < total);
        } else {
            subView.setText(sizeText + " · " + (ext.isEmpty() ? kind : ext.toUpperCase(Locale.ROOT)));
            navRow.setVisibility(View.GONE);
        }
        if (!hasSession) return;

        FileIndex.Entry entry = PreviewSession.currentEntry(revision);
        boolean locked = PreviewSession.isLocked(revision, entry);
        boolean selected = PreviewSession.isSelected(revision, fileId);
        protectBtn.setText(locked ? t("Dilindungi", "Protected") : t("Lindungi", "Protect"));
        styleButton(protectBtn, locked ? lime : surface, locked ? limeInk : ink, locked ? 0 : line);

        selectBtn.setEnabled(!locked);
        if (locked) {
            selectBtn.setText(t("Terkunci", "Locked"));
            styleButton(selectBtn, paper, muted, line);
        } else if (selected) {
            selectBtn.setText(t("Dipilih hapus", "Selected"));
            styleButton(selectBtn, danger, Color.WHITE, 0);
        } else {
            selectBtn.setText(t("Pilih hapus", "Select"));
            styleButton(selectBtn, forest, Color.WHITE, 0);
        }
    }

    private void onToggleProtect() {
        if (!PreviewSession.matches(revision) || fileId < 0) return;
        boolean locked = PreviewSession.toggleProtect(revision, fileId);
        updateTriageButtons();
        Toast.makeText(this,
            locked ? t("Berkas dilindungi.", "File protected.") : t("Perlindungan dilepas.", "Protection removed."),
            Toast.LENGTH_SHORT).show();
    }

    private void onToggleSelect() {
        if (!PreviewSession.matches(revision) || fileId < 0) return;
        boolean wasSelected = PreviewSession.isSelected(revision, fileId);
        boolean nowSelected = PreviewSession.toggleSelect(revision, fileId);
        if (!wasSelected && !nowSelected && PreviewSession.selectedCount() >= 100) {
            Toast.makeText(this, t("Maksimal 100 berkas dipilih sekaligus.", "Maximum 100 files can be selected at once."),
                Toast.LENGTH_SHORT).show();
        }
        updateTriageButtons();
    }

    private void stepQueue(int delta) {
        FileIndex.Entry next = PreviewSession.move(revision, delta);
        if (next == null) return;
        int nextId = PreviewSession.currentId(revision);
        bindFile(next.path.toFile(), next.bytes, next.modified, nextId, true);
    }

    private boolean readable() {
        try {
            if (!Environment.isExternalStorageManager() || file == null) return false;
            Path root = Environment.getExternalStorageDirectory().toPath().toRealPath();
            Path real = file.toPath().toRealPath();
            return real.startsWith(root) && Files.isRegularFile(real) && Files.isReadable(real)
                && (expectedBytes < 0 || file.length() == expectedBytes)
                && (expectedModified < 0 || file.lastModified() == expectedModified);
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    @Override protected void onStart() {
        super.onStart();
        started = true;
        if (file == null) return;
        openCurrent();
    }

    private void openCurrent() {
        if (!readable()) {
            error(t("Berkas berubah atau akses dicabut. Kembali dan pindai ulang.",
                "File changed or access revoked. Go back and rescan."));
            return;
        }
        if (kind.equals("video") || kind.equals("audio")) {
            openPlayer();
        } else if (stage.getChildCount() == 0) {
            openDocument();
        } else if (animation != null) {
            animation.start();
        }
    }

    private void openDocument() {
        int request = ++loadId;
        status.setText(t("Membuka pratinjau...", "Opening preview..."));
        controls.removeAllViews();
        int pageNumber = pdfPage;
        File target = file;
        String fileKind = kind;
        String fileExt = ext;

        worker.execute(() -> {
            try {
                if (!readable()) throw new IOException();
                if (fileKind.equals("photo")) {
                    loadPhoto(request, target);
                } else if (fileExt.equals("pdf")) {
                    loadPdf(request, target, pageNumber);
                } else if (fileKind.equals("apk")) {
                    loadApk(request, target);
                } else if (fileExt.equals("docx") || fileExt.equals("odt") || fileExt.equals("epub")) {
                    loadOfficeOrEpub(request, target, fileExt);
                } else if (fileExt.equals("zip") || fileExt.equals("jar")) {
                    loadZipEntries(request, target, t("Isi arsip ZIP", "ZIP archive entries"));
                } else if (TEXT_EXTS.contains(fileExt) || looksLikeUtf8Text(target)) {
                    loadTextFile(request, target);
                } else {
                    String mime = guessMime(fileExt);
                    publish(request, () -> showBinarySummary(target, mime));
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                publish(request, () -> error(t(
                    "Pratinjau gagal dibuka. Berkas mungkin rusak, terkunci, atau formatnya belum didukung.",
                    "Preview failed to load. The file may be corrupt, locked, or unsupported.")));
            }
        });
    }

    private void loadPhoto(int request, File target) throws IOException {
        Drawable drawable = null;
        Bitmap fallback = null;
        String meta = readImageMeta(target);
        try {
            drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(target), (decoder, info, src) -> {
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                double ratio = Math.min(1d, Math.min(2400d / Math.max(1, Math.max(w, h)),
                    Math.sqrt(3_500_000d / Math.max(1d, (double) w * h))));
                decoder.setTargetSize(Math.max(1, (int) (w * ratio)), Math.max(1, (int) (h * ratio)));
            });
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            fallback = Thumbnails.decodeSampledBitmap(target.getAbsolutePath(), 1200);
            if (fallback == null) throw new IOException("Decode failed.");
        }
        Drawable finalDrawable = drawable;
        Bitmap finalFallback = fallback;
        publish(request, () -> showImage(finalDrawable, finalFallback, 0, meta));
    }

    private String readImageMeta(File target) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(target.getAbsolutePath(), opts);
        StringBuilder sb = new StringBuilder();
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            sb.append(opts.outWidth).append(" × ").append(opts.outHeight).append(" px");
        }
        try {
            ExifInterface exif = new ExifInterface(target.getAbsolutePath());
            String model = exif.getAttribute(ExifInterface.TAG_MODEL);
            String date = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (model != null && !model.trim().isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(model.trim());
            }
            if (date != null && !date.trim().isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(date.trim());
            }
        } catch (IOException | RuntimeException ignored) { }
        return sb.length() > 0 ? sb.toString() : t("Cubit untuk memperbesar. Geser untuk melihat detail.",
            "Pinch to zoom. Drag to pan.");
    }

    private void loadPdf(int request, File target, int pageNumber) throws IOException {
        try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(fd)) {
            int pages = renderer.getPageCount();
            int safePage = Math.max(0, Math.min(pageNumber, Math.max(0, pages - 1)));
            try (PdfRenderer.Page p = renderer.openPage(safePage)) {
                float scale = Math.min(3f, 1800f / Math.max(1, Math.max(p.getWidth(), p.getHeight())));
                Bitmap image = Bitmap.createBitmap(
                    Math.max(1, Math.round(p.getWidth() * scale)),
                    Math.max(1, Math.round(p.getHeight() * scale)),
                    Bitmap.Config.ARGB_8888);
                image.eraseColor(Color.WHITE);
                p.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                publish(request, () -> {
                    pdfPage = safePage;
                    showImage(null, image, pages, t("Halaman ", "Page ") + (safePage + 1) + t(" dari ", " of ") + pages);
                });
            }
        }
    }

    private void loadApk(int request, File target) {
        PackageManager pm = getPackageManager();
        PackageInfo pkgInfo = pm.getPackageArchiveInfo(target.getAbsolutePath(), PackageManager.GET_PERMISSIONS);
        if (pkgInfo == null || pkgInfo.applicationInfo == null) {
            try {
                loadZipEntries(request, target, t("Isi paket APK", "APK archive entries"));
            } catch (IOException e) {
                publish(request, () -> error(t("Installer APK tidak dapat dibaca. Berkas mungkin rusak.",
                    "APK installer cannot be read. File may be corrupt.")));
            }
            return;
        }
        pkgInfo.applicationInfo.sourceDir = target.getAbsolutePath();
        pkgInfo.applicationInfo.publicSourceDir = target.getAbsolutePath();
        CharSequence labelSeq = pkgInfo.applicationInfo.loadLabel(pm);
        String appName = labelSeq != null && labelSeq.length() > 0 ? labelSeq.toString() : target.getName();
        Drawable icon = null;
        try { icon = pkgInfo.applicationInfo.loadIcon(pm); } catch (RuntimeException ignored) { }

        String pkgName = pkgInfo.packageName;
        String verName = pkgInfo.versionName != null ? pkgInfo.versionName : "-";
        long verCode = pkgInfo.getLongVersionCode();
        int minSdk = pkgInfo.applicationInfo.minSdkVersion;
        int targetSdk = pkgInfo.applicationInfo.targetSdkVersion;
        String[] perms = pkgInfo.requestedPermissions;

        String installedStatus = t("Belum terpasang di perangkat ini", "Not installed on this device");
        try {
            PackageInfo current = pm.getPackageInfo(pkgName, 0);
            long curCode = current.getLongVersionCode();
            String curVer = current.versionName != null ? current.versionName : "-";
            if (curCode > verCode) {
                installedStatus = t("Sudah terpasang versi lebih baru: v", "Newer version installed: v") + curVer + " (" + curCode + ")";
            } else if (curCode == verCode) {
                installedStatus = t("Sudah terpasang versi yang sama: v", "Same version already installed: v") + curVer + " (" + curCode + ")";
            } else {
                installedStatus = t("Terpasang versi lama: v", "Older version installed: v") + curVer + " (" + curCode + ")";
            }
        } catch (PackageManager.NameNotFoundException ignored) { }

        Drawable finalIcon = icon;
        String finalInstalledStatus = installedStatus;
        publish(request, () -> showApkInfo(target, finalIcon, appName, pkgName, verName, verCode, minSdk, targetSdk, finalInstalledStatus, perms));
    }

    private void showApkInfo(File target, Drawable icon, String appName, String pkgName, String verName, long verCode,
                             int minSdk, int targetSdk, String installedStatus, String[] perms) {
        stage.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        LinearLayout body = column();
        body.setPadding(dp(18), dp(18), dp(18), dp(18));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (icon != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(icon);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(52), dp(52));
            ip.setMargins(0, 0, dp(14), 0);
            header.addView(iv, ip);
        }
        LinearLayout titleCol = column();
        TextView appTitle = label(appName, 19, ink);
        appTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        TextView pkgLine = label(pkgName, 13, muted);
        titleCol.addView(appTitle);
        titleCol.addView(pkgLine);
        header.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(header);

        addMetaLine(body, t("Versi installer", "Installer version"), "v" + verName + " (Build " + verCode + ")");
        addMetaLine(body, t("Status di perangkat", "Device status"), installedStatus);
        addMetaLine(body, t("Target Android", "Android target"), "Min SDK " + minSdk + " · Target SDK " + targetSdk);
        addMetaLine(body, t("Lokasi berkas", "File path"), target.getAbsolutePath());

        if (perms != null && perms.length > 0) {
            StringBuilder permList = new StringBuilder();
            int showCount = Math.min(20, perms.length);
            for (int i = 0; i < showCount; i++) {
                String p = perms[i];
                int lastDot = p.lastIndexOf('.');
                permList.append("- ").append(lastDot >= 0 ? p.substring(lastDot + 1) : p);
                if (i + 1 < showCount) permList.append('\n');
            }
            if (perms.length > showCount) {
                permList.append('\n').append(t("...dan ", "...and ")).append(perms.length - showCount)
                    .append(t(" izin lainnya", " more permissions"));
            }
            addMetaLine(body, t("Izin diminta", "Requested permissions") + " (" + perms.length + ")", permList.toString());
        }

        scroll.addView(body);
        stage.addView(scroll);
        status.setText(t("Info paket APK siap diperiksa.", "APK package info ready."));

        controls.removeAllViews();
        controls.addView(pillButton(t("Lihat isi berkas dalam arsip APK", "Inspect entries inside APK archive"),
            paper, ink, line, v -> {
                int req = ++loadId;
                status.setText(t("Membaca entri arsip APK...", "Reading APK archive entries..."));
                worker.execute(() -> {
                    try {
                        loadZipEntries(req, target, t("Isi arsip APK", "APK archive entries"));
                    } catch (IOException e) {
                        publish(req, () -> error(t("Gagal membaca isi arsip APK.", "Failed to read APK archive.")));
                    }
                });
            }));
    }

    private void loadZipEntries(int request, File target, String heading) throws IOException {
        StringBuilder lines = new StringBuilder();
        long uncompressedTotal = 0;
        int total;
        try (ZipFile zip = new ZipFile(target)) {
            total = zip.size();
            Enumeration<? extends ZipEntry> items = zip.entries();
            int shown = 0;
            while (items.hasMoreElements()) {
                ZipEntry entry = items.nextElement();
                if (entry.getSize() > 0) uncompressedTotal += entry.getSize();
                if (shown < 150) {
                    lines.append(entry.getName());
                    if (!entry.isDirectory() && entry.getSize() >= 0) {
                        lines.append(" (").append(Formatter.formatShortFileSize(this, entry.getSize())).append(')');
                    }
                    lines.append('\n');
                    shown++;
                }
            }
        }
        String summary = heading + " · " + Math.min(150, total) + t(" dari ", " of ") + total + t(" entri (", " entries (")
            + Formatter.formatShortFileSize(this, uncompressedTotal) + t(" tak terkompresi)", " uncompressed)");
        publish(request, () -> showText(lines.toString(), summary));
    }

    private void loadOfficeOrEpub(int request, File target, String fileExt) throws IOException {
        StringBuilder text = new StringBuilder();
        try (ZipFile zip = new ZipFile(target)) {
            if (fileExt.equals("docx")) {
                ZipEntry doc = zip.getEntry("word/document.xml");
                if (doc == null) { loadZipEntries(request, target, "DOCX"); return; }
                extractXmlText(zip.getInputStream(doc), text, "p", "br", "tab");
            } else if (fileExt.equals("odt")) {
                ZipEntry doc = zip.getEntry("content.xml");
                if (doc == null) { loadZipEntries(request, target, "ODT"); return; }
                extractXmlText(zip.getInputStream(doc), text, "p", "h", "line-break");
            } else {
                Enumeration<? extends ZipEntry> items = zip.entries();
                while (items.hasMoreElements() && text.length() < 16384) {
                    ZipEntry e = items.nextElement();
                    String name = e.getName().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm")) {
                        extractXmlText(zip.getInputStream(e), text, "p", "div", "br");
                        text.append('\n');
                    }
                }
                if (text.length() == 0) { loadZipEntries(request, target, "EPUB"); return; }
            }
        } catch (XmlPullParserException e) {
            loadZipEntries(request, target, t("Isi arsip dokumen", "Document archive"));
            return;
        }
        String content = text.toString().trim();
        publish(request, () -> showText(
            content.isEmpty() ? t("(Dokumen tidak berisi teks yang dapat diekstrak)", "(Document has no extractable text)") : content,
            t("Pratinjau teks ", "Text preview ") + fileExt.toUpperCase(Locale.ROOT) + t(" (maks. 16.384 karakter)", " (first 16,384 chars)")));
    }

    private static void extractXmlText(InputStream input, StringBuilder out, String... breakTags)
            throws XmlPullParserException, IOException {
        Set<String> breaks = new HashSet<>(Arrays.asList(breakTags));
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(input, StandardCharsets.UTF_8.name());
        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT && out.length() < 16384) {
            if (event == XmlPullParser.TEXT) {
                String str = parser.getText();
                if (str != null) out.append(str);
            } else if (event == XmlPullParser.END_TAG && breaks.contains(parser.getName())) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
            }
            event = parser.next();
        }
    }

    private static boolean looksLikeUtf8Text(File target) {
        if (target.length() == 0 || target.length() > 2 * 1024 * 1024L) return false;
        byte[] sample = new byte[1024];
        int n;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(target.toPath()))) {
            n = in.read(sample);
        } catch (IOException e) {
            return false;
        }
        if (n <= 0) return false;
        int printable = 0;
        for (int i = 0; i < n; i++) {
            int b = sample[i] & 0xff;
            if (b == 0) return false;
            if (b >= 32 || b == '\n' || b == '\r' || b == '\t') printable++;
        }
        return printable * 10 >= n * 9;
    }

    private void loadTextFile(int request, File target) throws IOException {
        char[] buffer = new char[16385];
        int n = 0;
        try (Reader reader = new InputStreamReader(Files.newInputStream(target.toPath()), StandardCharsets.UTF_8)) {
            int read;
            while (n < buffer.length && (read = reader.read(buffer, n, buffer.length - n)) != -1) n += read;
        }
        String text = new String(buffer, 0, Math.min(16384, n));
        boolean clipped = n > 16384;
        publish(request, () -> showText(text,
            clipped ? t("16.384 karakter pertama (UTF-8)", "First 16,384 characters (UTF-8)") : t("Teks UTF-8", "UTF-8 text")));
    }

    private void showBinarySummary(File target, String mime) {
        stage.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        LinearLayout body = column();
        body.setPadding(dp(18), dp(20), dp(18), dp(20));

        TextView heading = label(t("Pratinjau langsung belum tersedia", "Built-in preview unavailable"), 18, ink);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        body.addView(heading);
        TextView note = label(t(
            "Gunakan tombol Buka di app lain di bawah untuk memeriksa berkas ini di aplikasi khusus.",
            "Use Open in other app below to inspect this file with a dedicated viewer."), 14, muted);
        note.setPadding(0, dp(6), 0, dp(14));
        body.addView(note);

        addMetaLine(body, t("Nama berkas", "File name"), target.getName());
        addMetaLine(body, t("Ukuran", "Size"), Formatter.formatFileSize(this, target.length()));
        addMetaLine(body, t("Tipe MIME", "MIME type"), mime);
        addMetaLine(body, t("Lokasi", "Path"), target.getAbsolutePath());

        scroll.addView(body);
        stage.addView(scroll);
        status.setText((ext.isEmpty() ? t("Format biner", "Binary format") : ext.toUpperCase(Locale.ROOT))
            + t(" siap dibuka di aplikasi lain.", " ready to open in another app."));
    }

    private void addMetaLine(LinearLayout parent, String key, String value) {
        LinearLayout row = column();
        row.setPadding(0, dp(8), 0, dp(8));
        TextView k = label(key, 12, muted);
        TextView v = label(value, 14, ink);
        v.setTextIsSelectable(true);
        row.addView(k);
        row.addView(v);
        parent.addView(row);
        View div = new View(this);
        div.setBackgroundColor(line);
        parent.addView(div, new LinearLayout.LayoutParams(-1, dp(1)));
    }

    private void publish(int request, Runnable paint) {
        runOnUiThread(() -> { if (!isDestroyed() && !isFinishing() && request == loadId) paint.run(); });
    }

    private void showImage(Drawable drawable, Bitmap bitmap, int pages, String description) {
        stage.removeAllViews();
        ZoomImage image = new ZoomImage(this);
        image.setContentDescription(pages == 0 ? t("Pratinjau foto", "Photo preview") : t("Pratinjau halaman PDF", "PDF page preview"));
        if (drawable != null) image.setImageDrawable(drawable); else image.setImageBitmap(bitmap);
        if (drawable instanceof Animatable) {
            animation = (Animatable) drawable;
            if (started) animation.start();
        }
        stage.addView(image);
        image.post(image::update);

        controls.removeAllViews();
        LinearLayout zoom = new LinearLayout(this);
        addAction(zoom, t("Perkecil", "Zoom out"), v -> image.zoomBy(.5f));
        addAction(zoom, t("Perbesar", "Zoom in"), v -> image.zoomBy(2f));
        addAction(zoom, t("Putar 90°", "Rotate 90°"), v -> image.rotate90());
        addAction(zoom, "Reset", v -> image.resetView());
        controls.addView(zoom);

        if (pages > 0) {
            status.setText(description);
            LinearLayout nav = new LinearLayout(this);
            addAction(nav, t("Hal. Sebelumnya", "Prev Page"), v -> { pdfPage--; openDocument(); }).setEnabled(pdfPage > 0);
            addAction(nav, t("Hal. Berikutnya", "Next Page"), v -> { pdfPage++; openDocument(); }).setEnabled(pdfPage + 1 < pages);
            controls.addView(nav);
        } else {
            status.setText(description);
        }
    }

    private void showText(String content, String description) {
        stage.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        TextView text = label(content.isEmpty() ? t("Berkas kosong", "Empty file") : content, 14, ink);
        text.setTypeface(android.graphics.Typeface.MONOSPACE);
        text.setTextIsSelectable(true);
        text.setPadding(dp(18), dp(18), dp(18), dp(18));
        scroll.addView(text);
        stage.addView(scroll);
        status.setText(description);
    }

    private void openPlayer() {
        stage.removeAllViews();
        controls.removeAllViews();
        prepared = false;
        int request = ++loadId;
        boolean audio = kind.equals("audio");
        File target = file;

        if (!audio) {
            videoSurface = new SurfaceView(this);
            stage.addView(videoSurface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            videoPoster = new ImageView(this);
            videoPoster.setScaleType(ImageView.ScaleType.FIT_CENTER);
            stage.addView(videoPoster, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        } else {
            videoSurface = null;
            videoPoster = null;
        }

        status.setText(audio ? t("Memuat audio...", "Loading audio...") : t("Memuat video...", "Loading video..."));
        seek = new SeekBar(this);
        seek.setContentDescription(t("Posisi pemutaran", "Playback position"));
        seek.setEnabled(false);
        controls.addView(seek);

        LinearLayout transport = new LinearLayout(this);
        Button rewindBtn = addAction(transport, t("-10 dtk", "-10s"), v -> seekDelta(-10_000));
        rewindBtn.setEnabled(false);
        playBtn = addAction(transport, t("Putar", "Play"), v -> togglePlay());
        playBtn.setEnabled(false);
        Button forwardBtn = addAction(transport, t("+10 dtk", "+10s"), v -> seekDelta(10_000));
        forwardBtn.setEnabled(false);
        muteBtn = addAction(transport, mutedAudio ? t("Suara mati", "Muted") : t("Bisu", "Mute"), v -> toggleMute());
        muteBtn.setEnabled(false);
        controls.addView(transport);

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            public void onStopTrackingTouch(SeekBar s) {
                seeking = false;
                if (prepared && player != null) player.seekTo(s.getProgress());
            }
            public void onProgressChanged(SeekBar s, int value, boolean user) {
                if (user && prepared && player != null) {
                    status.setText(clock(value) + " / " + clock(player.getDuration()));
                    if (!seeking) player.seekTo(value);
                }
            }
        });

        worker.execute(() -> loadMediaMetaAndPoster(request, target, audio));

        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(audio ? C.AUDIO_CONTENT_TYPE_MUSIC : C.AUDIO_CONTENT_TYPE_MOVIE)
            .build();
        ExoPlayer exo = new ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build();
        player = exo;
        if (videoSurface != null) exo.setVideoSurfaceView(videoSurface);

        exo.addListener(new Player.Listener() {
            @Override public void onVideoSizeChanged(VideoSize size) {
                if (player != exo || size.width <= 0 || size.height <= 0) return;
                videoW = size.width;
                videoH = size.height;
                videoRatio = size.pixelWidthHeightRatio > 0 ? size.pixelWidthHeightRatio : 1f;
                fitVideoSurface();
            }

            @Override public void onRenderedFirstFrame() {
                if (player == exo && videoPoster != null) videoPoster.setVisibility(View.GONE);
            }

            @Override public void onPlaybackStateChanged(int state) {
                if (player != exo) return;
                if (state == Player.STATE_READY) {
                    boolean firstReady = !prepared;
                    prepared = true;
                    long duration = Math.max(0L, exo.getDuration());
                    seek.setMax((int) Math.min(Integer.MAX_VALUE, duration));
                    seek.setEnabled(duration > 0);
                    playBtn.setEnabled(true);
                    rewindBtn.setEnabled(duration > 0);
                    forwardBtn.setEnabled(duration > 0);
                    muteBtn.setEnabled(true);
                    applyVolume();
                    if (firstReady && position > 0 && duration > 0) {
                        exo.seekTo(Math.min(position, duration));
                    }
                    if (autoStartPending) {
                        autoStartPending = false;
                        exo.setPlayWhenReady(true);
                    }
                    timer.removeCallbacks(tick);
                    tick.run();
                } else if (state == Player.STATE_ENDED) {
                    position = 0;
                    exo.setPlayWhenReady(false);
                    exo.seekTo(0);
                    playBtn.setText(t("Putar", "Play"));
                    timer.removeCallbacks(tick);
                    tick.run();
                }
            }

            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (player != exo) return;
                playBtn.setText(isPlaying ? t("Jeda", "Pause") : t("Putar", "Play"));
                if (isPlaying && videoPoster != null) videoPoster.setVisibility(View.GONE);
                timer.removeCallbacks(tick);
                if (isPlaying) timer.post(tick);
            }

            @Override public void onPlayerError(PlaybackException error) {
                if (player != exo) return;
                releasePlayer();
                if (videoPoster != null && videoPoster.getDrawable() != null) {
                    videoPoster.setVisibility(View.VISIBLE);
                }
                controls.removeAllViews();
                status.setText(t(
                    "Pemutar bawaan tidak mendukung codec berkas ini. Buka dengan pemutar lain di bawah.",
                    "Built-in player cannot decode this codec. Open in another player below."));
            }
        });

        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)));
        exo.prepare();
    }

    private void fitVideoSurface() {
        if (videoSurface == null || videoW <= 0 || videoH <= 0) return;
        int sw = stage.getWidth(), sh = stage.getHeight();
        if (sw <= 0 || sh <= 0) return;
        float videoAspect = (videoW * videoRatio) / videoH;
        float stageAspect = sw / (float) sh;
        int w = sw, h = sh;
        if (videoAspect > stageAspect) h = Math.max(1, Math.round(sw / videoAspect));
        else w = Math.max(1, Math.round(sh * videoAspect));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoSurface.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            lp.gravity = Gravity.CENTER;
            videoSurface.setLayoutParams(lp);
        }
    }

    private void loadMediaMetaAndPoster(int request, File target, boolean audio) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(target.getAbsolutePath());
            String title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            String artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            String wStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String hStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            String bitrateStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);

            Bitmap poster = null;
            if (!audio) {
                try {
                    poster = Build.VERSION.SDK_INT >= 27
                        ? mmr.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1080, 1080)
                        : mmr.getFrameAtTime(0);
                } catch (RuntimeException ignored) { }
            } else {
                byte[] art = mmr.getEmbeddedPicture();
                if (art != null) poster = BitmapFactory.decodeByteArray(art, 0, art.length);
            }

            Bitmap finalPoster = poster;
            String infoLine = formatMediaSummary(wStr, hStr, durStr, bitrateStr);
            publish(request, () -> {
                if (audio) {
                    buildAudioStageCard(finalPoster,
                        title != null && !title.trim().isEmpty() ? title.trim() : target.getName(),
                        artist != null && !artist.trim().isEmpty() ? artist.trim() : t("Audio lokal", "Local audio"),
                        infoLine);
                } else if (videoPoster != null && finalPoster != null && (player == null || !player.isPlaying())) {
                    videoPoster.setImageBitmap(finalPoster);
                }
            });
        } catch (RuntimeException ignored) {
            if (audio) {
                publish(request, () -> buildAudioStageCard(null, target.getName(), t("Audio lokal", "Local audio"), ""));
            }
        } finally {
            try { mmr.release(); } catch (IOException | RuntimeException ignored) { }
        }
    }

    private String formatMediaSummary(String w, String h, String durMs, String bitrate) {
        StringBuilder sb = new StringBuilder();
        if (w != null && h != null) sb.append(w).append(" × ").append(h);
        if (durMs != null) {
            try {
                long ms = Long.parseLong(durMs);
                if (sb.length() > 0) sb.append(" · ");
                sb.append(clock(ms));
            } catch (NumberFormatException ignored) { }
        }
        if (bitrate != null) {
            try {
                int kbps = Integer.parseInt(bitrate) / 1000;
                if (kbps > 0) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(kbps).append(" kbps");
                }
            } catch (NumberFormatException ignored) { }
        }
        return sb.toString();
    }

    private void buildAudioStageCard(Bitmap art, String title, String artist, String meta) {
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(24), dp(24), dp(24), dp(24));
        if (art != null) {
            ImageView cover = new ImageView(this);
            cover.setImageBitmap(art);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(160), dp(160));
            cp.setMargins(0, 0, 0, dp(16));
            card.addView(cover, cp);
        }
        TextView tv = label(title, 18, Color.WHITE);
        tv.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        card.addView(tv);
        TextView a = label(artist, 14, 0xffd1dfd2);
        a.setGravity(Gravity.CENTER);
        a.setPadding(0, dp(4), 0, 0);
        card.addView(a);
        if (!meta.isEmpty()) {
            TextView m = label(meta, 13, 0xffb7cbb8);
            m.setGravity(Gravity.CENTER);
            m.setPadding(0, dp(8), 0, 0);
            card.addView(m);
        }
        stage.addView(card, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    }

    private void togglePlay() {
        if (!prepared || player == null) return;
        if (player.isPlaying()) {
            player.pause();
        } else {
            if (videoPoster != null) videoPoster.setVisibility(View.GONE);
            player.play();
        }
    }

    private void seekDelta(long deltaMs) {
        if (!prepared || player == null) return;
        long dur = Math.max(0L, player.getDuration());
        long next = Math.max(0L, Math.min(dur, player.getCurrentPosition() + deltaMs));
        player.seekTo(next);
        seek.setProgress((int) Math.min(Integer.MAX_VALUE, next));
        status.setText(clock(next) + " / " + clock(dur));
    }

    private void toggleMute() {
        mutedAudio = !mutedAudio;
        applyVolume();
        if (muteBtn != null) muteBtn.setText(mutedAudio ? t("Suara mati", "Muted") : t("Bisu", "Mute"));
    }

    private void applyVolume() {
        if (player == null) return;
        player.setVolume(mutedAudio ? 0f : 1f);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player == null || !prepared) return;
            if (!seeking) {
                long current = Math.max(0L, player.getCurrentPosition());
                long dur = Math.max(0L, player.getDuration());
                int progress = (int) Math.min(Integer.MAX_VALUE, current);
                if (seek.getProgress() != progress) seek.setProgress(progress);
                String time = clock(current) + " / " + clock(dur);
                if (!time.contentEquals(status.getText())) status.setText(time);
            }
            if (player.isPlaying()) timer.postDelayed(this, 400);
        }
    };

    private static String clock(long ms) {
        long s = Math.max(0L, ms) / 1000L;
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
            : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    private void releasePlayer() {
        timer.removeCallbacks(tick);
        if (player != null) {
            ExoPlayer old = player;
            player = null;
            if (prepared) position = Math.max(0L, old.getCurrentPosition());
            prepared = false;
            seeking = false;
            old.release();
        }
    }

    private String guessMime(String extension) {
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return mime != null ? mime : "application/octet-stream";
    }

    private void copyPath() {
        if (file == null) return;
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("path", file.getAbsolutePath()));
            Toast.makeText(this, t("Jalur berkas disalin.", "File path copied."), Toast.LENGTH_SHORT).show();
        }
    }

    private void openElsewhere() {
        if (!readable()) {
            error(t("Berkas berubah atau tidak dapat dibaca. Pindai ulang.", "File changed or unreadable. Rescan."));
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".preview", file);
            Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, guessMime(ext))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(view, t("Buka berkas dengan", "Open file with")));
        } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            Toast.makeText(this, t("Aplikasi pembaca belum tersedia.", "No viewer app available."), Toast.LENGTH_LONG).show();
        }
    }

    private void shareFile() {
        if (!readable()) {
            error(t("Berkas berubah atau tidak dapat dibaca. Pindai ulang.", "File changed or unreadable. Rescan."));
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".preview", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                .setType(guessMime(ext))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, t("Bagikan berkas", "Share file")));
        } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            Toast.makeText(this, t("Tidak ada aplikasi untuk membagikan berkas.", "No sharing app available."), Toast.LENGTH_LONG).show();
        }
    }

    private void error(String reason) {
        stage.removeAllViews();
        controls.removeAllViews();
        centered(t("Pratinjau tidak tersedia", "Preview unavailable"));
        status.setText(reason);
    }

    private void centered(String value) {
        TextView tv = label(value, 18, Color.WHITE);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(20), dp(20), dp(20), dp(20));
        stage.addView(tv);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView label(String value, int sp, int color) {
        TextView tv = new TextView(this);
        tv.setTextSize(sp);
        tv.setTextColor(color);
        tv.setText(value);
        return tv;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    private Button pillButton(String text, int bg, int fg, int stroke, View.OnClickListener action) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        styleButton(b, bg, fg, stroke);
        b.setOnClickListener(action);
        return b;
    }

    private void styleButton(Button b, int bg, int fg, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(bg);
        shape.setCornerRadius(dp(10));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        b.setBackground(shape);
        b.setTextColor(fg);
    }

    private Button addAction(LinearLayout row, String label, View.OnClickListener action) {
        Button b = pillButton(label, paper, ink, line, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(2), dp(4), dp(2), 0);
        row.addView(b, lp);
        return b;
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", pdfPage);
        out.putLong("position", prepared && player != null ? player.getCurrentPosition() : position);
        out.putBoolean("muted", mutedAudio);
    }

    @Override protected void onPause() {
        if (player != null && player.isPlaying()) player.pause();
        super.onPause();
    }

    @Override protected void onStop() {
        started = false;
        releasePlayer();
        if (animation != null) animation.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        loadId++;
        worker.shutdownNow();
        releasePlayer();
        super.onDestroy();
    }
}
