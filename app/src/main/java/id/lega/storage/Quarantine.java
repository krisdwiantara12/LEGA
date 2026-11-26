package id.lega.storage;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import static id.lega.storage.DeviceData.json;

/**
 * Moves files into a hidden folder on the same volume (a rename, so it is instant) and keeps a
 * manifest in preferences. The folder starts with a dot, so FileIndex never lists it.
 */
final class Quarantine {
    static final int KEEP_DAYS = 7;
    private static final long KEEP_MS = KEEP_DAYS * 86_400_000L;
    private static final String DIR_NAME = ".LegaKarantina";
    private static final String PREF = "quarantine";

    static final class RestoreResult {
        final String path;
        final int origId;
        final String origRelative;

        RestoreResult(String path, int origId, String origRelative) {
            this.path = path;
            this.origId = origId;
            this.origRelative = origRelative;
        }
    }

    private final Context context;
    private final SecureRandom random = new SecureRandom();

    Quarantine(Context context) { this.context = context.getApplicationContext(); }

    private SharedPreferences prefs() { return context.getSharedPreferences("local", Context.MODE_PRIVATE); }

    private static Path root() throws IOException {
        return Environment.getExternalStorageDirectory().toPath().toRealPath();
    }

    static Path location() throws IOException { return root().resolve(DIR_NAME); }

    private static Path folder() throws IOException {
        Path dir = location();
        Files.createDirectories(dir);
        Path marker = dir.resolve(".nomedia");
        if (!Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) Files.createFile(marker);
        return dir;
    }

    private JSONArray load() {
        try { return new JSONArray(prefs().getString(PREF, "[]")); }
        catch (JSONException e) { return new JSONArray(); }
    }

    private void save(JSONArray items) { prefs().edit().putString(PREF, items.toString()).commit(); }

    synchronized String add(FileIndex index, FileIndex.Entry entry, int origId) {
        try {
            if (entry.removed || !index.unchanged(entry)) return null;
            Path dir = folder();
            String ext = FileIndex.extension(entry.name);
            String key = System.currentTimeMillis() + "_" + Long.toHexString(random.nextLong() & Long.MAX_VALUE)
                + (ext.isEmpty() ? "" : "." + ext);
            Files.move(entry.path, dir.resolve(key));
            entry.removed = true;
            JSONArray items = load();
            items.put(json("key", key, "path", entry.relative, "name", entry.name, "kind", entry.kind,
                "bytes", entry.bytes, "time", System.currentTimeMillis(),
                "origId", origId, "modified", entry.modified));
            save(items);
            return key;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Resolves a safe file path inside .LegaKarantina for inspecting before restore or purge. */
    synchronized JSONObject findItemForPreview(String key) {
        if (key == null || key.isEmpty()) return null;
        JSONArray items = load();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || !key.equals(item.optString("key"))) continue;
            try {
                Path dir = location();
                Path stored = dir.resolve(key).normalize();
                if (stored.startsWith(dir) && Files.isRegularFile(stored, LinkOption.NOFOLLOW_LINKS)) {
                    return json("key", key, "name", item.optString("name"),
                        "origPath", item.optString("path"), "path", stored.toString(),
                        "bytes", Files.size(stored), "modified", Files.getLastModifiedTime(stored).toMillis());
                }
            } catch (IOException | SecurityException ignored) { }
            return null;
        }
        return null;
    }

    /** Returns details of the restored item, or null when the item could not be moved back. */
    synchronized RestoreResult restoreItem(String key) {
        JSONArray items = load();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || !item.optString("key").equals(key)) continue;
            try {
                Path base = root();
                Path source = location().resolve(item.optString("key")).normalize();
                String rel = item.optString("path");
                int origId = item.optInt("origId", -1);
                Path target = base.resolve(rel).normalize();
                if (!source.startsWith(location()) || !target.startsWith(base) || target.equals(base)) return null;
                target = freeName(target);
                Path parent = target.getParent();
                if (parent != null) Files.createDirectories(parent);
                Files.move(source, target);
                items.remove(i);
                save(items);
                return new RestoreResult(target.toString(), origId, rel);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    synchronized List<RestoreResult> restoreMany(List<String> keys) {
        List<RestoreResult> out = new ArrayList<>();
        if (keys == null) return out;
        for (String key : keys) {
            RestoreResult r = restoreItem(key);
            if (r != null) out.add(r);
        }
        return out;
    }

    synchronized List<RestoreResult> restoreAll() {
        List<String> keys = new ArrayList<>();
        JSONArray items = load();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null) keys.add(item.optString("key"));
        }
        return restoreMany(keys);
    }

    synchronized boolean purge(String key) {
        JSONArray items = load();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null || !item.optString("key").equals(key)) continue;
            deleteStored(item.optString("key"));
            items.remove(i);
            save(items);
            return true;
        }
        return false;
    }

    synchronized long purgeAll() {
        JSONArray items = load();
        long bytes = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            if (deleteStored(item.optString("key"))) bytes += item.optLong("bytes");
        }
        save(new JSONArray());
        return bytes;
    }

    /** Deletes items past the keep window and forgets entries whose file vanished. */
    synchronized void purgeExpired() {
        JSONArray items = load();
        if (items.length() == 0) return;
        long now = System.currentTimeMillis();
        JSONArray kept = new JSONArray();
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String key = item.optString("key");
            boolean expired = now - item.optLong("time") > KEEP_MS;
            if (expired) deleteStored(key);
            else if (storedExists(key)) kept.put(item);
        }
        if (kept.length() != items.length()) save(kept);
    }

    synchronized JSONObject listJson() {
        JSONArray items = load();
        JSONArray rows = new JSONArray();
        long bytes = 0, now = System.currentTimeMillis();
        for (int i = items.length() - 1; i >= 0; i--) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            bytes += item.optLong("bytes");
            if (rows.length() >= 300) continue;
            long left = Math.max(0, item.optLong("time") + KEEP_MS - now);
            rows.put(json("key", item.optString("key"), "name", item.optString("name"),
                "path", item.optString("path"), "kind", item.optString("kind", "other"),
                "bytes", item.optLong("bytes"), "time", item.optLong("time"),
                "daysLeft", (int) Math.ceil(left / 86_400_000d)));
        }
        return json("items", rows, "count", items.length(), "bytes", bytes, "keepDays", KEEP_DAYS);
    }

    private static boolean deleteStored(String key) {
        try {
            Path file = location().resolve(key).normalize();
            if (!file.startsWith(location()) || key.isEmpty()) return false;
            return Files.deleteIfExists(file);
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    private static boolean storedExists(String key) {
        try {
            return !key.isEmpty() && Files.exists(location().resolve(key), LinkOption.NOFOLLOW_LINKS);
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    private static Path freeName(Path target) {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return target;
        String name = target.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int n = 1; n < 1000; n++) {
            Path candidate = target.resolveSibling(stem + " (" + n + ")" + ext);
            if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) return candidate;
        }
        return target.resolveSibling(stem + " (" + System.currentTimeMillis() + ")" + ext);
    }
}
