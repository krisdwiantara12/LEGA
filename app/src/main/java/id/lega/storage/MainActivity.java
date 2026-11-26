package id.lega.storage;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.format.Formatter;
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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static id.lega.storage.DeviceData.json;

public class MainActivity extends Activity implements PreviewSession.SyncListener {
    private static final String ORIGIN = "https://lega.invalid/";
    private static final int FILE_ACCESS = 41, APP_ACCESS = 42, APP_DETAIL = 43, INSTALL_ACCESS = 44;

    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final ExecutorService applications = Executors.newSingleThreadExecutor();
    private final ExecutorService hashing = Executors.newSingleThreadExecutor();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final AtomicInteger hashGeneration = new AtomicInteger();

    private DuplicateFinder duplicates = new DuplicateFinder();
    private final AppIcons appIcons = new AppIcons();
    private UpdateManager updater;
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
        hadAccess = Environment.isExternalStorageManager();
        applyNativeTheme(currentTheme());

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

    private String currentTheme() {
        String t = getSharedPreferences("local", MODE_PRIVATE).getString("theme", "light");
        return "dark".equals(t) ? "dark" : "light";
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
                event("theme", json("theme", currentTheme()));
                event("history", history());
                event("updateConfig", updater.configJson());
                break;
            case "setTheme": {
                String next = "dark".equals(options.optString("theme")) ? "dark" : "light";
                getSharedPreferences("local", MODE_PRIVATE).edit().putString("theme", next).apply();
                applyNativeTheme(next);
                event("theme", json("theme", next));
                break;
            }
            case "scan":
                if (busy) return;
                if (Environment.isExternalStorageManager()) scan();
                else new AlertDialog.Builder(this).setTitle("Izinkan pemindaian berkas?")
                    .setMessage("Lega perlu akses semua file untuk mencari berkas besar dan installer APK di penyimpanan bersama. Anda memilih sendiri berkas yang akan dihapus.")
                    .setNegativeButton("Batal", null).setPositiveButton("Buka pengaturan", (d, w) ->
                        settings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                            Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, FILE_ACCESS)).show();
                break;
            case "fileAccessSettings":
                settings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION, FILE_ACCESS);
                break;
            case "page":
                files.execute(() -> {
                    List<Integer> matched = DeviceData.queryMatchingIds(index, options, protectedPaths(), duplicates);
                    lastMatchedIds = matched;
                    event("page", DeviceData.filePage(index, revision, options, protectedPaths(), duplicates, matched));
                });
                break;
            case "preview": case "protect": case "share":
                if (!busy) fileAction(command, options);
                else message("Tunggu hingga proses berkas selesai.");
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
                        message("Pindai ulang berkas terlebih dahulu.");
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
                        message("Pindai berkas terlebih dahulu.");
                        return;
                    }
                    event("emptyDirs", json("revision", revision, "total", index.emptyDirs.size(),
                        "dirs", DeviceData.emptyDirsList(index)));
                });
                break;
            case "removeEmptyDirs":
                if (!busy && Environment.isExternalStorageManager()) confirmRemoveEmptyDirs(options);
                else message("Pindai ulang dan periksa izin penyimpanan.");
                break;
            case "apps": loadApps(); break;
            case "usage":
                settings(Settings.ACTION_USAGE_ACCESS_SETTINGS, Settings.ACTION_USAGE_ACCESS_SETTINGS, APP_ACCESS);
                break;
            case "details":
                String pkg = options.optString("pkg");
                try {
                    if (getPackageManager().getLaunchIntentForPackage(pkg) != null)
                        startActivityForResult(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", pkg, null)), APP_DETAIL);
                    else message("Aplikasi sudah berubah. Muat ulang daftar.");
                } catch (ActivityNotFoundException e) { message("Pengaturan aplikasi tidak tersedia."); }
                break;
            case "remove":
                if (!busy && Environment.isExternalStorageManager()) prepareRemoval(options);
                else message("Pindai ulang dan periksa izin penyimpanan.");
                break;
            case "exportHistory":
                exportHistory();
                break;
            case "checkUpdate":
                network.execute(() -> updater.checkUpdate(this::event));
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
            case "cancelUpdate":
                updater.cancelDownload();
                break;
            case "setUpdateRepo": {
                String repo = options.optString("repo", "");
                String branch = options.optString("branch", "main");
                if (updater.saveRepoConfig(repo, branch)) {
                    event("updateConfig", updater.configJson());
                    message(repo.trim().isEmpty() ? "Pengaturan repositori dikembalikan ke bawaan." : "Repositori GitHub disimpan.");
                } else {
                    message("Format harus username/nama-repo, contoh: kris/Lega");
                }
                break;
            }
            case "openUrl": {
                String target = options.optString("url", "");
                if (UpdateManager.isAllowedGitHubUrl(target)) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(target)));
                    } catch (ActivityNotFoundException e) {
                        message("Browser tidak tersedia.");
                    }
                }
                break;
            }
            case "exit": finish(); break;
            default: break;
        }
    }

    private void promptInstallPermission() {
        if (closed || isFinishing()) return;
        new AlertDialog.Builder(this)
            .setTitle("Izinkan pemasangan pembaruan?")
            .setMessage("Android memerlukan izin pemasangan dari sumber ini agar Lega dapat memasang APK pembaruan.")
            .setNegativeButton("Batal", (d, w) -> event("updateStatus", json("state", "cancelled", "message", "Pemasangan pembaruan dibatalkan.")))
            .setPositiveButton("Buka pengaturan", (d, w) -> {
                waitingInstallPermission = true;
                try {
                    startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", getPackageName(), null)), INSTALL_ACCESS);
                } catch (ActivityNotFoundException e) {
                    waitingInstallPermission = false;
                    message("Menu izin sumber tidak dikenal tidak tersedia.");
                }
            }).show();
    }

    private void launchPendingInstaller() {
        if (closed || isFinishing() || !updater.hasPendingApk()) return;
        Intent install = updater.createInstallIntent();
        if (install == null) return;
        try {
            startActivity(install);
            event("updateStatus", json("state", "installing", "message", "Pemasang Android dibuka. Ikuti konfirmasi di layar untuk memperbarui."));
        } catch (ActivityNotFoundException | SecurityException e) {
            event("updateStatus", json("state", "error", "message", "Gagal membuka pemasang paket Android."));
        }
    }

    private Set<String> protectedPaths() {
        return getSharedPreferences("local", MODE_PRIVATE).getStringSet("protectedPaths", Collections.emptySet());
    }

    private void fileAction(String command, JSONObject options) {
        files.execute(() -> {
            int id = options.optInt("id", -1);
            try {
                if (!Environment.isExternalStorageManager() || index == null || revision != options.optInt("revision", -1)
                        || id < 0 || id >= index.entries.size()) throw new IOException();
                FileIndex.Entry f = index.entries.get(id);
                if (!index.unchanged(f)) throw new IOException();

                if (command.equals("protect")) {
                    Set<String> paths = new HashSet<>(protectedPaths());
                    boolean locked = options.optBoolean("locked");
                    if (locked) paths.add(f.relative); else paths.remove(f.relative);
                    if (!getSharedPreferences("local", MODE_PRIVATE).edit().putStringSet("protectedPaths", paths).commit()) {
                        message("Perubahan perlindungan gagal disimpan.");
                        return;
                    }
                    PreviewSession.updateProtected(revision, paths);
                    event("protected", json("revision", revision, "id", id, "locked", locked));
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
                            try { startActivity(Intent.createChooser(send, "Bagikan berkas")); }
                            catch (ActivityNotFoundException e) { message("Aplikasi berbagi tidak tersedia."); }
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
                message("Berkas berubah atau tidak dapat diakses. Pindai ulang.");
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
        getSharedPreferences("local", MODE_PRIVATE).edit().putStringSet("protectedPaths", paths).apply();
        event("protected", json("revision", rev, "id", id, "locked", locked));
    }

    @Override public void onSelectChanged(int rev, int id, boolean selected) {
        if (closed || index == null || rev != revision || id < 0 || id >= index.entries.size()) return;
        FileIndex.Entry f = index.entries.get(id);
        event("previewSelect", json("revision", rev, "selected", selected,
            "file", DeviceData.fileRow(id, f, protectedPaths(), duplicates.groups.getOrDefault(id, 0))));
    }

    private void findDuplicates(JSONObject options) {
        int generation = hashGeneration.incrementAndGet();
        files.execute(() -> {
            int version = options.optInt("revision", -1);
            FileIndex snapshot = index;
            if (snapshot == null || version != revision || !Environment.isExternalStorageManager()) {
                event("dupCancelled", json());
                message("Pindai berkas kembali untuk mencari duplikat.");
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
                        event("dupDone", json("groups", result.groupCount, "bytes", result.extraBytes,
                            "skipped", result.skipped, "revision", version));
                    });
                } catch (CancellationException ignored) {
                    // A new scan or the cancel button invalidates this result.
                } catch (RuntimeException e) {
                    if (generation == hashGeneration.get()) {
                        event("dupCancelled", json());
                        message("Pemeriksaan duplikat terhenti. Coba lagi.");
                    }
                }
            });
        });
    }

    private void device() {
        event("device", json(
            "capacity", DeviceData.capacity(),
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
            catch (ActivityNotFoundException | SecurityException second) { message("Menu izin ini tidak tersedia di perangkat."); }
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == FILE_ACCESS) {
            if (Environment.isExternalStorageManager()) scan();
            else message("Akses berkas belum diberikan. Anda tetap bisa melihat aplikasi terpasang.");
        } else if (code == APP_ACCESS || code == APP_DETAIL) {
            loadApps();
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
                duplicates = new DuplicateFinder();
                lastMatchedIds = Collections.emptyList();
                revision++;
                event("reset", json());
            });
        }
        hadAccess = access;
        if (ready) device();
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
                FileIndex next = FileIndex.scan(Environment.getExternalStorageDirectory().toPath(),
                    n -> event("scanning", json("count", n)));
                index = next;
                duplicates = new DuplicateFinder();
                lastMatchedIds = Collections.emptyList();
                thumbnails = new Thumbnails(next, ++revision);
                event("summary", DeviceData.summary(next, revision, protectedPaths()));
            } catch (IOException | RuntimeException e) {
                index = null;
                revision++;
                event("reset", json());
                message("Pemindaian terhenti. Periksa akses penyimpanan lalu coba lagi.");
            } finally {
                runOnUiThread(() -> { if (!closed) { busy = false; device(); } });
            }
        });
    }

    private void loadApps() {
        if (appBusy) { pendingAppRefresh = true; return; }
        appBusy = true;
        event("loadingApps", json());
        applications.execute(() -> {
            try { event("apps", DeviceData.apps(this)); }
            catch (RuntimeException e) { event("appsError", json()); }
            finally {
                runOnUiThread(() -> {
                    appBusy = false;
                    if (pendingAppRefresh && !closed) { pendingAppRefresh = false; loadApps(); }
                });
            }
        });
    }

    private void confirmRemoveEmptyDirs(JSONObject options) {
        int version = options.optInt("revision", -1);
        files.execute(() -> {
            if (index == null || version != revision || index.emptyDirs.isEmpty()) {
                message("Tidak ada folder kosong untuk dihapus.");
                return;
            }
            List<Path> targets = new ArrayList<>(index.emptyDirs);
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                new AlertDialog.Builder(this)
                    .setTitle("Hapus " + targets.size() + " folder kosong?")
                    .setMessage("Hanya folder yang benar-benar kosong (tanpa berkas tersembunyi) yang akan dihapus.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus folder kosong", (d, w) -> executeRemoveEmptyDirs(targets))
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
            runOnUiThread(() -> {
                if (!closed) {
                    busy = false;
                    message(finalDeleted + " folder kosong dihapus.");
                    scan();
                }
            });
        });
    }

    private void prepareRemoval(JSONObject options) {
        JSONArray ids = options.optJSONArray("ids");
        if (ids == null || ids.length() == 0 || ids.length() > 100) return;
        busy = true;
        files.execute(() -> {
            Set<Integer> unique = new LinkedHashSet<>();
            for (int i = 0; i < ids.length(); i++) unique.add(ids.optInt(i, -1));
            List<FileIndex.Entry> targets = new ArrayList<>();
            if (index != null && revision == options.optInt("revision", -1)) {
                for (int id : unique) {
                    if (id >= 0 && id < index.entries.size() && !protectedPaths().contains(index.entries.get(id).relative))
                        targets.add(index.entries.get(id));
                }
            }
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                if (targets.size() != unique.size()) {
                    busy = false;
                    message("Pilihan berubah atau berisi berkas yang dilindungi. Periksa kembali.");
                    return;
                }
                StringBuilder names = new StringBuilder();
                long bytes = 0;
                for (FileIndex.Entry file : targets) {
                    names.append("\n\n").append(file.relative);
                    bytes += file.bytes;
                }
                new AlertDialog.Builder(this).setTitle("Hapus " + targets.size() + " berkas?")
                    .setMessage("Total " + Formatter.formatShortFileSize(this, bytes)
                        + ". Berkas berikut akan dihapus permanen." + names)
                    .setNegativeButton("Batal", (d, w) -> busy = false)
                    .setOnCancelListener(d -> busy = false)
                    .setPositiveButton("Hapus permanen", (d, w) -> remove(targets)).show();
            });
        });
    }

    private void remove(List<FileIndex.Entry> targets) {
        event("removing", json());
        files.execute(() -> {
            List<String> removed = new ArrayList<>();
            JSONArray failed = new JSONArray();
            long bytes = 0;
            for (FileIndex.Entry file : targets) {
                if (index != null && !protectedPaths().contains(file.relative)
                        && Environment.isExternalStorageManager() && index.deleteUnchanged(file)) {
                    bytes += file.bytes;
                    removed.add(file.path.toString());
                } else failed.put(file.relative);
            }
            JSONObject result = json("time", System.currentTimeMillis(), "count", removed.size(),
                "bytes", bytes, "failed", failed.length());
            JSONArray log = new JSONArray().put(result);
            JSONArray previous = history();
            for (int i = 0; i < Math.min(19, previous.length()); i++) log.put(previous.opt(i));
            getSharedPreferences("local", MODE_PRIVATE).edit().putString("history", log.toString()).apply();
            if (!removed.isEmpty()) MediaScannerConnection.scanFile(this, removed.toArray(new String[0]), null, null);
            event("history", log);
            event("removed", json("result", result, "failedNames", failed));
            runOnUiThread(() -> { if (!closed) { busy = false; scan(); } });
        });
    }

    private void exportHistory() {
        JSONArray log = history();
        if (log.length() == 0) {
            message("Belum ada riwayat pembersihan untuk diekspor.");
            return;
        }
        StringBuilder sb = new StringBuilder("Riwayat Pembersihan Lega (" + Build.MODEL + ")\n\n");
        for (int i = 0; i < log.length(); i++) {
            JSONObject row = log.optJSONObject(i);
            if (row == null) continue;
            sb.append(i + 1).append(". ")
                .append(row.optInt("count")).append(" berkas dihapus (")
                .append(Formatter.formatShortFileSize(this, row.optLong("bytes"))).append(')');
            if (row.optInt("failed") > 0) sb.append(", ").append(row.optInt("failed")).append(" gagal");
            sb.append('\n');
        }
        Intent send = new Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Riwayat Pembersihan Lega")
            .putExtra(Intent.EXTRA_TEXT, sb.toString());
        try {
            startActivity(Intent.createChooser(send, "Bagikan riwayat"));
        } catch (ActivityNotFoundException e) {
            message("Aplikasi berbagi tidak tersedia.");
        }
    }

    private JSONArray history() {
        try { return new JSONArray(getSharedPreferences("local", MODE_PRIVATE).getString("history", "[]")); }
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
