package id.lega.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

final class DuplicateFinder {
    final Map<Integer,Integer> groups = new LinkedHashMap<>();
    int groupCount, skipped;
    long extraBytes;

    static DuplicateFinder find(FileIndex index, BooleanSupplier cancelled, IntConsumer progress) {
        DuplicateFinder result = new DuplicateFinder();
        MessageDigest sha;
        try { sha = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        byte[] buffer = new byte[128 * 1024];
        int start = 0, checked = 0;
        long lastUpdate = 0;
        while (start < index.entries.size()) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            long bytes = index.entries.get(start).bytes;
            int end = start + 1;
            while (end < index.entries.size() && index.entries.get(end).bytes == bytes) end++;
            if (end - start > 1 && bytes > 0) {
                Map<String,List<Integer>> matches = new LinkedHashMap<>();
                for (int id = start; id < end; id++) {
                    FileIndex.Entry file = index.entries.get(id);
                    try {
                        if (!index.unchanged(file)) throw new IOException();
                        sha.reset();
                        try (InputStream stream = Files.newInputStream(file.path, LinkOption.NOFOLLOW_LINKS)) {
                            int n;
                            while ((n = stream.read(buffer)) >= 0) {
                                if (cancelled.getAsBoolean()) throw new CancellationException();
                                sha.update(buffer, 0, n);
                            }
                        }
                        if (!index.unchanged(file)) throw new IOException();
                        String hash = Base64.getEncoder().encodeToString(sha.digest());
                        matches.computeIfAbsent(hash, k -> new ArrayList<>()).add(id);
                    } catch (IOException | SecurityException error) { result.skipped++; }
                    checked++;
                    long now = System.nanoTime();
                    if (now - lastUpdate > 300_000_000L) { progress.accept(checked); lastUpdate = now; }
                }
                for (List<Integer> ids : matches.values()) {
                    if (ids.size() < 2) continue;
                    result.groupCount++;
                    for (int id : ids) result.groups.put(id, result.groupCount);
                    result.extraBytes += bytes * (ids.size() - 1L);
                }
            }
            start = end;
        }
        return result;
    }
}
