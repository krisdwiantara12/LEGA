package id.lega.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

public final class FileIndexCheck {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("lega-index-test");
        try {
            Files.createDirectories(root.resolve("Download"));
            Files.createDirectories(root.resolve("EmptyDir"));
            Files.createDirectories(root.resolve("DirWithHidden"));
            Files.createDirectories(root.resolve(".private"));
            Files.createDirectories(root.resolve("Android/data"));
            Files.createDirectories(root.resolve("Android/obb"));
            Files.createDirectories(root.resolve("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent"));
            Files.createDirectories(root.resolve("Pictures/Screenshots"));
            Files.createDirectories(root.resolve("Movies/Screenrecordings"));
            Files.createDirectories(root.resolve("Download/Telegram"));
            Files.write(root.resolve("DirWithHidden/.nomedia"), new byte[0]);
            for (String hidden : new String[]{".private/private.jpg", ".hidden", "Android/data/private.bin", "Android/obb/private.obb"})
                Files.write(root.resolve(hidden), new byte[9000]);

            Path large = Files.write(root.resolve("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/Sent/test.mp4"), new byte[2000]);
            Path shot = Files.write(root.resolve("Pictures/Screenshots/snap.png"), new byte[1500]);
            Path rec = Files.write(root.resolve("Movies/Screenrecordings/rec.mp4"), new byte[1200]);
            Path tg = Files.write(root.resolve("Download/Telegram/doc.pdf"), new byte[1100]);
            Path installer = Files.write(root.resolve("Download/game.APK"), new byte[1000]);
            Path changed = Files.write(root.resolve("Download/replaced.zip"), new byte[50]);
            Path junk = Files.write(root.resolve("Download/temp.crdownload"), new byte[12]);
            Path missing = Files.write(root.resolve("small.pdf"), new byte[1]);

            FileIndex index = FileIndex.scan(root, n -> {});
            require(index.entries.size() == 8, "scope");
            require(index.entries.get(0).bytes == 2000 && index.entries.get(7).bytes == 1, "size order");
            require((index.entries.get(0).sources & (FileIndex.SRC_WHATSAPP | FileIndex.SRC_WHATSAPP_SENT)) == (FileIndex.SRC_WHATSAPP | FileIndex.SRC_WHATSAPP_SENT), "wa sent source");
            require((index.entries.get(1).sources & FileIndex.SRC_SCREENSHOT) != 0, "screenshot source");
            require((index.entries.get(2).sources & FileIndex.SRC_SCREENREC) != 0, "screenrec source");
            require((index.entries.get(3).sources & FileIndex.SRC_TELEGRAM) != 0, "telegram source");
            require(index.entries.get(4).kind.equals("apk"), "case-insensitive APK");
            require(FileIndex.isTempJunk(index.entries.get(6)) && junk.getFileName().toString().equals("temp.crdownload"), "temp junk detection");
            require(index.emptyDirs.size() == 1 && index.emptyDirs.get(0).getFileName().toString().equals("EmptyDir"), "only truly empty dir detected");
            require(index.deleteEmptyDir(index.emptyDirs.get(0)) && !Files.exists(root.resolve("EmptyDir")), "empty dir deleted");
            require(!index.deleteEmptyDir(root.resolve("DirWithHidden")), "dir with .nomedia preserved");

            Files.write(changed, new byte[123]);
            Files.delete(missing);
            require(!index.deleteUnchanged(index.entries.get(5)) && Files.exists(changed), "changed file");
            require(!index.deleteUnchanged(index.entries.get(7)), "already removed");
            require(index.deleteUnchanged(index.entries.get(4)) && index.entries.get(4).removed && !Files.exists(installer), "selected removal");
            require(Files.exists(large) && Files.exists(root.resolve("Android/data/private.bin")), "unselected files");
            require(!index.deleteUnchanged(index.entries.get(4)), "retry");
            require(Files.exists(shot) && Files.exists(rec) && Files.exists(tg), "shortcut fixtures preserved");

            Files.write(root.resolve("copy1.mp4"), new byte[2000]);
            Files.write(root.resolve("copy2.mp4"), new byte[2000]);
            byte[] different = new byte[2000];
            different[1999] = 42;
            Files.write(root.resolve("different.mp4"), different);
            Files.createFile(root.resolve("empty-one"));
            Files.createFile(root.resolve("empty-two"));

            FileIndex rescanned = FileIndex.scan(root, n -> {});
            DuplicateFinder duplicate = DuplicateFinder.find(rescanned, () -> false, n -> {});
            require(duplicate.groupCount == 1 && duplicate.groups.size() == 3 && duplicate.extraBytes == 4000, "exact duplicates only");

            // Remove one copy and verify incremental DuplicateFinder.pruned without re-hashing.
            Integer firstDupId = duplicate.groups.keySet().iterator().next();
            rescanned.entries.get(firstDupId).removed = true;
            DuplicateFinder pruned = duplicate.pruned(rescanned);
            require(pruned.groupCount == 1 && pruned.groups.size() == 2 && pruned.extraBytes == 2000, "incremental duplicate prune");

            Integer secondDupId = pruned.groups.keySet().iterator().next();
            rescanned.entries.get(secondDupId).removed = true;
            DuplicateFinder prunedEmpty = pruned.pruned(rescanned);
            require(prunedEmpty.groupCount == 0 && prunedEmpty.groups.isEmpty() && prunedEmpty.extraBytes == 0, "group dissolved when 1 remains");

            try {
                DuplicateFinder.find(rescanned, () -> true, n -> {});
                throw new AssertionError("cancelled comparison continued");
            } catch (java.util.concurrent.CancellationException expected) { }
            System.out.println("PASS: scope, sources, descending size, APK, junk, emptyDirs, changed, missing, selected, untouched, retry, duplicates, incremental prune, cancellation");
        } finally {
            try (Stream<Path> stream = Files.walk(root)) {
                for (Path path : (Iterable<Path>) stream.sorted(Comparator.reverseOrder())::iterator)
                    Files.deleteIfExists(path);
            }
        }
    }

    private static void require(boolean result, String label) {
        if (!result) throw new AssertionError(label);
    }
}
