package id.lega.storage;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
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
import android.media.MediaPlayer;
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
import android.widget.VideoView;

import androidx.core.content.FileProvider;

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
import java.util.Collections;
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
    private boolean darkTheme;

    private File file;
    private long expectedBytes, expectedModified;
    private int revision = -1, fileId = -1;
    private String kind, ext;

    private TextView titleView, subView, status;
    private FrameLayout stage;
    private LinearLayout controls, triageRow, navRow;
    private Button protectBtn, selectBtn, prevBtn, nextBtn, openOtherBtn;

    private VideoView player;
    private MediaPlayer activeMediaPlayer;
    private ImageView videoPoster;
    private SeekBar seek;
    private Button playBtn, muteBtn;
    private int position, pdfPage, loadId;
    private boolean prepared, seeking, started, mutedAudio, autoStartPending;
    private Animatable animation;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        applyThemePalette();

        String path = getIntent().getStringExtra("path");
        expectedBytes = getIntent().getLongExtra("bytes", -1);
        expectedModified = getIntent().getLongExtra("modified", -1);
        revision = getIntent().getIntExtra("revision", -1);
        fileId = getIntent().getIntExtra("id", -1);

        if (saved != null) {
            position = saved.getInt("position");
            pdfPage = saved.getInt("page");
            mutedAudio = saved.getBoolean("muted");
        }
        if (path == null) { finish(); return; }

        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        buildLayout();
        bindFile(new File(path), expectedBytes, expectedModified, fileId, saved == null);
    }

    private void applyThemePalette() {
        darkTheme = "dark".equals(getSharedPreferences("local", MODE_PRIVATE).getString("theme", "light"));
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

        Button backBtn = pillButton("Kembali", surface, ink, line, v -> finish());
        head.addView(backBtn);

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

        Button shareBtn = pillButton("Bagikan", surface, ink, line, v -> shareFile());
        head.addView(shareBtn);

        stage = new FrameLayout(this);
        stage.setBackgroundColor(darkStage);
        base.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout foot = column();
        foot.setBackgroundColor(surface);
        foot.setPadding(dp(14), dp(10), dp(14), dp(12));
        View divider = new View(this);
        divider.setBackgroundColor(line);
        base.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        base.addView(foot);

        status = label("Membuka pratinjau...", 13, muted);
        status.setPadding(0, 0, 0, dp(6));
        foot.addView(status);

        controls = column();
        foot.addView(controls);

        triageRow = new LinearLayout(this);
        triageRow.setPadding(0, dp(6), 0, 0);
        protectBtn = pillButton("Lindungi", surface, ink, line, v -> onToggleProtect());
        selectBtn = pillButton("Pilih hapus", forest, Color.WHITE, 0, v -> onToggleSelect());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1);
        half.setMargins(0, 0, dp(6), 0);
        triageRow.addView(protectBtn, half);
        triageRow.addView(selectBtn, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(triageRow);

        navRow = new LinearLayout(this);
        navRow.setPadding(0, dp(6), 0, 0);
        prevBtn = pillButton("Sebelumnya", surface, ink, line, v -> stepQueue(-1));
        nextBtn = pillButton("Berikutnya", surface, ink, line, v -> stepQueue(1));
        LinearLayout.LayoutParams navHalf = new LinearLayout.LayoutParams(0, -2, 1);
        navHalf.setMargins(0, 0, dp(6), 0);
        navRow.addView(prevBtn, navHalf);
        navRow.addView(nextBtn, new LinearLayout.LayoutParams(0, -2, 1));
        foot.addView(navRow);

        openOtherBtn = pillButton("Buka dengan aplikasi lain", paper, ink, line, v -> openElsewhere());
        LinearLayout.LayoutParams full = new LinearLayout.LayoutParams(-1, -2);
        full.setMargins(0, dp(6), 0, 0);
        foot.addView(openOtherBtn, full);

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
            subView.setText((cursor + 1) + " dari " + total + " · " + sizeText);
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
        protectBtn.setText(locked ? "Dilindungi" : "Lindungi");
        styleButton(protectBtn, locked ? lime : surface, locked ? limeInk : ink, locked ? 0 : line);

        selectBtn.setEnabled(!locked);
        if (locked) {
            selectBtn.setText("Terkunci");
            styleButton(selectBtn, paper, muted, line);
        } else if (selected) {
            selectBtn.setText("Dipilih hapus");
            styleButton(selectBtn, danger, Color.WHITE, 0);
        } else {
            selectBtn.setText("Pilih hapus");
            styleButton(selectBtn, forest, Color.WHITE, 0);
        }
    }

    private void onToggleProtect() {
        if (!PreviewSession.matches(revision) || fileId < 0) return;
        boolean locked = PreviewSession.toggleProtect(revision, fileId);
        updateTriageButtons();
        Toast.makeText(this, locked ? "Berkas dilindungi." : "Perlindungan dilepas.", Toast.LENGTH_SHORT).show();
    }

    private void onToggleSelect() {
        if (!PreviewSession.matches(revision) || fileId < 0) return;
        boolean wasSelected = PreviewSession.isSelected(revision, fileId);
        boolean nowSelected = PreviewSession.toggleSelect(revision, fileId);
        if (!wasSelected && !nowSelected && PreviewSession.selectedCount() >= 100) {
            Toast.makeText(this, "Maksimal 100 berkas dipilih sekaligus.", Toast.LENGTH_SHORT).show();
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
            error("Berkas berubah atau akses dicabut. Kembali dan pindai ulang.");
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
        status.setText("Membuka pratinjau...");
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
                    loadZipEntries(request, target, "Isi arsip ZIP");
                } else if (TEXT_EXTS.contains(fileExt) || looksLikeUtf8Text(target)) {
                    loadTextFile(request, target);
                } else {
                    String mime = guessMime(fileExt);
                    publish(request, () -> showBinarySummary(target, mime));
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                publish(request, () -> error("Pratinjau gagal dibuka. Berkas mungkin rusak, terkunci, atau formatnya belum didukung."));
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
            if (fallback == null) throw new IOException("Decode foto gagal.");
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
        return sb.length() > 0 ? sb.toString() : "Cubit untuk memperbesar. Geser untuk melihat detail.";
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
                    showImage(null, image, pages, "Halaman " + (safePage + 1) + " dari " + pages);
                });
            }
        }
    }

    private void loadApk(int request, File target) {
        PackageManager pm = getPackageManager();
        PackageInfo pkgInfo = pm.getPackageArchiveInfo(target.getAbsolutePath(), PackageManager.GET_PERMISSIONS);
        if (pkgInfo == null || pkgInfo.applicationInfo == null) {
            try {
                loadZipEntries(request, target, "Isi paket APK");
            } catch (IOException e) {
                publish(request, () -> error("Installer APK tidak dapat dibaca. Berkas mungkin rusak."));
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

        String installedStatus = "Belum terpasang di perangkat ini";
        try {
            PackageInfo current = pm.getPackageInfo(pkgName, 0);
            long curCode = current.getLongVersionCode();
            String curVer = current.versionName != null ? current.versionName : "-";
            if (curCode > verCode) {
                installedStatus = "Sudah terpasang versi lebih baru: v" + curVer + " (" + curCode + ")";
            } else if (curCode == verCode) {
                installedStatus = "Sudah terpasang versi yang sama: v" + curVer + " (" + curCode + ")";
            } else {
                installedStatus = "Terpasang versi lama: v" + curVer + " (" + curCode + ")";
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

        addMetaLine(body, "Versi installer", "v" + verName + " (Build " + verCode + ")");
        addMetaLine(body, "Status di perangkat", installedStatus);
        addMetaLine(body, "Target Android", "Min SDK " + minSdk + " · Target SDK " + targetSdk);
        addMetaLine(body, "Lokasi berkas", target.getAbsolutePath());

        if (perms != null && perms.length > 0) {
            StringBuilder permList = new StringBuilder();
            int showCount = Math.min(20, perms.length);
            for (int i = 0; i < showCount; i++) {
                String p = perms[i];
                int lastDot = p.lastIndexOf('.');
                permList.append("- ").append(lastDot >= 0 ? p.substring(lastDot + 1) : p);
                if (i + 1 < showCount) permList.append('\n');
            }
            if (perms.length > showCount) permList.append("\n...dan ").append(perms.length - showCount).append(" izin lainnya");
            addMetaLine(body, "Izin diminta (" + perms.length + ")", permList.toString());
        }

        scroll.addView(body);
        stage.addView(scroll);
        status.setText("Info paket APK siap diperiksa.");

        controls.removeAllViews();
        controls.addView(pillButton("Lihat isi berkas dalam arsip APK", paper, ink, line, v -> {
            int req = ++loadId;
            status.setText("Membaca entri arsip APK...");
            worker.execute(() -> {
                try {
                    loadZipEntries(req, target, "Isi arsip APK");
                } catch (IOException e) {
                    publish(req, () -> error("Gagal membaca isi arsip APK."));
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
        String summary = heading + " · " + Math.min(150, total) + " dari " + total + " entri ("
            + Formatter.formatShortFileSize(this, uncompressedTotal) + " tak terkompresi)";
        publish(request, () -> showText(lines.toString(), summary));
    }

    private void loadOfficeOrEpub(int request, File target, String fileExt) throws IOException {
        StringBuilder text = new StringBuilder();
        try (ZipFile zip = new ZipFile(target)) {
            if (fileExt.equals("docx")) {
                ZipEntry doc = zip.getEntry("word/document.xml");
                if (doc == null) { loadZipEntries(request, target, "Isi berkas DOCX"); return; }
                extractXmlText(zip.getInputStream(doc), text, "p", "br", "tab");
            } else if (fileExt.equals("odt")) {
                ZipEntry doc = zip.getEntry("content.xml");
                if (doc == null) { loadZipEntries(request, target, "Isi berkas ODT"); return; }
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
                if (text.length() == 0) { loadZipEntries(request, target, "Isi berkas EPUB"); return; }
            }
        } catch (XmlPullParserException e) {
            loadZipEntries(request, target, "Isi arsip dokumen");
            return;
        }
        String content = text.toString().trim();
        publish(request, () -> showText(content.isEmpty() ? "(Dokumen tidak berisi teks yang dapat diekstrak)" : content,
            "Pratinjau teks " + fileExt.toUpperCase(Locale.ROOT) + " (maks. 16.384 karakter)"));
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
                String t = parser.getText();
                if (t != null) out.append(t);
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
        publish(request, () -> showText(text, clipped ? "16.384 karakter pertama (UTF-8)" : "Teks UTF-8"));
    }

    private void showBinarySummary(File target, String mime) {
        stage.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        LinearLayout body = column();
        body.setPadding(dp(18), dp(20), dp(18), dp(20));

        TextView heading = label("Pratinjau langsung belum tersedia", 18, ink);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        body.addView(heading);
        TextView note = label("Gunakan tombol Buka dengan aplikasi lain di bawah untuk memeriksa berkas ini di aplikasi khusus.", 14, muted);
        note.setPadding(0, dp(6), 0, dp(14));
        body.addView(note);

        addMetaLine(body, "Nama berkas", target.getName());
        addMetaLine(body, "Ukuran", Formatter.formatFileSize(this, target.length()));
        addMetaLine(body, "Tipe MIME", mime);
        addMetaLine(body, "Lokasi", target.getAbsolutePath());

        scroll.addView(body);
        stage.addView(scroll);
        status.setText("Format " + (ext.isEmpty() ? "biner" : ext.toUpperCase(Locale.ROOT)) + " siap dibuka dengan aplikasi lain.");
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
        image.setContentDescription(pages == 0 ? "Pratinjau foto" : "Pratinjau halaman PDF");
        if (drawable != null) image.setImageDrawable(drawable); else image.setImageBitmap(bitmap);
        if (drawable instanceof Animatable) {
            animation = (Animatable) drawable;
            if (started) animation.start();
        }
        stage.addView(image);
        image.post(image::update);

        controls.removeAllViews();
        LinearLayout zoom = new LinearLayout(this);
        addAction(zoom, "Perkecil", v -> image.zoomBy(.5f));
        addAction(zoom, "Perbesar", v -> image.zoomBy(2f));
        addAction(zoom, "Putar 90°", v -> image.rotate90());
        addAction(zoom, "Reset", v -> image.resetView());
        controls.addView(zoom);

        if (pages > 0) {
            status.setText(description);
            LinearLayout nav = new LinearLayout(this);
            addAction(nav, "Hal. Sebelumnya", v -> { pdfPage--; openDocument(); }).setEnabled(pdfPage > 0);
            addAction(nav, "Hal. Berikutnya", v -> { pdfPage++; openDocument(); }).setEnabled(pdfPage + 1 < pages);
            controls.addView(nav);
        } else {
            status.setText(description);
        }
    }

    private void showText(String content, String description) {
        stage.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(surface);
        TextView text = label(content.isEmpty() ? "Berkas kosong" : content, 14, ink);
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
        activeMediaPlayer = null;
        int request = ++loadId;
        boolean audio = kind.equals("audio");
        File target = file;

        VideoView video = new VideoView(this);
        player = video;
        stage.addView(video, new FrameLayout.LayoutParams(audio ? 1 : -1, audio ? 1 : -1, Gravity.CENTER));

        if (!audio) {
            videoPoster = new ImageView(this);
            videoPoster.setScaleType(ImageView.ScaleType.FIT_CENTER);
            stage.addView(videoPoster, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        } else {
            videoPoster = null;
        }

        status.setText("Memuat " + (audio ? "audio" : "video") + "...");
        seek = new SeekBar(this);
        seek.setContentDescription("Posisi pemutaran");
        seek.setEnabled(false);
        controls.addView(seek);

        LinearLayout transport = new LinearLayout(this);
        Button rewindBtn = addAction(transport, "-10 dtk", v -> seekDelta(-10_000));
        rewindBtn.setEnabled(false);
        playBtn = addAction(transport, "Putar", v -> togglePlay());
        playBtn.setEnabled(false);
        Button forwardBtn = addAction(transport, "+10 dtk", v -> seekDelta(10_000));
        forwardBtn.setEnabled(false);
        muteBtn = addAction(transport, mutedAudio ? "Suara mati" : "Bisu", v -> toggleMute());
        muteBtn.setEnabled(false);
        controls.addView(transport);

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) { seeking = true; }
            public void onStopTrackingTouch(SeekBar s) { seeking = false; if (prepared) video.seekTo(s.getProgress()); }
            public void onProgressChanged(SeekBar s, int value, boolean user) {
                if (user && prepared) {
                    status.setText(clock(value) + " / " + clock(video.getDuration()));
                    if (!seeking) video.seekTo(value);
                }
            }
        });

        worker.execute(() -> loadMediaMetaAndPoster(request, target, audio));

        video.setAudioFocusRequest(AudioManager.AUDIOFOCUS_GAIN);
        video.setOnPreparedListener(mp -> {
            if (player != video) return;
            activeMediaPlayer = mp;
            applyVolume();
            prepared = true;
            int duration = Math.max(0, video.getDuration());
            seek.setMax(duration);
            seek.setEnabled(duration > 0);
            playBtn.setEnabled(true);
            rewindBtn.setEnabled(duration > 0);
            forwardBtn.setEnabled(duration > 0);
            muteBtn.setEnabled(true);

            mp.setOnInfoListener((m, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && videoPoster != null) {
                    videoPoster.setVisibility(View.GONE);
                }
                return false;
            });
            mp.setOnSeekCompleteListener(ignored -> {
                if (player == video) { timer.removeCallbacks(tick); tick.run(); }
            });
            video.seekTo(Math.min(position, duration));
            if (autoStartPending) {
                autoStartPending = false;
                if (videoPoster != null) videoPoster.setVisibility(View.GONE);
                video.start();
                playBtn.setText("Jeda");
            }
            timer.removeCallbacks(tick);
            tick.run();
        });

        video.setOnCompletionListener(mp -> {
            if (player == video) {
                position = 0;
                video.seekTo(0);
                playBtn.setText("Putar");
                timer.removeCallbacks(tick);
                tick.run();
            }
        });

        video.setOnErrorListener((mp, what, extra) -> {
            if (player == video) {
                releasePlayer();
                if (videoPoster != null && videoPoster.getDrawable() != null) {
                    videoPoster.setVisibility(View.VISIBLE);
                }
                controls.removeAllViews();
                status.setText("Pemutar bawaan tidak mendukung codec ini. Buka dengan pemutar lain di bawah.");
            }
            return true;
        });

        // Uri.fromFile preserves '#', '%', and spaces safely without Uri.parse truncation.
        video.setVideoURI(Uri.fromFile(file));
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
                        artist != null && !artist.trim().isEmpty() ? artist.trim() : "Audio lokal",
                        infoLine);
                } else if (videoPoster != null && finalPoster != null && (player == null || !player.isPlaying())) {
                    videoPoster.setImageBitmap(finalPoster);
                }
            });
        } catch (RuntimeException ignored) {
            if (audio) {
                publish(request, () -> buildAudioStageCard(null, target.getName(), "Audio lokal", ""));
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
                int ms = Integer.parseInt(durMs);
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
        TextView t = label(title, 18, Color.WHITE);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        card.addView(t);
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
            playBtn.setText("Putar");
        } else {
            if (videoPoster != null) videoPoster.setVisibility(View.GONE);
            player.start();
            playBtn.setText("Jeda");
        }
        timer.removeCallbacks(tick);
        timer.postDelayed(tick, 200);
    }

    private void seekDelta(int deltaMs) {
        if (!prepared || player == null) return;
        int dur = Math.max(0, player.getDuration());
        int next = Math.max(0, Math.min(dur, player.getCurrentPosition() + deltaMs));
        player.seekTo(next);
        seek.setProgress(next);
        status.setText(clock(next) + " / " + clock(dur));
    }

    private void toggleMute() {
        mutedAudio = !mutedAudio;
        applyVolume();
        if (muteBtn != null) muteBtn.setText(mutedAudio ? "Suara mati" : "Bisu");
    }

    private void applyVolume() {
        if (activeMediaPlayer == null) return;
        float v = mutedAudio ? 0f : 1f;
        try { activeMediaPlayer.setVolume(v, v); } catch (IllegalStateException ignored) { }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player == null || !prepared) return;
            if (!seeking) {
                int current = player.getCurrentPosition();
                if (seek.getProgress() != current) seek.setProgress(current);
                String time = clock(current) + " / " + clock(player.getDuration());
                if (!time.contentEquals(status.getText())) status.setText(time);
                String button = player.isPlaying() ? "Jeda" : "Putar";
                if (!button.contentEquals(playBtn.getText())) playBtn.setText(button);
            }
            if (player.isPlaying()) timer.postDelayed(this, 400);
        }
    };

    private static String clock(int ms) {
        int s = Math.max(0, ms) / 1000;
        int h = s / 3600;
        int m = (s % 3600) / 60;
        int sec = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec)
            : String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    private void releasePlayer() {
        timer.removeCallbacks(tick);
        activeMediaPlayer = null;
        if (player != null) {
            VideoView old = player;
            player = null;
            if (prepared) position = old.getCurrentPosition();
            prepared = false;
            seeking = false;
            old.stopPlayback();
        }
    }

    private String guessMime(String extension) {
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return mime != null ? mime : "application/octet-stream";
    }

    private void openElsewhere() {
        if (!readable()) { error("Berkas berubah atau tidak dapat dibaca. Pindai ulang."); return; }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".preview", file);
            Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, guessMime(ext))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(view, "Buka berkas dengan"));
        } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            Toast.makeText(this, "Aplikasi pembaca belum tersedia.", Toast.LENGTH_LONG).show();
        }
    }

    private void shareFile() {
        if (!readable()) { error("Berkas berubah atau tidak dapat dibaca. Pindai ulang."); return; }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".preview", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                .setType(guessMime(ext))
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Bagikan berkas"));
        } catch (ActivityNotFoundException | IllegalArgumentException | SecurityException e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membagikan berkas.", Toast.LENGTH_LONG).show();
        }
    }

    private void error(String reason) {
        stage.removeAllViews();
        controls.removeAllViews();
        centered("Pratinjau tidak tersedia");
        status.setText(reason);
    }

    private void centered(String value) {
        TextView t = label(value, 18, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(20), dp(20), dp(20));
        stage.addView(t);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView label(String value, int sp, int color) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setText(value);
        return t;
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
        out.putInt("position", prepared && player != null ? player.getCurrentPosition() : position);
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
