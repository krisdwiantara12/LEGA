package id.lega.storage;

import android.app.AppOpsManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Environment;
import android.os.Process;
import android.os.StatFs;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class DeviceData {
    static JSONObject json(Object... pairs) {
        JSONObject result = new JSONObject();
        try {
            for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
        } catch (JSONException e) { throw new IllegalArgumentException(e); }
        return result;
    }

    static JSONObject capacity() {
        StatFs fs = new StatFs(Environment.getDataDirectory().getAbsolutePath());
        return json("total", fs.getTotalBytes(), "free", fs.getAvailableBytes());
    }

    static JSONObject summary(FileIndex index, int revision, Set<String> protectedPaths) {
        long bytes = 0, apkBytes = 0, junkBytes = 0;
        int count = 0, apks = 0, junkCount = 0;
        int waCount = 0, waSentCount = 0, tgCount = 0, ssCount = 0, srCount = 0;
        long waBytes = 0, waSentBytes = 0, tgBytes = 0, ssBytes = 0, srBytes = 0;
        Map<String, long[]> catMap = new LinkedHashMap<>();
        Map<String, long[]> folderMap = new HashMap<>();
        JSONArray top = new JSONArray();

        for (int i = 0; i < index.entries.size(); i++) {
            FileIndex.Entry file = index.entries.get(i);
            if (file.removed) continue;
            count++;
            bytes += file.bytes;
            if (file.kind.equals("apk")) { apkBytes += file.bytes; apks++; }
            if (FileIndex.isTempJunk(file)) { junkBytes += file.bytes; junkCount++; }

            if ((file.sources & FileIndex.SRC_WHATSAPP) != 0) { waCount++; waBytes += file.bytes; }
            if ((file.sources & FileIndex.SRC_WHATSAPP_SENT) != 0) { waSentCount++; waSentBytes += file.bytes; }
            if ((file.sources & FileIndex.SRC_TELEGRAM) != 0) { tgCount++; tgBytes += file.bytes; }
            if ((file.sources & FileIndex.SRC_SCREENSHOT) != 0) { ssCount++; ssBytes += file.bytes; }
            if ((file.sources & FileIndex.SRC_SCREENREC) != 0) { srCount++; srBytes += file.bytes; }

            long[] catStats = catMap.computeIfAbsent(file.kind, k -> new long[2]);
            catStats[0]++;
            catStats[1] += file.bytes;

            String bucket = folderBucket(file.relative);
            long[] fStats = folderMap.computeIfAbsent(bucket, k -> new long[2]);
            fStats[0]++;
            fStats[1] += file.bytes;

            if (top.length() < 3) {
                top.put(fileRow(i, file, protectedPaths, 0));
            }
        }

        List<Map.Entry<String, long[]>> catList = new ArrayList<>(catMap.entrySet());
        catList.sort((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]));
        JSONArray categories = new JSONArray();
        for (Map.Entry<String, long[]> e : catList) {
            categories.put(json("kind", e.getKey(), "count", e.getValue()[0], "bytes", e.getValue()[1]));
        }

        List<Map.Entry<String, long[]>> folderList = new ArrayList<>(folderMap.entrySet());
        folderList.sort((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]));
        JSONArray folders = new JSONArray();
        for (int i = 0; i < Math.min(20, folderList.size()); i++) {
            Map.Entry<String, long[]> e = folderList.get(i);
            folders.put(json("path", e.getKey(), "count", e.getValue()[0], "bytes", e.getValue()[1]));
        }

        JSONObject shortcuts = json(
            "wa", json("count", waCount, "bytes", waBytes),
            "wa_sent", json("count", waSentCount, "bytes", waSentBytes),
            "tg", json("count", tgCount, "bytes", tgBytes),
            "screenshot", json("count", ssCount, "bytes", ssBytes),
            "screenrec", json("count", srCount, "bytes", srBytes)
        );

        return json(
            "top", top,
            "count", count,
            "bytes", bytes,
            "apks", apks,
            "apkBytes", apkBytes,
            "junkCount", junkCount,
            "junkBytes", junkBytes,
            "emptyDirs", index.emptyDirs.size(),
            "categories", categories,
            "folders", folders,
            "shortcuts", shortcuts,
            "skipped", index.inaccessible,
            "revision", revision,
            "time", System.currentTimeMillis()
        );
    }

    static String folderBucket(String relative) {
        int slash1 = relative.indexOf('/');
        if (slash1 < 0) return "(root)";
        String seg1 = relative.substring(0, slash1);
        int slash2 = relative.indexOf('/', slash1 + 1);
        if (slash2 < 0) return seg1;
        String seg2 = relative.substring(0, slash2);
        if (seg2.equalsIgnoreCase("Android/media")) {
            int slash3 = relative.indexOf('/', slash2 + 1);
            return slash3 > 0 ? relative.substring(0, slash3) : seg2;
        }
        return seg2;
    }

    static JSONObject fileRow(int id, FileIndex.Entry file, Set<String> protectedPaths, int group) {
        return json("id", id, "name", file.name, "path", file.relative,
            "kind", file.kind, "bytes", file.bytes, "modified", file.modified,
            "locked", protectedPaths.contains(file.relative), "group", group);
    }

    static List<Integer> queryMatchingIds(FileIndex index, JSONObject options, Set<String> protectedPaths,
                                          DuplicateFinder duplicates) {
        List<Integer> matched = new ArrayList<>();
        if (index == null) return matched;

        String kind = options.optString("kind", "all");
        String query = options.optString("query").toLowerCase(Locale.ROOT);
        String folder = options.optString("folder", "");
        String source = options.optString("source", "all");
        String scope = options.optString("scope", "all");
        String sort = options.optString("sort", "size_desc");
        long min = Math.max(0, options.optLong("min"));
        int olderDays = Math.max(0, options.optInt("olderDays", 0));
        long cutoffMs = olderDays > 0 ? System.currentTimeMillis() - olderDays * 86_400_000L : Long.MAX_VALUE;
        boolean copies = scope.equals("duplicates");
        int sourceBit = sourceFlag(source);

        java.util.Iterator<Integer> ids = copies ? duplicates.groups.keySet().iterator() : null;
        int limit = copies ? duplicates.groups.size() : index.entries.size();
        for (int n = 0; n < limit; n++) {
            int i = copies ? ids.next() : n;
            FileIndex.Entry file = index.entries.get(i);
            if (file.removed) continue;
            if (file.bytes < min) continue;
            if (olderDays > 0 && file.modified > cutoffMs) continue;
            if (sourceBit != 0 && (file.sources & sourceBit) == 0) continue;
            if (scope.equals("locked") && !protectedPaths.contains(file.relative)) continue;
            if (scope.equals("junk") && !FileIndex.isTempJunk(file)) continue;
            if (!kind.equals("all") && !kind.equals(file.kind)) continue;
            if (!folder.isEmpty()) {
                if (folder.equals("(root)")) {
                    if (!file.folder.isEmpty()) continue;
                } else if (!file.folder.equals(folder) && !file.folder.startsWith(folder + "/")) {
                    continue;
                }
            }
            if (!query.isEmpty() && !file.relative.toLowerCase(Locale.ROOT).contains(query)) continue;
            matched.add(i);
        }

        if (!sort.equals("size_desc")) {
            matched.sort(comparatorFor(index, sort));
        }
        return matched;
    }

    private static int sourceFlag(String source) {
        switch (source) {
            case "wa": return FileIndex.SRC_WHATSAPP;
            case "wa_sent": return FileIndex.SRC_WHATSAPP_SENT;
            case "tg": return FileIndex.SRC_TELEGRAM;
            case "screenshot": return FileIndex.SRC_SCREENSHOT;
            case "screenrec": return FileIndex.SRC_SCREENREC;
            default: return 0;
        }
    }

    private static Comparator<Integer> comparatorFor(FileIndex index, String sort) {
        switch (sort) {
            case "size_asc":
                return Comparator.comparingLong((Integer id) -> index.entries.get(id).bytes)
                    .thenComparing(id -> index.entries.get(id).relative);
            case "date_desc":
                return Comparator.comparingLong((Integer id) -> index.entries.get(id).modified).reversed()
                    .thenComparing(id -> index.entries.get(id).relative);
            case "date_asc":
                return Comparator.comparingLong((Integer id) -> index.entries.get(id).modified)
                    .thenComparing(id -> index.entries.get(id).relative);
            case "name_asc":
                return Comparator.comparing((Integer id) -> index.entries.get(id).name.toLowerCase(Locale.ROOT))
                    .thenComparing(id -> index.entries.get(id).relative);
            default:
                return Comparator.comparingLong((Integer id) -> index.entries.get(id).bytes).reversed()
                    .thenComparing(id -> index.entries.get(id).relative);
        }
    }

    static JSONObject filePage(FileIndex index, int revision, JSONObject options, Set<String> protectedPaths,
                               DuplicateFinder duplicates, List<Integer> matched) {
        int offset = Math.max(0, options.optInt("offset"));
        JSONArray rows = new JSONArray();
        if (index != null && matched != null) {
            int end = Math.min(matched.size(), offset + 50);
            for (int pos = offset; pos < end; pos++) {
                int id = matched.get(pos);
                FileIndex.Entry file = index.entries.get(id);
                if (!file.removed) {
                    rows.put(fileRow(id, file, protectedPaths, duplicates.groups.getOrDefault(id, 0)));
                }
            }
        }
        int total = matched == null ? 0 : matched.size();
        return json("rows", rows, "total", total, "revision", revision, "token", options.optInt("token"));
    }

    static JSONObject selectVisibleBatch(FileIndex index, int revision, List<Integer> matched,
                                         Set<String> protectedPaths, DuplicateFinder duplicates) {
        JSONArray rows = new JSONArray();
        int totalSelectable = 0;
        if (index != null && matched != null) {
            for (int id : matched) {
                FileIndex.Entry file = index.entries.get(id);
                if (file.removed || protectedPaths.contains(file.relative)) continue;
                totalSelectable++;
                if (rows.length() < 100) {
                    rows.put(fileRow(id, file, protectedPaths, duplicates.groups.getOrDefault(id, 0)));
                }
            }
        }
        return json("rows", rows, "totalSelectable", totalSelectable, "revision", revision);
    }

    static JSONObject smartSelectDuplicates(FileIndex index, int revision, DuplicateFinder duplicates,
                                            Set<String> protectedPaths, String keepPolicy) {
        if (index == null || duplicates == null || duplicates.groups.isEmpty()) {
            return json("rows", new JSONArray(), "totalExtras", 0, "revision", revision);
        }
        Map<Integer, List<Integer>> byGroup = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> entry : duplicates.groups.entrySet()) {
            int id = entry.getKey();
            if (id < 0 || id >= index.entries.size() || index.entries.get(id).removed) continue;
            byGroup.computeIfAbsent(entry.getValue(), k -> new ArrayList<>()).add(id);
        }
        List<Integer> extras = new ArrayList<>();
        for (List<Integer> ids : byGroup.values()) {
            if (ids.size() < 2) continue;
            int keeperId = pickKeeper(index, ids, protectedPaths, keepPolicy);
            for (int id : ids) {
                if (id == keeperId) continue;
                FileIndex.Entry e = index.entries.get(id);
                if (!e.removed && !protectedPaths.contains(e.relative)) extras.add(id);
            }
        }
        JSONArray rows = new JSONArray();
        int cap = Math.min(100, extras.size());
        for (int i = 0; i < cap; i++) {
            int id = extras.get(i);
            rows.put(fileRow(id, index.entries.get(id), protectedPaths, duplicates.groups.getOrDefault(id, 0)));
        }
        return json("rows", rows, "totalExtras", extras.size(), "revision", revision);
    }

    private static int pickKeeper(FileIndex index, List<Integer> ids, Set<String> protectedPaths, String policy) {
        for (int id : ids) {
            if (protectedPaths.contains(index.entries.get(id).relative)) return id;
        }
        int best = ids.get(0);
        for (int i = 1; i < ids.size(); i++) {
            int cand = ids.get(i);
            FileIndex.Entry a = index.entries.get(best);
            FileIndex.Entry b = index.entries.get(cand);
            if ("oldest".equals(policy)) {
                if (b.modified < a.modified || (b.modified == a.modified && b.relative.compareTo(a.relative) < 0)) best = cand;
            } else {
                if (b.modified > a.modified || (b.modified == a.modified && b.relative.compareTo(a.relative) < 0)) best = cand;
            }
        }
        return best;
    }

    static JSONArray emptyDirsList(FileIndex index) {
        JSONArray out = new JSONArray();
        if (index == null) return out;
        List<String> rels = new ArrayList<>();
        for (Path p : index.emptyDirs) {
            rels.add(index.root.relativize(p).toString().replace('\\', '/'));
        }
        rels.sort(String::compareToIgnoreCase);
        for (int i = 0; i < Math.min(200, rels.size()); i++) out.put(rels.get(i));
        return out;
    }

    static boolean usageGranted(Context context) {
        AppOpsManager ops = context.getSystemService(AppOpsManager.class);
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(),
                context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    static JSONObject apps(Context context) {
        boolean usage = usageGranted(context);
        PackageManager pm = context.getPackageManager();
        StorageStatsManager stats = context.getSystemService(StorageStatsManager.class);
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Set<String> seen = new HashSet<>();
        List<JSONObject> rows = new ArrayList<>();
        long totalBytes = 0;
        for (ResolveInfo resolve : pm.queryIntentActivities(launcher, 0)) {
            ApplicationInfo app = resolve.activityInfo.applicationInfo;
            String pkg = app.packageName;
            if ((app.flags & ApplicationInfo.FLAG_SYSTEM) != 0 || !seen.add(pkg)) continue;
            long code = new File(app.sourceDir).length();
            if (app.splitSourceDirs != null) {
                for (String split : app.splitSourceDirs) code += new File(split).length();
            }
            long data = 0, cache = 0;
            boolean full = false;
            if (usage) {
                try {
                    StorageStats s = stats.queryStatsForPackage(app.storageUuid, pkg, Process.myUserHandle());
                    code = s.getAppBytes();
                    data = s.getDataBytes();
                    cache = s.getCacheBytes();
                    full = true;
                } catch (java.io.IOException | PackageManager.NameNotFoundException | RuntimeException ignored) {
                    // Packages may disappear during the query. Retain the APK estimate.
                }
            }
            String versionName = "";
            try {
                PackageInfo pi = pm.getPackageInfo(pkg, 0);
                if (pi.versionName != null) versionName = pi.versionName;
            } catch (PackageManager.NameNotFoundException ignored) { }

            long rowBytes = code + data;
            totalBytes += rowBytes;
            rows.add(json("name", app.loadLabel(pm).toString(), "pkg", pkg, "version", versionName,
                    "bytes", rowBytes, "code", code, "data", data, "cache", cache, "full", full));
        }
        rows.sort((a, b) -> {
            int cmp = Long.compare(b.optLong("bytes"), a.optLong("bytes"));
            return cmp != 0 ? cmp : a.optString("pkg").compareTo(b.optString("pkg"));
        });
        return json("rows", new JSONArray(rows), "usage", usage, "totalBytes", totalBytes);
    }
}
