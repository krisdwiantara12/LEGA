package id.lega.storage;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static id.lega.storage.DeviceData.json;

public class MainActivity extends Activity implements PreviewSession.SyncListener {
    private static final String ORIGIN = "https://lega.invalid/";
    private static final int FILE_ACCESS = 41, APP_ACCESS = 42, APP_DETAIL = 43, INSTALL_ACCESS = 44, NOTIF_ACCESS = 45;

    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final ExecutorService applications = Executors.newSingleThreadExecutor();
    private final ExecutorService hashing = Executors.newSingleThreadExecutor();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final AtomicInteger hashGeneration = new AtomicInteger();

    private DuplicateFinder duplicates = new DuplicateFinder();
    private Map<Integer, String> apkStates = Collections.emptyMap();
    private final AppIcons appIcons = new AppIcons();
    private UpdateManager updater;
    private Quarantine quarantine;
    private WebView web;
    private FileIndex index;
    private volatile Thumbnails thumbnails;
    private List<Integer> lastMatchedIds = Collections.emptyList();
    private int revision;
    private boolean busy, appBusy, ready, pendingAppRefresh, hadAccess, waitingInstallPermission;
    private volatile boolean closed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        updater = new UpdateManager(this);
        quarantine = new Quarantine(this);
        hadAccess = Environment.isExternalStorageManager();
        applyNativeTheme(resolvedTheme());

        WebView.setWebContentsDebuggingEnabled((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith(ORIGIN + "mini/")) {
                    List<String> parts = request.getUrl().getPathSegments();
                    Thumbnails source = thumbnails;
                    if (source != null && parts.size() == 3) {
                        try {
                            WebResourceResponse image = source.get(Integer.parseInt(parts.get(1)), Integer.parseInt(parts.get(2)));
                            if (image != null) return image;
                        } catch (NumberFormatException ignored) { }
                    }
                    return notFound();
                }
                if (url.startsWith(ORIGIN + "appicon/")) {
                    List<String> parts = request.getUrl().getPathSegments();
                    if (parts.size() == 2) {
                        WebResourceResponse icon = appIcons.get(MainActivity.this, parts.get(1));
                        if (icon != null) return icon;
                    }
                    return notFound();
                }
                String[] names = {"index.html", "style.css", "app.js", "demo.js", "icons.js"};
                String[] types = {"text/html", "text/css", "text/javascript", "text/javascript", "text/javascript"};
                for (int i = 0; i < names.length; i++) {
                    if (!url.equals(ORIGIN + names[i])) continue;
                    try { return new WebResourceResponse(types[i], "UTF-8", getAssets().open(names[i])); }
                    catch (IOException ignored) { break; }
                }
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
        });
        web.addJavascriptInterface(new Bridge(), "LegaAndroid");
        setContentView(web);
        web.loadUrl(ORIGIN + "index.html");
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Unavailable",
            Collections.singletonMap("Cache-Control", "no-store"), new ByteArrayInputStream(new byte[0]));
    }

    private SharedPreferences prefs() { return getSharedPreferences("local", MODE_PRIVATE); }

    private String themeSetting() {
        String raw = prefs().getString("theme", "light");
        return ("dark".equals(raw) || "auto".equals(raw)) ? raw : "light";
    }

    private String resolvedTheme() {
        String s = themeSetting();
        if ("dark".equals(s)) return "dark";
        if ("auto".equals(s)) {
            int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return night == Configuration.UI_MODE_NIGHT_YES ? "dark" : "light";
        }
        return "light";
    }

    private void applyNativeTheme(String theme) {
        boolean dark = "dark".equals(theme);
        int status = dark ? 0xff121a15 : 0xfff6f6ef;
        int nav = dark ? 0xff19241d : 0xffffffff;
        Window window = getWindow();
        window.setStatusBarColor(status);
        window.setNavigationBarColor(nav);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (dark) {
            flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    private AlertDialog.Builder dialogBuilder() {
        return "dark".equals(resolvedTheme())
            ? new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            : new AlertDialog.Builder(this);
    }

    private JSONObject prefsJson() {
        SharedPreferences p = prefs();
        return json(
            "theme", resolvedTheme(),
            "themeSetting", themeSetting(),
            "lang", Lang.code(this),
            "langSetting", p.getString("lang", "auto"),
            "quarantineMode", p.getBoolean("quarantineMode", true),
            "autoCheckUpdate", p.getBoolean("autoCheckUpdate", true),
            "lowSpaceAlert", p.getBoolean("lowSpaceAlert", false),
            "notificationsAllowed", LowSpaceJob.notificationsAllowed(this)
        );
    }

    private final class Bridge {
        @JavascriptInterface public void send(String command, String payload) {
            try {
                JSONObject options = new JSONObject(payload);
                runOnUiThread(() -> { if (!closed) action(command, options); });
            } catch (JSONException ignored) { }
        }
    }

    private void action(String command, JSONObject options) {
        switch (command) {
            case "init":
                ready = true;
                device();
                event("prefs", prefsJson());
                event("theme", json("theme", resolvedTheme(), "themeSetting", themeSetting()));
                event("history", history());
                event("updateConfig", updater.configJson());
                files.execute(() -> {
                    if (Environment.isExternalStorageManager()) quarantine.purgeExpired();
                    event("quarantine", quarantine.listJson());
                });
                loadApps(true);
                if (updater.shouldAutoCheck()) {
                    network.execute(() -> updater.checkUpdate(true, this::event));
                }
                if (prefs().getBoolean("lowSpaceAlert", false)) {
                    LowSpaceJob.schedule(this, true);
                    LowSpaceJob.check(this);
                }
                break;
            case "setTheme": {
                String req = options.optString("theme", "light");
                String saved = ("dark".equals(req) || "auto".equals(req)) ? req : "light";
                prefs().edit().putString("theme", saved).apply();
                String resolved = resolvedTheme();
                applyNativeTheme(resolved);
                event("theme", json("theme", resolved, "themeSetting", saved));
                event("prefs", prefsJson());
                break;
            }
            case "setPrefs": {
                SharedPreferences.Editor ed = prefs().edit();
                if (options.has("lang")) {
                    String l = options.optString("lang", "auto");
                    if ("id".equals(l) || "en".equals(l)) ed.putString("lang", l);
                    else ed.remove("lang");
                }
                if (options.has("theme")) {
                    String th = options.optString("theme", "light");
                    if ("dark".equals(th) || "auto".equals(th)) ed.putString("theme", th);
                    else ed.putString("theme", "light");
                }
                if (options.has("quarantineMode")) ed.putBoolean("quarantineMode", options.optBoolean("quarantineMode", true));
                if (options.has("autoCheckUpdate")) ed.putBoolean("autoCheckUpdate", options.optBoolean("autoCheckUpdate", true));
                if (options.has("lowSpaceAlert")) {
                    boolean alert = options.optBoolean("lowSpaceAlert", false);
                    ed.putBoolean("lowSpaceAlert", alert);
                    ed.apply();
                    LowSpaceJob.schedule(this, alert);
                    if (alert && Build.VERSION.SDK_INT >= 33 && !LowSpaceJob.notificationsAllowed(this)) {
                        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, NOTIF_ACCESS);
                    } else if (alert) {
                        LowSpaceJob.check(this);
                    }
                } else {
                    ed.apply();
                }
                String resolved = resolvedTheme();
                applyNativeTheme(resolved);
                event("theme", json("theme", resolved, "themeSetting", themeSetting()));
                event("prefs", prefsJson());
                break;
            }
            case "scan":
                if (busy) return;
                if (Environment.isExternalStorageManager()) scan();
                else dialogBuilder()
                    .setTitle(Lang.t(this, "Izinkan pemindaian berkas?", "Allow file scanning?"))
                    .setMessage(Lang.t(this,
                        "Lega perlu akses semua file untuk mencari berkas besar dan installer APK di penyimpanan bersama. Anda memilih sendiri berkas yang akan dihapus.",
                        "Lega needs all-files access to find large files and APK installers in shared storage. You always choose what to remove."))
                    .setNegativeButton(Lang.t(this, "Batal", "Cancel"), null)
                    .setPositiveButton(Lang.t(this, "Buka pengaturan", "Open settings"), (d, w) ->
                        settings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, FILE_ACCESS)).show();
                break;
            case "fileAccessSettings":
                settings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, FILE_ACCESS);
                break;
            case "page":
                files.execute(() -> {
                    List<Integer> matched = DeviceData.queryMatchingIds(index, options, protectedPaths(), duplicates, apkStates);
                    lastMatchedIds = matched;
                    event("page", DeviceData.filePage(index, revision, options, protectedPaths(), duplicates, apkStates, matched));
                });
                break;
            case "selectVisible":
                files.execute(() -> {
                    int version = options.optInt("revision", -1);
                    if (index == null || version != revision) {
                        message(Lang.t(this, "Pindai ulang berkas terlebih dahulu.", "Scan files first."));
                        return;
                    }
                    List<Integer> matched = DeviceData.queryMatchingIds(index, options, protectedPaths(), duplicates, apkStates);
                    lastMatchedIds = matched;
                    event("bulkSelected", DeviceData.selectVisibleBatch(index, revision, matched, protectedPaths(), duplicates, apkStates));
                });
                break;
            case "recommendations":
                files.execute(() -> {
                    int version = options.optInt("revision", -1);
                    if (index == null || version != revision) {
                        message(Lang.t(this, "Pindai ulang berkas terlebih dahulu.", "Scan files first."));
                        return;
                    }
                    event("recommendations", DeviceData.recommendations(index, duplicates, protectedPaths(), apkStates, revision, true));
                });
                break;
            case "preview": case "protect": case "share": case "copyPath":
                if (!busy) fileAction(command, options);
                else message(Lang.t(this, "Tunggu hingga proses berkas selesai.", "Wait for the current file operation to finish."));
                break;
            case "duplicates": if (!busy) findDuplicates(options); break;
            case "cancelDuplicates":
                hashGeneration.incrementAndGet();
                event("dupCancelled", json());
                break;
            case "smartDupSelect":
                files.execute(() -> {
                    int version = options.optInt("revision", -1);
                    if (index == null || version != revision) {
                        message(Lang.t(this, "Pindai ulang berkas terlebih dahulu.", "Scan files first."));
                        return;
                    }
                    String policy = options.optString("policy", "newest");
                    event("smartDupResult", DeviceData.smartSelectDuplicates(index, revision, duplicates, protectedPaths(), policy));
                });
                break;
            case "emptyDirs":
                files.execute(() -> {
                    int version = options.optInt("revision", -1);
                    if (index == null || version != revision) {
                        message(Lang.t(this, "Pindai berkas terlebih dahulu.", "Scan files first."));
                        return;
                    }
                    event("emptyDirs", json("revision", revision, "total", index.emptyDirs.size(),
                        "dirs", DeviceData.emptyDirsList(index)));
                });
                break;
            case "removeEmptyDirs":
                if (!busy && Environment.isExternalStorageManager()) confirmRemoveEmptyDirs(options);
                else message(Lang.t(this, "Pindai ulang dan periksa izin penyimpanan.", "Rescan and check storage permission."));
                break;
            case "quarantineList":
                files.execute(() -> {
                    if (Environment.isExternalStorageManager()) quarantine.purgeExpired();
                    event("quarantine", quarantine.listJson());
                });
                break;
            case "previewQuarantine":
                files.execute(() -> {
                    if (!Environment.isExternalStorageManager()) {
                        message(Lang.t(this, "Izin akses semua file belum aktif.", "All-files access is required."));
                        return;
                    }
                    JSONObject item = quarantine.findItemForPreview(options.optString("key"));
                    if (item == null) {
                        message(Lang.t(this, "Berkas karantina tidak ditemukan.", "Quarantined file not found."));
                        return;
                    }
                    Intent intent = new Intent(this, PreviewActivity.class)
                        .putExtra("path", item.optString("path"))
                        .putExtra("displayName", item.optString("name"))
                        .putExtra("bytes", item.optLong("bytes", -1))
                        .putExtra("modified", item.optLong("modified", -1))
                        .putExtra("revision", -1)
                        .putExtra("id", -1);
                    runOnUiThread(() -> { if (!closed && !isFinishing()) startActivity(intent); });
                });
                break;
            case "restoreQuarantine":
                files.execute(() -> {
                    if (!Environment.isExternalStorageManager()) {
                        message(Lang.t(this, "Izin akses semua file belum aktif.", "All-files access is required."));
                        return;
                    }
                    Quarantine.RestoreResult r = quarantine.restoreItem(options.optString("key"));
                    if (r != null) {
                        handleRestoredList(Collections.singletonList(r));
                        message(Lang.t(this, "Berkas dipulihkan ke daftar dan lokasi asal.",
                            "File restored to its folder and list."));
                    } else {
                        message(Lang.t(this, "Berkas karantina tidak ditemukan.", "Quarantined item was not found."));
                    }
                    event("quarantine", quarantine.listJson());
                    device();
                });
                break;
            case "undoQuarantine":
                files.execute(() -> {
                    if (!Environment.isExternalStorageManager()) return;
                    JSONArray arr = options.optJSONArray("keys");
                    if (arr == null || arr.length() == 0) return;
                    List<String> keys = new ArrayList<>(arr.length());
                    for (int i = 0; i < arr.length(); i++) keys.add(arr.optString(i));
                    List<Quarantine.RestoreResult> restored = quarantine.restoreMany(keys);
                    if (!restored.isEmpty()) {
                        handleRestoredList(restored);
                        message(Lang.countLabel(this, restored.size(), "berkas dikembalikan.", "file restored.", "files restored."));
                    }
                    event("quarantine", quarantine.listJson());
                    device();
                });
                break;
            case "restoreAllQuarantine":
                files.execute(() -> {
                    if (!Environment.isExternalStorageManager()) return;
                    List<Quarantine.RestoreResult> restored = quarantine.restoreAll();
                    if (!restored.isEmpty()) {
                        handleRestoredList(restored);
                        message(Lang.countLabel(this, restored.size(), "berkas dipulihkan.", "file restored.", "files restored."));
                    }
                    event("quarantine", quarantine.listJson());
                    device();
                });
                break;
            case "purgeQuarantine": {
                if (!Environment.isExternalStorageManager()) break;
                String purgeKey = options.optString("key");
                files.execute(() -> {
                    JSONObject meta = quarantine.findItemForPreview(purgeKey);
                    runOnUiThread(() -> {
                        if (closed || isFinishing()) return;
                        if (meta == null) {
                            message(Lang.t(this, "Berkas karantina tidak ditemukan.", "Quarantined item not found."));
                            files.execute(() -> event("quarantine", quarantine.listJson()));
                            return;
                        }
                        String name = meta.optString("name");
                        String origPath = meta.optString("origPath", "");
                        String sizeStr = DeviceData.formatBytes(this, meta.optLong("bytes", 0));
                        dialogBuilder()
                            .setTitle(Lang.t(this, "Hapus permanen berkas ini?", "Permanently delete this file?"))
                            .setMessage(Lang.t(this,
                                "Berkas dihapus permanen dari Karantina dan tidak dapat dipulihkan lagi:\n\nNama: " + name
                                    + "\nUkuran: " + sizeStr + "\nLokasi asal: " + origPath,
                                "This permanently deletes the file from Quarantine and cannot be undone:\n\nName: " + name
                                    + "\nSize: " + sizeStr + "\nOriginal path: " + origPath))
                            .setNegativeButton(Lang.t(this, "Batal", "Cancel"), null)
                            .setPositiveButton(Lang.t(this, "Hapus permanen", "Delete permanently"), (d, w) -> files.execute(() -> {
                                quarantine.purge(purgeKey);
                                event("quarantine", quarantine.listJson());
                                device();
                                message(Lang.t(this, "Berkas dihapus permanen.", "File permanently deleted."));
                            })).show();
                    });
                });
                break;
            }
            case "purgeAllQuarantine":
                if (!Environment.isExternalStorageManager()) break;
                dialogBuilder()
                    .setTitle(Lang.t(this, "Kosongkan semua karantina?", "Empty entire quarantine?"))
                    .setMessage(Lang.t(this, "Semua berkas di karantina akan dihapus permanen.",
                        "All quarantined files will be permanently deleted."))
                    .setNegativeButton(Lang.t(this, "Batal", "Cancel"), null)
                    .setPositiveButton(Lang.t(this, "Hapus permanen", "Delete permanently"), (d, w) -> files.execute(() -> {
                        quarantine.purgeAll();
                        event("quarantine", quarantine.listJson());
                        device();
                        message(Lang.t(this, "Karantina dikosongkan.", "Quarantine emptied."));
                    })).show();
                break;
            case "apps": loadApps(false); break;
            case "usage":
                settings(Settings.ACTION_USAGE_ACCESS_SETTINGS, Settings.ACTION_USAGE_ACCESS_SETTINGS, APP_ACCESS);
                break;
            case "details":
                String pkg = options.optString("pkg");
                try {
                    if (getPackageManager().getLaunchIntentForPackage(pkg) != null)
                        startActivityForResult(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", pkg, null)), APP_DETAIL);
                    else message(Lang.t(this, "Aplikasi sudah berubah. Muat ulang daftar.", "App list changed. Reload list."));
                } catch (ActivityNotFoundException e) {
                    message(Lang.t(this, "Pengaturan aplikasi tidak tersedia.", "App settings unavailable."));
                }
                break;
            case "remove":
                if (!busy && Environment.isExternalStorageManager()) prepareRemoval(options);
                else message(Lang.t(this, "Pindai ulang dan periksa izin penyimpanan.", "Rescan and check storage permission."));
                break;
            case "exportHistory":
                exportHistory();
                break;
            case "checkUpdate":
                network.execute(() -> updater.checkUpdate(false, this::event));
                break;
            case "downloadUpdate": {
                String url = options.optString("apkUrl");
                String sha = options.optString("sha256");
                network.execute(() -> updater.downloadAndInstall(url, sha, (ev, data) -> {
                    if ("updateReady".equals(ev)) {
                        runOnUiThread(this::launchPendingInstaller);
                    } else if ("needInstallPermission".equals(ev)) {
                        runOnUiThread(this::promptInstallPermission);
                    } else {
                        event(ev, data);
                    }
                }));
                break;
            }
            case "installPendingApk":
                if (!updater.hasPendingApk()) {
                    message(Lang.t(this, "Paket pembaruan belum tersedia. Unduh ulang.", "Update package unavailable. Download again."));
                } else if (getPackageManager().canRequestPackageInstalls()) {
                    launchPendingInstaller();
                } else {
                    promptInstallPermission();
                }
                break;
            case "cancelUpdate":
                updater.cancelDownload();
                break;
            case "setUpdateRepo": {
                String repo = options.optString("repo", "");
                String branch = options.optString("branch", "main");
                if (updater.saveRepoConfig(repo, branch)) {
                    event("updateConfig", updater.configJson());
                    message(repo.trim().isEmpty()
                        ? Lang.t(this, "Pengaturan repositori dikembalikan ke bawaan.", "Repository reset to default.")
                        : Lang.t(this, "Repositori GitHub disimpan.", "GitHub repository saved."));
                } else {
                    message(Lang.t(this, "Format harus username/nama-repo, contoh: krisdwiantara12/LEGA",
                        "Format must be owner/repo, e.g. krisdwiantara12/LEGA"));
                }
                break;
            }
            case "openUrl": {
                String target = options.optString("url", "");
                if (UpdateManager.isAllowedGitHubUrl(target)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(target))); }
                    catch (ActivityNotFoundException e) { message(Lang.t(this, "Browser tidak tersedia.", "Browser unavailable.")); }
                }
                break;
            }
            case "exit": finish(); break;
            default: break;
        }
    }

    private void handleRestoredList(List<Quarantine.RestoreResult> restored) {
        String[] scanPaths = new String[restored.size()];
        boolean indexUpdated = false;
        for (int i = 0; i < restored.size(); i++) {
            Quarantine.RestoreResult r = restored.get(i);
            scanPaths[i] = r.path;
            if (index != null) {
                if (r.origId >= 0 && r.origId < index.entries.size()) {
                    FileIndex.Entry e = index.entries.get(r.origId);
                    if (e.path.toString().equals(r.path)) {
                        e.removed = false;
                        indexUpdated = true;
                        continue;
                    }
                }
                for (FileIndex.Entry e : index.entries) {
                    if (e.removed && e.path.toString().equals(r.path)) {
                        e.removed = false;
                        indexUpdated = true;
                        break;
                    }
                }
            }
        }
        MediaScannerConnection.scanFile(this, scanPaths, null, null);
        if (indexUpdated && index != null) {
            event("summary", DeviceData.summary(index, revision, protectedPaths(), apkStates, duplicates));
            event("refreshFiles", json("revision", revision));
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == NOTIF_ACCESS && ready) {
            event("prefs", prefsJson());
            if (prefs().getBoolean("lowSpaceAlert", false) && LowSpaceJob.notificationsAllowed(this)) {
                LowSpaceJob.check(this);
            }
        }
    }

    private void promptInstallPermission() {
        if (closed || isFinishing()) return;
        dialogBuilder()
            .setTitle(Lang.t(this, "Izinkan pemasangan pembaruan?", "Allow update installation?"))
            .setMessage(Lang.t(this,
                "Android memerlukan izin pemasangan dari sumber ini agar Lega dapat memasang APK pembaruan.",
                "Android needs install-unknown-apps permission so Lega can install the update APK."))
            .setNegativeButton(Lang.t(this, "Batal", "Cancel"),
                (d, w) -> event("updateStatus", json("state", "cancelled",
                    "message", Lang.t(this, "Pemasangan pembaruan dibatalkan.", "Update installation cancelled."))))
            .setPositiveButton(Lang.t(this, "Buka pengaturan", "Open settings"), (d, w) -> {
                waitingInstallPermission = true;
                try {
                    startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", getPackageName(), null)), INSTALL_ACCESS);
                } catch (ActivityNotFoundException e) {
                    waitingInstallPermission = false;
                    message(Lang.t(this, "Menu izin sumber tidak dikenal tidak tersedia.", "Install permission settings unavailable."));
                }
            }).show();
    }

    private void launchPendingInstaller() {
        if (closed || isFinishing() || !updater.hasPendingApk()) return;
        Intent install = updater.createInstallIntent();
        if (install == null) return;
        try {
            startActivity(install);
            event("updateStatus", json("state", "installing",
                "message", Lang.t(this, "Pemasang Android dibuka. Ikuti konfirmasi di layar untuk memperbarui.",
                    "Android package installer opened. Follow the prompt to update.")));
        } catch (ActivityNotFoundException | SecurityException e) {
            event("updateStatus", json("state", "error",
                "message", Lang.t(this, "Gagal membuka pemasang paket Android.", "Could not open Android package installer.")));
        }
    }

    private Set<String> protectedPaths() {
        return prefs().getStringSet("protectedPaths", Collections.emptySet());
    }

    private void fileAction(String command, JSONObject options) {
        files.execute(() -> {
            int id = options.optInt("id", -1);
            try {
                if (!Environment.isExternalStorageManager() || index == null || revision != options.optInt("revision", -1)
                        || id < 0 || id >= index.entries.size()) throw new IOException();
                FileIndex.Entry f = index.entries.get(id);
                if (f.removed || !index.unchanged(f)) throw new IOException();

                if (command.equals("protect")) {
                    Set<String> paths = new HashSet<>(protectedPaths());
                    boolean locked = options.optBoolean("locked");
                    if (locked) paths.add(f.relative); else paths.remove(f.relative);
                    if (!prefs().edit().putStringSet("protectedPaths", paths).commit()) {
                        message(Lang.t(this, "Perubahan perlindungan gagal disimpan.", "Could not save protection change."));
                        return;
                    }
                    PreviewSession.updateProtected(revision, paths);
                    event("protected", json("revision", revision, "id", id, "locked", locked));
                } else if (command.equals("copyPath")) {
                    String absolute = f.path.toString();
                    runOnUiThread(() -> {
                        ClipboardManager cm = getSystemService(ClipboardManager.class);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("path", absolute));
                            message(Lang.t(this, "Lokasi berkas disalin.", "File path copied."));
                        }
                    });
                } else if (command.equals("share")) {
                    Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".preview", f.path.toFile());
                    String ext = FileIndex.extension(f.name);
                    String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                    Intent send = new Intent(Intent.ACTION_SEND)
                        .setType(mime != null ? mime : "application/octet-stream")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    runOnUiThread(() -> {
                        if (!closed && !isFinishing()) {
                            try { startActivity(Intent.createChooser(send, Lang.t(this, "Bagikan berkas", "Share file"))); }
                            catch (ActivityNotFoundException e) {
                                message(Lang.t(this, "Aplikasi berbagi tidak tersedia.", "No sharing app available."));
                            }
                        }
                    });
                } else {
                    Set<Integer> selectedSet = new HashSet<>();
                    JSONArray sel = options.optJSONArray("selected");
                    if (sel != null) {
                        for (int i = 0; i < sel.length(); i++) selectedSet.add(sel.optInt(i, -1));
                    }
                    List<Integer> queue = buildQueue(options.optJSONArray("queue"), id);
                    PreviewSession.open(index, revision, queue, id, selectedSet, protectedPaths(), this);
                    Intent intent = new Intent(this, PreviewActivity.class)
                        .putExtra("path", f.path.toString())
                        .putExtra("bytes", f.bytes)
                        .putExtra("modified", f.modified)
                        .putExtra("revision", revision)
                        .putExtra("id", id);
                    runOnUiThread(() -> { if (!closed && !isFinishing()) startActivity(intent); });
                }
            } catch (IOException | SecurityException | IllegalArgumentException error) {
                message(Lang.t(this, "Berkas berubah atau tidak dapat diakses. Pindai ulang.",
                    "File changed or inaccessible. Rescan."));
            }
        });
    }

    private List<Integer> buildQueue(JSONArray explicitQueue, int fallbackId) {
        if (explicitQueue != null && explicitQueue.length() > 0) {
            List<Integer> list = new ArrayList<>(explicitQueue.length());
            for (int i = 0; i < explicitQueue.length(); i++) list.add(explicitQueue.optInt(i, -1));
            return list;
        }
        if (lastMatchedIds != null && lastMatchedIds.contains(fallbackId)) {
            int limit = Math.min(lastMatchedIds.size(), 500);
            List<Integer> list = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) list.add(lastMatchedIds.get(i));
            if (!list.contains(fallbackId)) list.add(0, fallbackId);
            return list;
        }
        return Collections.singletonList(fallbackId);
    }

    @Override public void onProtectChanged(int rev, int id, boolean locked) {
        if (closed || index == null || rev != revision || id < 0 || id >= index.entries.size()) return;
        FileIndex.Entry f = index.entries.get(id);
        Set<String> paths = new HashSet<>(protectedPaths());
        if (locked) paths.add(f.relative); else paths.remove(f.relative);
        prefs().edit().putStringSet("protectedPaths", paths).apply();
        event("protected", json("revision", rev, "id", id, "locked", locked));
    }

    @Override public void onSelectChanged(int rev, int id, boolean selected) {
        if (closed || index == null || rev != revision || id < 0 || id >= index.entries.size()) return;
        FileIndex.Entry f = index.entries.get(id);
        event("previewSelect", json("revision", rev, "selected", selected,
            "file", DeviceData.fileRow(id, f, protectedPaths(), duplicates.groups.getOrDefault(id, 0),
                apkStates.getOrDefault(id, ""))));
    }

    @Override public void onRemoveFromPreview(int rev, int id, boolean useQuarantine, Consumer<Boolean> callback) {
        files.execute(() -> {
            if (closed || index == null || rev != revision || id < 0 || id >= index.entries.size()
                    || !Environment.isExternalStorageManager()) {
                if (callback != null) callback.accept(false);
                return;
            }
            FileIndex.Entry file = index.entries.get(id);
            if (file.removed || protectedPaths().contains(file.relative)) {
                if (callback != null) callback.accept(false);
                return;
            }
            String qKey = null;
            boolean ok;
            if (useQuarantine) {
                qKey = quarantine.add(index, file, id);
                ok = qKey != null;
            } else {
                ok = index.deleteUnchanged(file);
            }
            if (!ok) {
                if (callback != null) callback.accept(false);
                return;
            }
            JSONArray qKeys = new JSONArray();
            if (qKey != null) qKeys.put(qKey);
            JSONObject result = json("time", System.currentTimeMillis(), "count", 1,
                "bytes", file.bytes, "failed", 0, "quarantined", useQuarantine, "qKeys", qKeys);
            recordHistory(result);
            MediaScannerConnection.scanFile(this, new String[]{file.path.toString()}, null, null);
            duplicates = duplicates.pruned(index);
            event("summary", DeviceData.summary(index, revision, protectedPaths(), apkStates, duplicates));
            if (duplicates.computed) {
                event("dupDone", json("groups", duplicates.groupCount, "bytes", duplicates.extraBytes,
                    "skipped", duplicates.skipped, "revision", revision));
            }
            event("quarantine", quarantine.listJson());
            event("previewRemoved", json("revision", rev, "id", id, "qKeys", qKeys, "quarantined", useQuarantine));
            runOnUiThread(() -> { if (!closed) device(); });
            if (callback != null) callback.accept(true);
        });
    }

    private void findDuplicates(JSONObject options) {
        int generation = hashGeneration.incrementAndGet();
        files.execute(() -> {
            int version = options.optInt("revision", -1);
            FileIndex snapshot = index;
            if (snapshot == null || version != revision || !Environment.isExternalStorageManager()) {
                event("dupCancelled", json());
                message(Lang.t(this, "Pindai berkas kembali untuk mencari duplikat.", "Scan files again to find duplicates."));
                return;
            }
            event("dupWorking", json("count", 0, "revision", version));
            hashing.execute(() -> {
                try {
                    DuplicateFinder result = DuplicateFinder.find(snapshot, () -> generation != hashGeneration.get(),
                        n -> { if (generation == hashGeneration.get()) event("dupWorking", json("count", n, "revision", version)); });
                    if (generation != hashGeneration.get()) return;
                    files.execute(() -> {
                        if (generation != hashGeneration.get() || version != revision) return;
                        duplicates = result;
                        event("summary", DeviceData.summary(snapshot, revision, protectedPaths(), apkStates, result));
                        event("dupDone", json("groups", result.groupCount, "bytes", result.extraBytes,
                            "skipped", result.skipped, "revision", version));
                    });
                } catch (CancellationException ignored) {
                    // A new scan or the cancel button invalidates this result.
                } catch (RuntimeException e) {
                    if (generation == hashGeneration.get()) {
                        event("dupCancelled", json());
                        message(Lang.t(this, "Pemeriksaan duplikat terhenti. Coba lagi.", "Duplicate check stopped. Try again."));
                    }
                }
            });
        });
    }

    private void device() {
        JSONObject cap = DeviceData.capacity();
        long free = cap.optLong("free"), total = cap.optLong("total");
        event("device", json(
            "capacity", cap,
            "lowSpace", LowSpaceJob.isLow(free, total),
            "model", Build.MODEL,
            "androidVersion", Build.VERSION.RELEASE,
            "sdkInt", Build.VERSION.SDK_INT,
            "packageName", getPackageName(),
            "versionName", updater.currentVersionName(),
            "versionCode", updater.currentVersionCode(),
            "access", Environment.isExternalStorageManager(),
            "usage", DeviceData.usageGranted(this),
            "canInstall", getPackageManager().canRequestPackageInstalls()
        ));
    }

    private void clearThumbnails() {
        Thumbnails previous = thumbnails;
        thumbnails = null;
        if (previous != null) previous.cancel();
    }

    private void settings(String individual, String general, int code) {
        try {
            startActivityForResult(new Intent(individual, Uri.fromParts("package", getPackageName(), null)), code);
        } catch (ActivityNotFoundException | SecurityException first) {
            try { startActivityForResult(new Intent(general), code); }
            catch (ActivityNotFoundException | SecurityException second) {
                message(Lang.t(this, "Menu izin ini tidak tersedia di perangkat.", "This permission screen is unavailable."));
            }
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == FILE_ACCESS) {
            if (Environment.isExternalStorageManager()) scan();
            else message(Lang.t(this, "Akses berkas belum diberikan. Anda tetap bisa melihat aplikasi terpasang.",
                "File access was not granted. You can still inspect installed apps."));
        } else if (code == APP_ACCESS || code == APP_DETAIL) {
            loadApps(false);
            if (ready) device();
        } else if (code == INSTALL_ACCESS) {
            waitingInstallPermission = false;
            if (getPackageManager().canRequestPackageInstalls() && updater.hasPendingApk()) {
                launchPendingInstaller();
            }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        boolean access = Environment.isExternalStorageManager();
        if (hadAccess && !access) {
            clearThumbnails();
            hashGeneration.incrementAndGet();
            files.execute(() -> {
                index = null;
                apkStates = Collections.emptyMap();
                duplicates = new DuplicateFinder();
                lastMatchedIds = Collections.emptyList();
                revision++;
                event("reset", json());
            });
        }
        hadAccess = access;
        if (ready) {
            String resolved = resolvedTheme();
            applyNativeTheme(resolved);
            event("theme", json("theme", resolved, "themeSetting", themeSetting()));
            event("prefs", prefsJson());
            device();
        }
        if (waitingInstallPermission && getPackageManager().canRequestPackageInstalls() && updater.hasPendingApk()) {
            waitingInstallPermission = false;
            launchPendingInstaller();
        }
    }

    private void scan() {
        if (busy) return;
        busy = true;
        hashGeneration.incrementAndGet();
        clearThumbnails();
        event("scanning", json("count", 0));
        files.execute(() -> {
            try {
                quarantine.purgeExpired();
                FileIndex next = FileIndex.scan(Environment.getExternalStorageDirectory().toPath(),
                    n -> event("scanning", json("count", n)));
                index = next;
                apkStates = DeviceData.inspectApkStates(this, next);
                duplicates = new DuplicateFinder();
                lastMatchedIds = Collections.emptyList();
                thumbnails = new Thumbnails(next, ++revision);
                event("summary", DeviceData.summary(next, revision, protectedPaths(), apkStates, duplicates));
                event("quarantine", quarantine.listJson());
            } catch (IOException | RuntimeException e) {
                index = null;
                apkStates = Collections.emptyMap();
                revision++;
                event("reset", json());
                message(Lang.t(this, "Pemindaian terhenti. Periksa akses penyimpanan lalu coba lagi.",
                    "Scan stopped. Check storage access and try again."));
            } finally {
                runOnUiThread(() -> { if (!closed) { busy = false; device(); } });
            }
        });
    }

    private void loadApps(boolean silent) {
        if (appBusy) { pendingAppRefresh = true; return; }
        appBusy = true;
        if (!silent) event("loadingApps", json());
        applications.execute(() -> {
            try {
                JSONObject appsData = DeviceData.apps(this);
                event("apps", appsData);
                if (index != null) {
                    files.execute(() -> {
                        if (index != null) {
                            apkStates = DeviceData.inspectApkStates(this, index);
                            event("summary", DeviceData.summary(index, revision, protectedPaths(), apkStates, duplicates));
                        }
                    });
                }
            }
            catch (RuntimeException e) { if (!silent) event("appsError", json()); }
            finally {
                runOnUiThread(() -> {
                    appBusy = false;
                    if (pendingAppRefresh && !closed) { pendingAppRefresh = false; loadApps(false); }
                });
            }
        });
    }

    private void confirmRemoveEmptyDirs(JSONObject options) {
        int version = options.optInt("revision", -1);
        files.execute(() -> {
            if (index == null || version != revision || index.emptyDirs.isEmpty()) {
                message(Lang.t(this, "Tidak ada folder kosong untuk dihapus.", "No empty folders to delete."));
                return;
            }
            List<Path> targets = new ArrayList<>(index.emptyDirs);
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                dialogBuilder()
                    .setTitle(Lang.t(this,
                        "Hapus " + targets.size() + " folder kosong?",
                        "Delete " + Lang.countLabel(this, targets.size(), "folder kosong?", "empty folder?", "empty folders?")))
                    .setMessage(Lang.t(this, "Hanya folder yang benar-benar kosong (tanpa berkas tersembunyi) yang akan dihapus.",
                        "Only truly empty folders (with no hidden files) will be deleted."))
                    .setNegativeButton(Lang.t(this, "Batal", "Cancel"), null)
                    .setPositiveButton(Lang.t(this, "Hapus folder kosong", "Delete empty folders"),
                        (d, w) -> executeRemoveEmptyDirs(targets))
                    .show();
            });
        });
    }

    private void executeRemoveEmptyDirs(List<Path> targets) {
        busy = true;
        files.execute(() -> {
            int deleted = 0;
            for (Path dir : targets) {
                if (index != null && index.deleteEmptyDir(dir)) deleted++;
            }
            int finalDeleted = deleted;
            if (index != null) event("summary", DeviceData.summary(index, revision, protectedPaths(), apkStates, duplicates));
            runOnUiThread(() -> {
                if (!closed) {
                    busy = false;
                    device();
                    message(Lang.countLabel(this, finalDeleted, "folder kosong dihapus.", "empty folder removed.", "empty folders removed."));
                }
            });
        });
    }

    private void prepareRemoval(JSONObject options) {
        JSONArray ids = options.optJSONArray("ids");
        if (ids == null || ids.length() == 0 || ids.length() > 100) return;
        boolean useQuarantine = options.has("quarantine")
            ? options.optBoolean("quarantine")
            : prefs().getBoolean("quarantineMode", true);
        busy = true;
        files.execute(() -> {
            Set<Integer> unique = new LinkedHashSet<>();
            for (int i = 0; i < ids.length(); i++) unique.add(ids.optInt(i, -1));
            List<Integer> targetIds = new ArrayList<>();
            List<FileIndex.Entry> targets = new ArrayList<>();
            if (index != null && revision == options.optInt("revision", -1)) {
                for (int id : unique) {
                    if (id >= 0 && id < index.entries.size()) {
                        FileIndex.Entry e = index.entries.get(id);
                        if (!e.removed && !protectedPaths().contains(e.relative)) {
                            targetIds.add(id);
                            targets.add(e);
                        }
                    }
                }
            }
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                if (targets.size() != unique.size()) {
                    busy = false;
                    message(Lang.t(this, "Pilihan berubah atau berisi berkas yang dilindungi. Periksa kembali.",
                        "Selection changed or contains a protected file. Please review."));
                    return;
                }
                StringBuilder names = new StringBuilder();
                long bytes = 0;
                int maxShown = Math.min(20, targets.size());
                for (int i = 0; i < targets.size(); i++) {
                    FileIndex.Entry file = targets.get(i);
                    bytes += file.bytes;
                    if (i < maxShown) {
                        names.append("\n\n- ").append(file.name)
                            .append(" (").append(DeviceData.formatBytes(this, file.bytes)).append(")\n  ")
                            .append(file.relative);
                    }
                }
                if (targets.size() > maxShown) {
                    names.append("\n\n+ ").append(targets.size() - maxShown)
                        .append(Lang.t(this, " berkas lainnya", " more files"));
                }
                String totalStr = DeviceData.formatBytes(this, bytes);
                String countText = Lang.countLabel(this, targets.size(), "berkas?", "file?", "files?");
                String title = useQuarantine
                    ? Lang.t(this, "Karantina ", "Quarantine ") + countText
                    : Lang.t(this, "Hapus ", "Delete ") + countText;
                String msg = useQuarantine
                    ? Lang.t(this,
                        "Total " + totalStr + ". Berkas dipindahkan ke Karantina (" + Quarantine.KEEP_DAYS
                            + " hari) dan bisa dipulihkan kapan saja:" + names,
                        "Total " + totalStr + ". Files move to Quarantine (" + Quarantine.KEEP_DAYS
                            + " days) and can be restored anytime:" + names)
                    : Lang.t(this,
                        "Total " + totalStr + ". Berkas berikut dihapus permanen tanpa karantina:" + names,
                        "Total " + totalStr + ". These files will be permanently deleted without trash:" + names);

                AlertDialog.Builder dlg = dialogBuilder()
                    .setTitle(title)
                    .setMessage(msg)
                    .setNegativeButton(Lang.t(this, "Batal", "Cancel"), (d, w) -> busy = false)
                    .setOnCancelListener(d -> busy = false);
                if (useQuarantine) {
                    dlg.setPositiveButton(Lang.t(this, "Pindah ke karantina", "Move to quarantine"),
                        (d, w) -> remove(targetIds, targets, true));
                    dlg.setNeutralButton(Lang.t(this, "Hapus permanen", "Delete permanently"),
                        (d, w) -> remove(targetIds, targets, false));
                } else {
                    dlg.setPositiveButton(Lang.t(this, "Hapus permanen", "Delete permanently"),
                        (d, w) -> remove(targetIds, targets, false));
                }
                dlg.show();
            });
        });
    }

    private void remove(List<Integer> targetIds, List<FileIndex.Entry> targets, boolean useQuarantine) {
        event("removing", json());
        files.execute(() -> {
            List<String> affected = new ArrayList<>();
            JSONArray qKeys = new JSONArray();
            JSONArray failed = new JSONArray();
            long bytes = 0;
            for (int i = 0; i < targets.size(); i++) {
                FileIndex.Entry file = targets.get(i);
                int entryId = targetIds.get(i);
                if (index != null && !protectedPaths().contains(file.relative) && Environment.isExternalStorageManager()) {
                    if (useQuarantine) {
                        String key = quarantine.add(index, file, entryId);
                        if (key != null) {
                            qKeys.put(key);
                            bytes += file.bytes;
                            affected.add(file.path.toString());
                            continue;
                        }
                    } else if (index.deleteUnchanged(file)) {
                        bytes += file.bytes;
                        affected.add(file.path.toString());
                        continue;
                    }
                }
                failed.put(file.relative);
            }
            JSONObject result = json("time", System.currentTimeMillis(), "count", affected.size(),
                "bytes", bytes, "failed", failed.length(), "quarantined", useQuarantine, "qKeys", qKeys);
            recordHistory(result);
            if (!affected.isEmpty()) MediaScannerConnection.scanFile(this, affected.toArray(new String[0]), null, null);

            if (index != null) {
                duplicates = duplicates.pruned(index);
                event("summary", DeviceData.summary(index, revision, protectedPaths(), apkStates, duplicates));
                if (duplicates.computed) {
                    event("dupDone", json("groups", duplicates.groupCount, "bytes", duplicates.extraBytes,
                        "skipped", duplicates.skipped, "revision", revision));
                }
            }
            event("quarantine", quarantine.listJson());
            event("removed", json("result", result, "failedNames", failed));
            runOnUiThread(() -> {
                if (!closed) {
                    busy = false;
                    device();
                }
            });
        });
    }

    private void recordHistory(JSONObject result) {
        JSONArray log = new JSONArray().put(result);
        JSONArray previous = history();
        for (int i = 0; i < Math.min(19, previous.length()); i++) log.put(previous.opt(i));
        prefs().edit().putString("history", log.toString()).apply();
        event("history", log);
    }

    private void exportHistory() {
        JSONArray log = history();
        if (log.length() == 0) {
            message(Lang.t(this, "Belum ada riwayat pembersihan untuk diekspor.", "No cleanup history to export yet."));
            return;
        }
        StringBuilder sb = new StringBuilder(Lang.t(this, "Riwayat Pembersihan Lega (", "Lega Cleanup History (") + Build.MODEL + ")\n\n");
        for (int i = 0; i < log.length(); i++) {
            JSONObject row = log.optJSONObject(i);
            if (row == null) continue;
            boolean q = row.optBoolean("quarantined", false);
            int cnt = row.optInt("count");
            sb.append(i + 1).append(". ")
                .append(Lang.countLabel(this, cnt, q ? "berkas dikarantina (" : "berkas dihapus (",
                    q ? "file quarantined (" : "file deleted (", q ? "files quarantined (" : "files deleted ("))
                .append(DeviceData.formatBytes(this, row.optLong("bytes"))).append(')');
            if (row.optInt("failed") > 0) sb.append(", ").append(row.optInt("failed")).append(Lang.t(this, " gagal", " failed"));
            sb.append('\n');
        }
        Intent send = new Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, Lang.t(this, "Riwayat Pembersihan Lega", "Lega Cleanup History"))
            .putExtra(Intent.EXTRA_TEXT, sb.toString());
        try {
            startActivity(Intent.createChooser(send, Lang.t(this, "Bagikan riwayat", "Share history")));
        } catch (ActivityNotFoundException e) {
            message(Lang.t(this, "Aplikasi berbagi tidak tersedia.", "No sharing app available."));
        }
    }

    private JSONArray history() {
        try { return new JSONArray(prefs().getString("history", "[]")); }
        catch (JSONException error) { return new JSONArray(); }
    }

    private void message(String value) { event("message", json("text", value)); }

    private void event(String name, Object data) {
        String script = "window.LegaEvent && window.LegaEvent(" + JSONObject.quote(name) + ","
            + data.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")";
        runOnUiThread(() -> { if (!closed) web.evaluateJavascript(script, null); });
    }

    @Override public void onBackPressed() {
        if (ready) event("back", json()); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        closed = true;
        PreviewSession.clear(this);
        clearThumbnails();
        appIcons.clear();
        hashGeneration.incrementAndGet();
        hashing.shutdownNow();
        files.shutdownNow();
        applications.shutdownNow();
        network.shutdownNow();
        web.removeJavascriptInterface("LegaAndroid");
        web.destroy();
        super.onDestroy();
    }
}
