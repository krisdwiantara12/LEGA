package id.lega.storage;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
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
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Xml;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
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
    private String customDisplayName;
    private long expectedBytes, expectedModified, position;
    private int revision = -1, fileId = -1;
    private String kind, ext;

    private LinearLayout head, foot, controls, triageRow;
    private View divider;
    private TextView titleView, subView, status;
    private FrameLayout stageWrap, stage;
    private ImageButton exitFsBtn, prevBtn, nextBtn, playBtn, muteBtn;
    private Button protectBtn, selectBtn, removeBtn;

    private ExoPlayer player;
    private SurfaceView videoSurface;
    private ImageView videoPoster;
    private SeekBar seek;
    private int pdfPage, loadId, videoW, videoH;
    private float videoRatio = 1f;
    private boolean prepared, seeking, started, mutedAudio, autoStartPending, fullscreen;
    private Animatable animation;

    private String t(String id, String en) { return Lang.t(this, id, en); }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        applyThemePalette();

        String path = getIntent().getStringExtra("path");
        customDisplayName = getIntent().getStringExtra("displayName");
        expectedBytes = getIntent().getLongExtra("bytes", -1);
        expectedModified = getIntent().getLongExtra("modified", -1);
        revision = getIntent().getIntExtra("revision", -1);
        fileId = getIntent().getIntExtra("id", -1);

        if (saved != null) {
            position = saved.getLong("position");
            pdfPage = saved.getInt("page");
            mutedAudio = saved.getBoolean("muted");
            fullscreen = saved.getBoolean("fullscreen");
        }
        if (path == null) { finish(); return; }

        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        buildLayout();
        bindFile(new File(path), expectedBytes, expectedModified, fileId, saved == null, customDisplayName);
        applyFullscreenUi();
    }

    private boolean isDarkTheme() {
        String pref = getSharedPreferences("local", MODE_PRIVATE).getString("theme", "light");
        if ("dark".equals(pref)) return true;
        if ("auto".equals(pref)) {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES;
        }
        return false;
    }

    private void applyThemePalette() {
        boolean darkTheme = isDarkTheme();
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

        head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(8), dp(8), dp(8));
        head.setBackgroundColor(paper);
        base.addView(head);

        ImageButton backBtn = iconBtn(R.drawable.ic_v_back, t("Kembali", "Back"), surface, ink, line, v -> finish());
        head.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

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

        ImageButton shareBtn = iconBtn(R.drawable.ic_v_share, t("Bagikan", "Share"), surface, ink, line, v -> shareFile());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(44), dp(44));
        sp.setMargins(0, 0, dp(6), 0);
        head.addView(shareBtn, sp);

        ImageButton fsBtn = iconBtn(R.drawable.ic_v_fullscreen, t("Layar penuh", "Fullscreen"), surface, ink, line, v -> toggleFullscreen());
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(dp(44), dp(44));
        fp.setMargins(0, 0, dp(6), 0);
        head.addView(fsBtn, fp);

        ImageButton moreBtn = iconBtn(R.drawable.ic_v_more, t("Opsi lain", "More options"), surface, ink, line, this::showOverflowMenu);
        head.addView(moreBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        stageWrap = new FrameLayout(this);
        stage = new FrameLayout(this);
        stage.setBackgroundColor(darkStage);
        stage.addOnLayoutChangeListener((v, l, t0, r, b, ol, ot, or0, ob) -> fitVideoSurface());
        attachStageGestures();
        stageWrap.addView(stage, new FrameLayout.LayoutParams(-1, -1));

        exitFsBtn = iconBtn(R.drawable.ic_v_fullscreen, t("Keluar layar penuh", "Exit fullscreen"),
            0xcc19241d, Color.WHITE, 0x66ffffff, v -> toggleFullscreen());
        FrameLayout.LayoutParams efp = new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.END);
        efp.setMargins(dp(12), dp(12), dp(12), dp(12));
        exitFsBtn.setVisibility(View.GONE);
        stageWrap.addView(exitFsBtn, efp);

        base.addView(stageWrap, new LinearLayout.LayoutParams(-1, 0, 1));

        divider = new View(this);
        divider.setBackgroundColor(line);
        base.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        foot = column();
        foot.setBackgroundColor(surface);
        foot.setPadding(dp(12), dp(8), dp(12), dp(10));
        base.addView(foot);

        status = label(t("Membuka pratinjau...", "Opening preview..."), 13, muted);
        status.setPadding(dp(2), 0, dp(2), dp(4));
        foot.addView(status);

        controls = column();
        foot.addView(controls);

        triageRow = new LinearLayout(this);
        triageRow.setGravity(Gravity.CENTER_VERTICAL);
        triageRow.setPadding(0, dp(8), 0, 0);

        prevBtn = iconBtn(R.drawable.ic_v_prev, t("Sebelumnya", "Previous"), paper, ink, line, v -> stepQueue(-1));
        protectBtn = iconLabelBtn(R.drawable.ic_v_shield, t("Lindungi", "Protect"), paper, ink, line, v -> onToggleProtect());
        selectBtn = iconLabelBtn(R.drawable.ic_v_square, t("Tandai", "Select"), forest, Color.WHITE, 0, v -> onToggleSelect());
        removeBtn = iconLabelBtn(R.drawable.ic_v_trash, t("Buang", "Trash"), paper, danger, danger, v -> confirmRemoveCurrent());
        nextBtn = iconBtn(R.drawable.ic_v_next, t("Berikutnya", "Next"), paper, ink, line, v -> stepQueue(1));

        LinearLayout.LayoutParams pPrev = new LinearLayout.LayoutParams(dp(44), dp(44));
        pPrev.setMargins(0, 0, dp(4), 0);
        triageRow.addView(prevBtn, pPrev);

        LinearLayout.LayoutParams pMid = new LinearLayout.LayoutParams(0, dp(44), 1.12f);
        pMid.setMargins(0, 0, dp(4), 0);
        triageRow.addView(protectBtn, pMid);

        LinearLayout.LayoutParams pSel = new LinearLayout.LayoutParams(0, dp(44), 1f);
        pSel.setMargins(0, 0, dp(4), 0);
        triageRow.addView(selectBtn, pSel);

        LinearLayout.LayoutParams pRem = new LinearLayout.LayoutParams(0, dp(44), 0.95f);
        pRem.setMargins(0, 0, dp(4), 0);
        triageRow.addView(removeBtn, pRem);

        triageRow.addView(nextBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        foot.addView(triageRow);

        setContentView(base);
    }

    private void attachStageGestures() {
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                toggleFullscreen();
                return true;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (e1 == null || e2 == null || !PreviewSession.matches(revision)) return false;
                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();
                if (Math.abs(diffX) > 120 && Math.abs(diffX) > Math.abs(diffY) * 1.4f && Math.abs(vx) > 350) {
                    if (diffX > 0) stepQueue(-1);
                    else stepQueue(1);
                    return true;
                }
                return false;
            }
        });
        stage.setOnTouchListener((v, ev) -> {
            if ("video".equals(kind) || "audio".equals(kind)) {
                return detector.onTouchEvent(ev);
            }
            return false;
        });
    }

    private void toggleFullscreen() {
        fullscreen = !fullscreen;
        applyFullscreenUi();
    }

    private void applyFullscreenUi() {
        int vis = fullscreen ? View.GONE : View.VISIBLE;
        if (head != null) head.setVisibility(vis);
        if (divider != null) divider.setVisibility(vis);
        if (foot != null) foot.setVisibility(vis);
        if (exitFsBtn != null) exitFsBtn.setVisibility(fullscreen ? View.VISIBLE : View.GONE);
    }

    private void showOverflowMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, t("Salin lokasi", "Copy path"));
        if (!"apk".equals(kind)) {
            menu.getMenu().add(0, 2, 1, t("Buka di app lain", "Open in other app"));
        }
        menu.getMenu().add(0, 3, 2, t("Info lokasi berkas", "File location info"));
        menu.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) copyPath();
            else if (id == 2) openElsewhere();
            else if (id == 3 && file != null) {
                new AlertDialog.Builder(this)
                    .setTitle(customDisplayName != null ? customDisplayName : file.getName())
                    .setMessage(t("Ukuran: ", "Size: ") + DeviceData.formatBytes(this, Math.max(0, expectedBytes))
                        + "\n\n" + t("Lokasi:\n", "Location:\n") + file.getAbsolutePath())
                    .setNegativeButton(t("Salin lokasi", "Copy path"), (d, w) -> copyPath())
                    .setPositiveButton(t("Tutup", "Close"), null)
                    .show();
            }
            return true;
        });
        menu.show();
    }

    private void bindFile(File target, long bytes, long modified, int id, boolean allowAutoPlay, String displayName) {
        releasePlayer();
        animation = null;
        loadId++;
        file = target;
        customDisplayName = displayName;
        expectedBytes = bytes;
        expectedModified = modified;
        fileId = id;
        pdfPage = 0;
        position = 0;
        videoW = 0;
        videoH = 0;
        videoRatio = 1f;
        autoStartPending = allowAutoPlay;

        String nameForType = displayName != null && !displayName.isEmpty() ? displayName : file.getName();
        kind = FileIndex.category(nameForType);
        ext = FileIndex.extension(nameForType);

        titleView.setText(nameForType);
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
        String sizeText = DeviceData.formatBytes(this, Math.max(0, expectedBytes));
        if (hasSession && total > 1) {
            subView.setText((cursor + 1) + " / " + total + " · " + sizeText);
        } else {
            subView.setText(sizeText + " · " + (ext.isEmpty() ? kind : ext.toUpperCase(Locale.ROOT)));
        }
        if (!hasSession) return;

        boolean hasPrev = PreviewSession.hasNeighbor(revision, -1);
        boolean hasNext = PreviewSession.hasNeighbor(revision, 1);
        prevBtn.setVisibility(total > 1 ? View.VISIBLE : View.GONE);
        nextBtn.setVisibility(total > 1 ? View.VISIBLE : View.GONE);
        prevBtn.setEnabled(hasPrev);
        prevBtn.setAlpha(hasPrev ? 1f : 0.35f);
        nextBtn.setEnabled(hasNext);
        nextBtn.setAlpha(hasNext ? 1f : 0.35f);

        FileIndex.Entry entry = PreviewSession.currentEntry(revision);
        boolean locked = PreviewSession.isLocked(revision, entry);
        boolean selected = PreviewSession.isSelected(revision, fileId);
        protectBtn.setText(locked ? t("Aman", "Protected") : t("Lindungi", "Protect"));
        styleBtn(protectBtn, locked ? lime : paper, locked ? limeInk : ink, locked ? 0 : line);
        tintBtnDrawable(protectBtn, locked ? limeInk : ink);

        selectBtn.setEnabled(!locked);
        removeBtn.setEnabled(!locked);
        removeBtn.setAlpha(locked ? 0.38f : 1f);

        boolean qMode = getSharedPreferences("local", MODE_PRIVATE).getBoolean("quarantineMode", true);
        removeBtn.setText(qMode ? t("Buang", "Trash") : t("Hapus", "Delete"));
        styleBtn(removeBtn, paper, danger, danger);
        tintBtnDrawable(removeBtn, danger);

        if (locked) {
            selectBtn.setText(t("Terkunci", "Locked"));
            styleBtn(selectBtn, paper, muted, line);
            setBtnIcon(selectBtn, R.drawable.ic_v_shield, muted);
        } else if (selected) {
            selectBtn.setText(t("Ditandai", "Selected"));
            styleBtn(selectBtn, forest, Color.WHITE, 0);
            setBtnIcon(selectBtn, R.drawable.ic_v_check, Color.WHITE);
        } else {
            selectBtn.setText(t("Tandai", "Select"));
            styleBtn(selectBtn, paper, ink, line);
            setBtnIcon(selectBtn, R.drawable.ic_v_square, ink);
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

    private void confirmRemoveCurrent() {
        if (!PreviewSession.matches(revision) || fileId < 0 || file == null) return;
        FileIndex.Entry entry = PreviewSession.currentEntry(revision);
        if (entry == null || PreviewSession.isLocked(revision, entry)) {
            Toast.makeText(this, t("Berkas ini dilindungi.", "This file is protected."), Toast.LENGTH_SHORT).show();
            return;
        }
        boolean qMode = getSharedPreferences("local", MODE_PRIVATE).getBoolean("quarantineMode", true);
        String sizeStr = DeviceData.formatBytes(this, Math.max(0, entry.bytes));
        String title = qMode
            ? t("Pindah berkas ini ke Karantina?", "Move this file to Quarantine?")
            : t("Hapus berkas ini secara permanen?", "Permanently delete this file?");
        String msg = t("Berkas yang akan diproses:\n\n", "File to be processed:\n\n")
            + t("Nama: ", "Name: ") + entry.name + "\n"
            + t("Ukuran: ", "Size: ") + sizeStr + "\n"
            + t("Lokasi: ", "Location: ") + entry.relative + "\n\n"
            + (qMode
                ? t("Berkas disimpan aman 7 hari di .LegaKarantina dan dapat dipulihkan jika keliru.",
                    "Held safely for 7 days in .LegaKarantina and can be restored anytime.")
                : t("Tindakan ini menghapus berkas permanen dari penyimpanan.",
                    "This removes the file permanently from storage."));

        AlertDialog.Builder dlg = new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setNegativeButton(t("Batal", "Cancel"), null);

        if (qMode) {
            dlg.setPositiveButton(t("Pindah ke karantina", "Move to quarantine"), (d, w) -> executeRemoveCurrent(true));
            dlg.setNeutralButton(t("Hapus permanen", "Delete permanently"), (d, w) -> executeRemoveCurrent(false));
        } else {
            dlg.setPositiveButton(t("Hapus permanen", "Delete permanently"), (d, w) -> executeRemoveCurrent(false));
        }
        dlg.show();
    }

    private void executeRemoveCurrent(boolean useQuarantine) {
        int curRev = revision;
        int curId = fileId;
        removeBtn.setEnabled(false);
        PreviewSession.requestRemove(curRev, curId, useQuarantine, ok -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (!ok) {
                removeBtn.setEnabled(true);
                Toast.makeText(this, t("Gagal memproses berkas.", "Failed to process file."), Toast.LENGTH_SHORT).show();
                return;
            }
            Toast.makeText(this,
                useQuarantine ? t("Dipindahkan ke karantina 7 hari.", "Moved to 7-day quarantine.") : t("Berkas dihapus permanen.", "File deleted permanently."),
                Toast.LENGTH_SHORT).show();
            FileIndex.Entry next = PreviewSession.move(curRev, 1);
            if (next == null) next = PreviewSession.move(curRev, -1);
            if (next != null) {
                bindFile(next.path.toFile(), next.bytes, next.modified, PreviewSession.currentId(curRev), true, null);
            } else {
                finish();
            }
        }));
    }

    private void stepQueue(int delta) {
        FileIndex.Entry next = PreviewSession.move(revision, delta);
        if (next == null) return;
        int nextId = PreviewSession.currentId(revision);
        bindFile(next.path.toFile(), next.bytes, next.modified, nextId, true, null);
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
            sb.append(opts.outWidth).append(" x ").append(opts.outHeight).append(" px");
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
        return sb.length() > 0 ? sb.toString() : t("Cubit untuk perbesar, ketuk layar untuk mode penuh.",
            "Pinch to zoom, tap media for fullscreen.");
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
        LinearLayout row = new LinearLayout(this);
        Button installBtn = iconLabelBtn(R.drawable.ic_v_install, t("Pasang APK", "Install APK"),
            lime, limeInk, 0, v -> installLocalApk(target));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp1.setMargins(0, dp(2), dp(6), 0);
        row.addView(installBtn, lp1);

        Button inspectBtn = pillButton(t("Isi arsip", "Archive entries"), paper, ink, line, v -> {
            int req = ++loadId;
            status.setText(t("Membaca entri arsip APK...", "Reading APK archive entries..."));
            worker.execute(() -> {
                try {
                    loadZipEntries(req, target, t("Isi arsip APK", "APK archive entries"));
                } catch (IOException e) {
                    publish(req, () -> error(t("Gagal membaca isi arsip APK.", "Failed to read APK archive.")));
                }
            });
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp2.setMargins(0, dp(2), 0, 0);
        row.addView(inspectBtn, lp2);
        controls.addView(row);
    }

    private void installLocalApk(File target) {
        if (!readable()) {
            error(t("Berkas APK berubah atau akses dicabut.", "APK changed or inaccessible."));
            return;
        }
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this)
                .setTitle(t("Izinkan pemasangan aplikasi?", "Allow installing apps?"))
                .setMessage(t("Android memerlukan izin sumber tidak dikenal untuk memasang APK dari Lega.",
                    "Android needs install-unknown-apps permission to install APKs from Lega."))
                .setNegativeButton(t("Batal", "Cancel"), null)
                .setPositiveButton(t("Buka pengaturan", "Open settings"), (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.fromParts("package", getPackageName(), null)));
                    } catch (ActivityNotFoundException ignored) { }
                }).show();
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".preview", target);
            Intent install = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(install);
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException e) {
            Toast.makeText(this, t("Pemasang paket Android tidak tersedia.", "Package installer unavailable."), Toast.LENGTH_LONG).show();
        }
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
                        lines.append(" (").append(DeviceData.formatBytes(this, entry.getSize())).append(')');
                    }
                    lines.append('\n');
                    shown++;
                }
            }
        }
        String summary = heading + " · " + Math.min(150, total) + t(" dari ", " of ") + total + t(" entri (", " entries (")
            + DeviceData.formatBytes(this, uncompressedTotal) + t(" tak terkompresi)", " uncompressed)");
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
            "Gunakan menu opsi di pojok kanan atas untuk membuka berkas ini di aplikasi khusus.",
            "Use the top-right options menu to inspect this file in a dedicated viewer."), 14, muted);
        note.setPadding(0, dp(6), 0, dp(14));
        body.addView(note);

        addMetaLine(body, t("Nama berkas", "File name"), target.getName());
        addMetaLine(body, t("Ukuran", "Size"), DeviceData.formatBytes(this, target.length()));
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
        image.setOnClickListener(v -> toggleFullscreen());
        image.setSwipeListener(new ZoomImage.SwipeListener() {
            @Override public void onSwipePrev() { stepQueue(-1); }
            @Override public void onSwipeNext() { stepQueue(1); }
        });
        stage.addView(image);
        image.post(image::update);

        controls.removeAllViews();
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        addIconControl(bar, R.drawable.ic_v_zoom_out, t("Perkecil", "Zoom out"), v -> image.zoomBy(.5f));
        addIconControl(bar, R.drawable.ic_v_zoom_in, t("Perbesar", "Zoom in"), v -> image.zoomBy(2f));
        addIconControl(bar, R.drawable.ic_v_forward, t("Putar 90 derajat", "Rotate 90 degrees"), v -> image.rotate90());
        addIconControl(bar, R.drawable.ic_v_rewind, t("Atur ulang tampilan", "Reset view"), v -> image.resetView());

        if (pages > 0) {
            status.setText(description);
            ImageButton prevP = iconBtn(R.drawable.ic_v_prev, t("Halaman sebelumnya", "Previous page"),
                paper, ink, line, v -> { pdfPage--; openDocument(); });
            prevP.setEnabled(pdfPage > 0);
            prevP.setAlpha(pdfPage > 0 ? 1f : 0.35f);
            LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(44), dp(44));
            pp.setMargins(dp(4), 0, dp(2), 0);
            bar.addView(prevP, pp);

            Button jumpBtn = pillButton((pdfPage + 1) + "/" + pages, paper, ink, line, v -> showPdfJumpDialog(pages));
            jumpBtn.setMinimumWidth(dp(56));
            LinearLayout.LayoutParams jp = new LinearLayout.LayoutParams(-2, dp(44));
            jp.setMargins(dp(2), 0, dp(2), 0);
            bar.addView(jumpBtn, jp);

            ImageButton nextP = iconBtn(R.drawable.ic_v_next, t("Halaman berikutnya", "Next page"),
                paper, ink, line, v -> { pdfPage++; openDocument(); });
            nextP.setEnabled(pdfPage + 1 < pages);
            nextP.setAlpha(pdfPage + 1 < pages ? 1f : 0.35f);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(dp(44), dp(44));
            np.setMargins(dp(2), 0, 0, 0);
            bar.addView(nextP, np);
        } else {
            status.setText(description);
        }
        controls.addView(bar);
    }

    private void showPdfJumpDialog(int totalPages) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("1 - " + totalPages);
        input.setText(String.valueOf(pdfPage + 1));
        input.setSelection(input.getText().length());
        new AlertDialog.Builder(this)
            .setTitle(t("Lompat ke halaman", "Jump to page"))
            .setView(input)
            .setNegativeButton(t("Batal", "Cancel"), null)
            .setPositiveButton(t("Buka", "Open"), (d, w) -> {
                try {
                    int n = Integer.parseInt(input.getText().toString().trim());
                    if (n >= 1 && n <= totalPages) {
                        pdfPage = n - 1;
                        openDocument();
                    }
                } catch (NumberFormatException ignored) { }
            }).show();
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
        transport.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton rewindBtn = addIconControl(transport, R.drawable.ic_v_rewind, t("Mundur 10 detik", "Rewind 10s"), v -> seekDelta(-10_000));
        rewindBtn.setEnabled(false);
        rewindBtn.setAlpha(0.38f);

        playBtn = iconBtn(R.drawable.ic_v_play, t("Putar", "Play"), forest, Color.WHITE, 0, v -> togglePlay());
        playBtn.setEnabled(false);
        playBtn.setAlpha(0.55f);
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(0, dp(44), 1.35f);
        playLp.setMargins(dp(4), dp(2), dp(4), 0);
        transport.addView(playBtn, playLp);

        ImageButton forwardBtn = addIconControl(transport, R.drawable.ic_v_forward, t("Maju 10 detik", "Forward 10s"), v -> seekDelta(10_000));
        forwardBtn.setEnabled(false);
        forwardBtn.setAlpha(0.38f);

        muteBtn = addIconControl(transport, mutedAudio ? R.drawable.ic_v_mute : R.drawable.ic_v_volume,
            mutedAudio ? t("Aktifkan suara", "Unmute") : t("Bisukan", "Mute"), v -> toggleMute());
        muteBtn.setEnabled(false);
        muteBtn.setAlpha(0.38f);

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
                    playBtn.setAlpha(1f);
                    rewindBtn.setEnabled(duration > 0);
                    rewindBtn.setAlpha(duration > 0 ? 1f : 0.38f);
                    forwardBtn.setEnabled(duration > 0);
                    forwardBtn.setAlpha(duration > 0 ? 1f : 0.38f);
                    muteBtn.setEnabled(true);
                    muteBtn.setAlpha(1f);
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
                    updatePlayIcon(false);
                    timer.removeCallbacks(tick);
                    tick.run();
                }
            }

            @Override public void onIsPlayingChanged(boolean isPlaying) {
                if (player != exo) return;
                updatePlayIcon(isPlaying);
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
                    "Pemutar bawaan tidak mendukung codec berkas ini. Buka lewat menu opsi di pojok kanan atas.",
                    "Built-in player cannot decode this codec. Open via the top-right options menu."));
            }
        });

        exo.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)));
        exo.prepare();
    }

    private void updatePlayIcon(boolean isPlaying) {
        if (playBtn == null) return;
        playBtn.setImageResource(isPlaying ? R.drawable.ic_v_pause : R.drawable.ic_v_play);
        playBtn.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        playBtn.setContentDescription(isPlaying ? t("Jeda", "Pause") : t("Putar", "Play"));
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
        if (w != null && h != null) sb.append(w).append(" x ").append(h);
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
        if (muteBtn != null) {
            muteBtn.setImageResource(mutedAudio ? R.drawable.ic_v_mute : R.drawable.ic_v_volume);
            muteBtn.setImageTintList(ColorStateList.valueOf(mutedAudio ? danger : ink));
            muteBtn.setContentDescription(mutedAudio ? t("Aktifkan suara", "Unmute") : t("Bisukan", "Mute"));
        }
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
            Toast.makeText(this, t("Lokasi berkas disalin.", "File path copied."), Toast.LENGTH_SHORT).show();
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

    private ImageButton iconBtn(int resId, String desc, int bg, int fg, int stroke, View.OnClickListener action) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(resId);
        b.setImageTintList(ColorStateList.valueOf(fg));
        b.setContentDescription(desc);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setMinimumWidth(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        styleBg(b, bg, stroke);
        b.setOnClickListener(action);
        return b;
    }

    private ImageButton addIconControl(LinearLayout row, int resId, String desc, View.OnClickListener action) {
        ImageButton b = iconBtn(resId, desc, paper, ink, line, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.setMargins(dp(3), dp(2), dp(3), 0);
        row.addView(b, lp);
        return b;
    }

    private Button pillButton(String text, int bg, int fg, int stroke, View.OnClickListener action) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        styleBtn(b, bg, fg, stroke);
        b.setOnClickListener(action);
        return b;
    }

    private Button iconLabelBtn(int iconRes, String text, int bg, int fg, int stroke, View.OnClickListener action) {
        Button b = pillButton(text, bg, fg, stroke, action);
        b.setTextSize(12);
        b.setPadding(dp(6), dp(4), dp(6), dp(4));
        b.setMaxLines(1);
        b.setEllipsize(TextUtils.TruncateAt.END);
        setBtnIcon(b, iconRes, fg);
        b.setCompoundDrawablePadding(dp(3));
        return b;
    }

    private void setBtnIcon(Button b, int iconRes, int tint) {
        Drawable d = getDrawable(iconRes);
        if (d != null) {
            d = d.mutate();
            d.setBounds(0, 0, dp(18), dp(18));
            d.setTint(tint);
            b.setCompoundDrawablesRelative(d, null, null, null);
        }
    }

    private void tintBtnDrawable(Button b, int tint) {
        Drawable[] drawables = b.getCompoundDrawablesRelative();
        if (drawables[0] != null) {
            drawables[0].mutate().setTint(tint);
        }
    }

    private void styleBg(View v, int bg, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(bg);
        shape.setCornerRadius(dp(10));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        v.setBackground(shape);
    }

    private void styleBtn(Button b, int bg, int fg, int stroke) {
        styleBg(b, bg, stroke);
        b.setTextColor(fg);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", pdfPage);
        out.putLong("position", prepared && player != null ? player.getCurrentPosition() : position);
        out.putBoolean("muted", mutedAudio);
        out.putBoolean("fullscreen", fullscreen);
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
