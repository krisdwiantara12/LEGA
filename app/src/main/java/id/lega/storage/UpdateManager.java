package id.lega.storage;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

import static id.lega.storage.DeviceData.json;

final class UpdateManager {
    private static final Pattern REPO_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$");
    private static final Pattern BRANCH_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]+$");
    private static final int CONNECT_TIMEOUT_MS = 12_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final long AUTO_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000;

    interface Callback {
        void onEvent(String event, JSONObject data);
    }

    private final Context context;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private volatile File downloadedApk;

    UpdateManager(Context context) {
        this.context = context.getApplicationContext();
    }

    static String normalizeRepo(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        s = s.replaceFirst("^https?://(www\\.)?github\\.com/", "");
        if (s.endsWith(".git")) s = s.substring(0, s.length() - 4);
        int slash = s.indexOf('/');
        if (slash > 0) {
            int second = s.indexOf('/', slash + 1);
            if (second > 0) s = s.substring(0, second);
        }
        return REPO_PATTERN.matcher(s).matches() ? s : "";
    }

    static String normalizeBranch(String raw) {
        if (raw == null) return "main";
        String s = raw.trim();
        return BRANCH_PATTERN.matcher(s).matches() ? s : "main";
    }

    JSONObject configJson() {
        SharedPreferences prefs = context.getSharedPreferences("local", Context.MODE_PRIVATE);
        String defaultRepo = normalizeRepo(BuildConfig.GITHUB_REPO);
        String savedRepo = normalizeRepo(prefs.getString("githubRepo", ""));
        String repo = savedRepo.isEmpty() ? defaultRepo : savedRepo;
        String defaultBranch = normalizeBranch(BuildConfig.GITHUB_BRANCH);
        String savedBranch = prefs.getString("githubBranch", "");
        String branch = savedBranch.isEmpty() ? defaultBranch : normalizeBranch(savedBranch);
        return json(
            "repo", repo,
            "branch", branch,
            "defaultRepo", defaultRepo,
            "configured", !repo.isEmpty(),
            "lastCheck", prefs.getLong("lastUpdateCheck", 0),
            "versionName", currentVersionName(),
            "versionCode", currentVersionCode(),
            "hasPendingApk", hasPendingApk()
        );
    }

    boolean shouldAutoCheck() {
        SharedPreferences prefs = context.getSharedPreferences("local", Context.MODE_PRIVATE);
        if (!prefs.getBoolean("autoCheckUpdate", true)) return false;
        if (configJson().optString("repo").isEmpty()) return false;
        long last = prefs.getLong("lastUpdateCheck", 0);
        return System.currentTimeMillis() - last >= AUTO_CHECK_INTERVAL_MS;
    }

    boolean saveRepoConfig(String rawRepo, String rawBranch) {
        SharedPreferences.Editor editor = context.getSharedPreferences("local", Context.MODE_PRIVATE).edit();
        if (rawRepo == null || rawRepo.trim().isEmpty()) {
            editor.remove("githubRepo");
            editor.remove("githubBranch");
            return editor.commit();
        }
        String normalized = normalizeRepo(rawRepo);
        if (normalized.isEmpty()) return false;
        editor.putString("githubRepo", normalized);
        editor.putString("githubBranch", normalizeBranch(rawBranch));
        return editor.commit();
    }

    String currentVersionName() {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : BuildConfig.VERSION_NAME;
        } catch (PackageManager.NameNotFoundException e) {
            return BuildConfig.VERSION_NAME;
        }
    }

    long currentVersionCode() {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pi.getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            return BuildConfig.VERSION_CODE;
        }
    }

    void checkUpdate(boolean silent, Callback cb) {
        JSONObject cfg = configJson();
        String repo = cfg.optString("repo");
        String branch = cfg.optString("branch", "main");
        if (repo.isEmpty()) {
            if (!silent) {
                cb.onEvent("updateStatus", json(
                    "state", "unconfigured",
                    "message", Lang.t(context,
                        "Repositori GitHub belum diatur. Isi username/nama-repo untuk mengaktifkan pengecekan pembaruan.",
                        "GitHub repository is not configured yet. Enter owner/repo to enable update checks.")
                ));
            }
            return;
        }
        if (!silent) {
            cb.onEvent("updateStatus", json("state", "checking",
                "message", Lang.t(context, "Memeriksa pembaruan di GitHub...", "Checking GitHub for updates...")));
        }

        try {
            JSONObject manifest = fetchBranchManifest(repo, branch);
            if (manifest == null && branch.equals("main")) {
                manifest = fetchBranchManifest(repo, "master");
                if (manifest != null) branch = "master";
            }
            JSONObject result = manifest != null
                ? parseManifestResult(repo, branch, manifest)
                : fetchLatestReleaseResult(repo);

            if (result == null) {
                if (!silent) {
                    cb.onEvent("updateStatus", json(
                        "state", "error",
                        "message", Lang.t(context,
                            "Berkas update.json maupun GitHub Release belum ditemukan di repositori " + repo + ".",
                            "Neither update.json nor a GitHub Release was found in " + repo + ".")
                    ));
                }
                return;
            }
            long now = System.currentTimeMillis();
            context.getSharedPreferences("local", Context.MODE_PRIVATE).edit().putLong("lastUpdateCheck", now).apply();
            result.put("checkedAt", now);
            result.put("silent", silent);
            result.put("hasPendingApk", hasPendingApk());
            cb.onEvent("updateStatus", result);
        } catch (IOException | JSONException e) {
            if (!silent) {
                cb.onEvent("updateStatus", json(
                    "state", "error",
                    "message", Lang.t(context,
                        "Gagal terhubung ke GitHub. Periksa koneksi internet atau nama repositori (" + repo + ").",
                        "Could not reach GitHub. Check your internet connection or repository (" + repo + ").")
                ));
            }
        }
    }

    private JSONObject fetchBranchManifest(String repo, String branch) throws IOException, JSONException {
        String url = "https://raw.githubusercontent.com/" + repo + "/" + branch + "/update.json?t=" + System.currentTimeMillis();
        String raw = getText(url);
        if (raw == null) return null;
        return new JSONObject(raw);
    }

    private JSONObject parseManifestResult(String repo, String branch, JSONObject m) throws JSONException {
        long remoteCode = m.optLong("versionCode", 0);
        String remoteName = m.optString("versionName", "").trim();
        String apkUrl = m.optString("apkUrl", "").trim();
        String apkFile = m.optString("apkFile", "").trim();
        if (apkUrl.isEmpty() && !apkFile.isEmpty()) {
            String cleanPath = apkFile.replaceFirst("^/+", "");
            apkUrl = "https://raw.githubusercontent.com/" + repo + "/" + branch + "/" + cleanPath;
        }
        String sha256 = m.optString("sha256", "").trim().toLowerCase(Locale.ROOT);
        String releasedAt = m.optString("releasedAt", "").trim();
        int minSdk = m.optInt("minSdk", 30);
        String changelogId = extractChangelog(m.opt("changelog"));
        String changelogEn = extractChangelog(m.opt("changelogEn"));
        String changelog = "en".equals(Lang.code(context)) && !changelogEn.isEmpty() ? changelogEn : changelogId;

        return buildComparisonResult("update.json (" + branch + ")", remoteCode, remoteName, apkUrl,
            sha256, 0, releasedAt, minSdk, changelog, "https://github.com/" + repo);
    }

    private JSONObject fetchLatestReleaseResult(String repo) throws IOException, JSONException {
        String raw = getText("https://api.github.com/repos/" + repo + "/releases/latest");
        if (raw == null) return null;
        JSONObject rel = new JSONObject(raw);
        String tag = rel.optString("tag_name", "").trim();
        String remoteName = tag.replaceFirst("^[vV]", "");
        String published = rel.optString("published_at", "");
        if (published.length() >= 10) published = published.substring(0, 10);
        String changelog = rel.optString("body", "").trim();

        String apkUrl = "";
        long size = 0;
        JSONArray assets = rel.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "");
                if (name.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                    apkUrl = asset.optString("browser_download_url", "");
                    size = asset.optLong("size", 0);
                    break;
                }
            }
        }
        return buildComparisonResult("GitHub Releases", 0, remoteName, apkUrl, "", size,
            published, 30, changelog, rel.optString("html_url", "https://github.com/" + repo + "/releases"));
    }

    private JSONObject buildComparisonResult(String source, long remoteCode, String remoteName, String apkUrl,
                                             String sha256, long bytes, String releasedAt, int minSdk,
                                             String changelog, String pageUrl) {
        long curCode = currentVersionCode();
        String curName = currentVersionName();
        boolean newer = remoteCode > 0 ? remoteCode > curCode : compareVersions(remoteName, curName) > 0;
        boolean sdkOk = Build.VERSION.SDK_INT >= minSdk;
        boolean hasValidUrl = isAllowedGitHubUrl(apkUrl);

        String state = newer ? (sdkOk && hasValidUrl ? "available" : "incompatible") : "uptodate";
        String msg;
        if (!newer) {
            msg = Lang.t(context, "Anda sudah memakai versi terbaru (v" + curName + ").",
                "You are already on the latest version (v" + curName + ").");
        } else if (!sdkOk) {
            msg = Lang.t(context, "Versi baru (v" + remoteName + ") membutuhkan Android API " + minSdk + " ke atas.",
                "New version (v" + remoteName + ") requires Android API " + minSdk + " or higher.");
        } else if (!hasValidUrl) {
            msg = Lang.t(context, "Versi baru (v" + remoteName + ") terdeteksi, tetapi tautan unduhan APK GitHub tidak valid.",
                "New version (v" + remoteName + ") found, but the GitHub APK download URL is invalid.");
        } else {
            msg = Lang.t(context, "Pembaruan v" + remoteName + " tersedia.",
                "Update v" + remoteName + " is available.");
        }

        return json(
            "state", state,
            "source", source,
            "currentVersion", curName,
            "currentCode", curCode,
            "latestVersion", remoteName.isEmpty() ? String.valueOf(remoteCode) : remoteName,
            "latestCode", remoteCode,
            "apkUrl", apkUrl,
            "sha256", sha256,
            "bytes", bytes,
            "releasedAt", releasedAt,
            "changelog", changelog,
            "pageUrl", pageUrl,
            "message", msg
        );
    }

    private static String extractChangelog(Object raw) {
        if (raw instanceof JSONArray) {
            JSONArray arr = (JSONArray) raw;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                String line = arr.optString(i, "").trim();
                if (!line.isEmpty()) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append("- ").append(line);
                }
            }
            return sb.toString();
        }
        return raw == null ? "" : raw.toString().trim();
    }

    static int compareVersions(String a, String b) {
        if (a == null || b == null) return 0;
        String[] pa = a.split("[^0-9]+");
        String[] pb = b.split("[^0-9]+");
        int max = Math.max(pa.length, pb.length);
        for (int i = 0; i < max; i++) {
            int va = i < pa.length && !pa[i].isEmpty() ? safeInt(pa[i]) : 0;
            int vb = i < pb.length && !pb[i].isEmpty() ? safeInt(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static int safeInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    static boolean isAllowedGitHubUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        Uri uri = Uri.parse(url);
        if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
        String host = uri.getHost();
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return h.equals("github.com")
            || h.equals("raw.githubusercontent.com")
            || h.equals("api.github.com")
            || h.equals("objects.githubusercontent.com")
            || h.equals("media.githubusercontent.com")
            || h.equals("release-assets.githubusercontent.com")
            || h.equals("github-releases.githubusercontent.com");
    }

    void cancelDownload() { cancelled.set(true); }

    void downloadAndInstall(String apkUrl, String expectedSha256, Callback cb) {
        if (!isAllowedGitHubUrl(apkUrl)) {
            cb.onEvent("updateStatus", json("state", "error",
                "message", Lang.t(context, "Tautan APK bukan berasal dari domain resmi GitHub.",
                    "APK URL is not from an official GitHub domain.")));
            return;
        }
        cancelled.set(false);
        downloadedApk = null;
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) {
            cb.onEvent("updateStatus", json("state", "error",
                "message", Lang.t(context, "Gagal menyiapkan folder unduhan sementara.",
                    "Could not prepare temporary download folder.")));
            return;
        }
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) f.delete();
        }
        File part = new File(dir, "lega-update.apk.part");
        File dest = new File(dir, "lega-update.apk");

        HttpURLConnection conn = null;
        try {
            conn = openWithRedirects(apkUrl, "application/vnd.android.package-archive,application/octet-stream");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                cb.onEvent("updateStatus", json("state", "error",
                    "message", Lang.t(context,
                        "Unduhan gagal (HTTP " + code + "). Pastikan file APK sudah di-push ke GitHub.",
                        "Download failed (HTTP " + code + "). Make sure the APK is pushed to GitHub.")));
                return;
            }
            long total = conn.getContentLengthLong();
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16 * 1024];
            long received = 0;
            long lastEmit = 0;
            cb.onEvent("updateProgress", json("downloaded", 0L, "total", total, "percent", total > 0 ? 0 : -1));

            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(part)) {
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelled.get()) {
                        part.delete();
                        cb.onEvent("updateStatus", json("state", "cancelled",
                            "message", Lang.t(context, "Unduhan pembaruan dibatalkan.", "Update download cancelled.")));
                        return;
                    }
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    received += n;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit >= 160) {
                        int pct = total > 0 ? (int) Math.min(99, (received * 100L) / total) : -1;
                        cb.onEvent("updateProgress", json("downloaded", received, "total", total, "percent", pct));
                        lastEmit = now;
                    }
                }
            }

            if (expectedSha256 != null && !expectedSha256.isEmpty()) {
                String actual = toHex(sha.digest());
                if (!actual.equalsIgnoreCase(expectedSha256)) {
                    part.delete();
                    cb.onEvent("updateStatus", json("state", "error",
                        "message", Lang.t(context,
                            "Verifikasi SHA-256 APK gagal. Unduhan dibatalkan demi keamanan.",
                            "APK SHA-256 check failed. Download cancelled for safety.")));
                    return;
                }
            }
            if (!part.renameTo(dest)) {
                part.delete();
                cb.onEvent("updateStatus", json("state", "error",
                    "message", Lang.t(context, "Gagal menyimpan paket pembaruan.", "Could not save update package.")));
                return;
            }

            PackageManager pm = context.getPackageManager();
            PackageInfo pkg = pm.getPackageArchiveInfo(dest.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (pkg == null || !context.getPackageName().equals(pkg.packageName)) {
                dest.delete();
                cb.onEvent("updateStatus", json("state", "error",
                    "message", Lang.t(context, "Berkas yang diunduh bukan paket APK resmi Lega.",
                        "Downloaded file is not an official Lega APK.")));
                return;
            }
            if (pkg.getLongVersionCode() < currentVersionCode()) {
                dest.delete();
                cb.onEvent("updateStatus", json("state", "error",
                    "message", Lang.t(context, "Versi APK unduhan lebih lama dari yang terpasang.",
                        "Downloaded APK version is older than the installed build.")));
                return;
            }
            if (!signaturesMatch(pm, context.getPackageName(), pkg)) {
                dest.delete();
                cb.onEvent("updateStatus", json("state", "error",
                    "message", Lang.t(context,
                        "Tanda tangan APK pembaruan berbeda dengan versi terpasang. Gunakan APK dengan keystore yang sama.",
                        "Update APK signature differs from the installed build. Use an APK signed with the same key.")));
                return;
            }

            downloadedApk = dest;
            cb.onEvent("updateProgress", json("downloaded", received, "total", received, "percent", 100));
            cb.onEvent("updateConfig", configJson());
            if (pm.canRequestPackageInstalls()) {
                cb.onEvent("updateReady", json("ready", true));
            } else {
                cb.onEvent("needInstallPermission", json("ready", true));
            }
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
            part.delete();
            cb.onEvent("updateStatus", json("state", "error",
                "message", Lang.t(context, "Unduhan terganggu: ", "Download interrupted: ") + e.getMessage()));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean signaturesMatch(PackageManager pm, String packageName, PackageInfo downloaded) {
        try {
            PackageInfo installed = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES);
            SigningInfo instInfo = installed.signingInfo;
            SigningInfo dlInfo = downloaded.signingInfo;
            if (instInfo == null || dlInfo == null) return true;
            Signature[] instSigs = instInfo.getApkContentsSigners();
            Signature[] dlSigs = dlInfo.getApkContentsSigners();
            if (instSigs == null || dlSigs == null || instSigs.length == 0 || dlSigs.length == 0) return false;
            return Arrays.equals(instSigs[0].toByteArray(), dlSigs[0].toByteArray());
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
            return true;
        }
    }

    boolean hasPendingApk() {
        if (downloadedApk != null && downloadedApk.isFile()) return true;
        File cached = new File(new File(context.getCacheDir(), "updates"), "lega-update.apk");
        if (cached.isFile()) {
            PackageInfo pkg = context.getPackageManager().getPackageArchiveInfo(cached.getAbsolutePath(), 0);
            if (pkg != null && context.getPackageName().equals(pkg.packageName) && pkg.getLongVersionCode() > currentVersionCode()) {
                downloadedApk = cached;
                return true;
            }
        }
        return false;
    }

    Intent createInstallIntent() {
        if (!hasPendingApk()) return null;
        Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".preview", downloadedApk);
        return new Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private String getText(String url) throws IOException {
        HttpURLConnection conn = null;
        try {
            conn = openWithRedirects(url, "application/json");
            int code = conn.getResponseCode();
            if (code == 404) return null;
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > 512 * 1024) throw new IOException("Response too large.");
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private HttpURLConnection openWithRedirects(String initialUrl, String accept) throws IOException {
        String current = initialUrl;
        for (int hop = 0; hop < 6; hop++) {
            if (!isAllowedGitHubUrl(current)) throw new IOException("Disallowed host: " + current);
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "Lega-Android/" + currentVersionName());
            conn.setRequestProperty("Accept", accept);
            conn.setRequestProperty("Cache-Control", "no-cache");
            int status = conn.getResponseCode();
            if (status == HttpURLConnection.HTTP_MOVED_TEMP
                    || status == HttpURLConnection.HTTP_MOVED_PERM
                    || status == HttpURLConnection.HTTP_SEE_OTHER
                    || status == 307 || status == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isEmpty()) throw new IOException("Empty redirect.");
                current = new URL(new URL(current), location).toString();
                continue;
            }
            return conn;
        }
        throw new IOException("Too many redirects.");
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }
}
