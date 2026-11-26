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
            Files.createDirectories(root.resolve("Android/media"));
            Files.write(root.resolve("DirWithHidden/.nomedia"), new byte[0]);
            for (String hidden : new String[]{".private/private.jpg", ".hidden", "Android/data/private.bin", "Android/obb/private.obb"})
                Files.write(root.resolve(hidden), new byte[9000]);
            Path large = Files.write(root.resolve("Android/media/test.mp4"), new byte[2000]);
            Path installer = Files.write(root.resolve("Download/game.APK"), new byte[1000]);
            Path changed = Files.write(root.resolve("Download/replaced.zip"), new byte[50]);
            Path junk = Files.write(root.resolve("Download/temp.crdownload"), new byte[12]);
            Path missing = Files.write(root.resolve("small.pdf"), new byte[1]);

            FileIndex index = FileIndex.scan(root, n -> {});
            require(index.entries.size() == 5, "scope");
            require(index.entries.get(0).bytes == 2000 && index.entries.get(4).bytes == 1, "size order");
            require(index.entries.get(1).kind.equals("apk"), "case-insensitive APK");
            require(FileIndex.isTempJunk(index.entries.get(3)) && junk.getFileName().toString().equals("temp.crdownload"), "temp junk detection");
            require(index.emptyDirs.size() == 1 && index.emptyDirs.get(0).getFileName().toString().equals("EmptyDir"), "only truly empty dir detected");
            require(index.deleteEmptyDir(index.emptyDirs.get(0)) && !Files.exists(root.resolve("EmptyDir")), "empty dir deleted");
            require(!index.deleteEmptyDir(root.resolve("DirWithHidden")), "dir with .nomedia preserved");

            Files.write(changed, new byte[123]);
            Files.delete(missing);
            require(!index.deleteUnchanged(index.entries.get(2)) && Files.exists(changed), "changed file");
            require(!index.deleteUnchanged(index.entries.get(4)), "already removed");
            require(index.deleteUnchanged(index.entries.get(1)) && !Files.exists(installer), "selected removal");
            require(Files.exists(large) && Files.exists(root.resolve("Android/data/private.bin")), "unselected files");
            require(!index.deleteUnchanged(index.entries.get(1)), "retry");

            Files.write(root.resolve("copy.mp4"), new byte[2000]);
            byte[] different = new byte[2000];
            different[1999] = 42;
            Files.write(root.resolve("different.mp4"), different);
            Files.createFile(root.resolve("empty-one"));
            Files.createFile(root.resolve("empty-two"));
            FileIndex rescanned = FileIndex.scan(root, n -> {});
            DuplicateFinder duplicate = DuplicateFinder.find(rescanned, () -> false, n -> {});
            require(duplicate.groupCount == 1 && duplicate.groups.size() == 2 && duplicate.extraBytes == 2000, "exact duplicates only");
            try {
                DuplicateFinder.find(rescanned, () -> true, n -> {});
                throw new AssertionError("cancelled comparison continued");
            } catch (java.util.concurrent.CancellationException expected) { }
            System.out.println("PASS: scope, descending size, APK, junk, emptyDirs, changed, missing, selected, untouched, retry, exact duplicates, cancellation");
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
