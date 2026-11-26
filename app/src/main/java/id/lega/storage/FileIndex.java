package id.lega.storage;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.IntConsumer;

final class FileIndex {
    static final int SRC_WHATSAPP = 1, SRC_WHATSAPP_SENT = 2, SRC_TELEGRAM = 4, SRC_SCREENSHOT = 8, SRC_SCREENREC = 16;

    final Path root;
    final List<Entry> entries = new ArrayList<>();
    final List<Path> emptyDirs = new ArrayList<>();
    int inaccessible;

    static final class Entry {
        final Path path;
        final String name, relative, folder, kind;
        final long bytes, modified;
        final Object fileKey;
        final int sources;
        // Entries stay in the list after removal so ids held by the UI remain valid.
        volatile boolean removed;

        Entry(Path root, Path path, BasicFileAttributes attributes) {
            this.path = path;
            name = path.getFileName().toString();
            relative = root.relativize(path).toString().replace('\\', '/');
            int slash = relative.lastIndexOf('/');
            folder = slash > 0 ? relative.substring(0, slash) : "";
            kind = category(name);
            bytes = attributes.size();
            modified = attributes.lastModifiedTime().toMillis();
            fileKey = attributes.fileKey();
            sources = sources(relative.toLowerCase(Locale.ROOT), kind);
        }
    }

    private FileIndex(Path root) { this.root = root; }

    static FileIndex scan(Path requestedRoot, IntConsumer progress) throws IOException {
        Path root = requestedRoot.toRealPath();
        FileIndex index = new FileIndex(root);
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr) throws IOException {
                checkRunning();
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                String name = dir.getFileName().toString();
                boolean privateFolder = dir.getParent().equals(root.resolve("Android"))
                    && (name.equalsIgnoreCase("data") || name.equalsIgnoreCase("obb"));
                return name.startsWith(".") || privateFolder
                    ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attr) throws IOException {
                checkRunning();
                if (attr.isRegularFile() && !path.getFileName().toString().startsWith(".")) {
                    index.entries.add(new Entry(root, path, attr));
                    if (index.entries.size() % 350 == 0) progress.accept(index.entries.size());
                }
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path path, IOException error) throws IOException {
                if (path.equals(root)) throw error;
                index.inaccessible++;
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) {
                    if (dir.equals(root)) throw error;
                    index.inaccessible++;
                    return FileVisitResult.CONTINUE;
                }
                if (!dir.equals(root)) {
                    try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                        if (!stream.iterator().hasNext()) index.emptyDirs.add(dir);
                    } catch (IOException | SecurityException ignored) { }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        index.entries.sort(Comparator.comparingLong((Entry e) -> e.bytes).reversed()
                .thenComparing(e -> e.relative));
        return index;
    }

    private static void checkRunning() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("Pemindaian berhenti.");
    }

    boolean deleteUnchanged(Entry e) {
        try {
            if (e.removed || !unchanged(e)) return false;
            Files.delete(e.path);
            e.removed = true;
            return true;
        } catch (IOException | SecurityException error) {
            return false;
        }
    }

    boolean deleteEmptyDir(Path dir) {
        try {
            if (!dir.startsWith(root) || dir.equals(root) || !dir.toRealPath().equals(dir)) return false;
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return false;
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                if (stream.iterator().hasNext()) return false;
            }
            Files.delete(dir);
            emptyDirs.remove(dir);
            return true;
        } catch (IOException | SecurityException error) {
            return false;
        }
    }

    boolean unchanged(Entry e) throws IOException {
        if (!e.path.startsWith(root) || e.path.equals(root) || !e.path.toRealPath().equals(e.path)) return false;
        BasicFileAttributes current = Files.readAttributes(e.path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return current.isRegularFile() && current.size() == e.bytes
                && current.lastModifiedTime().toMillis() == e.modified && Objects.equals(e.fileKey, current.fileKey());
    }

    static int sources(String relativeLower, String kind) {
        String p = "/" + relativeLower;
        int bits = 0;
        if (p.contains("/whatsapp/media/") || p.contains("/whatsapp business/media/")) {
            bits |= SRC_WHATSAPP;
            if (p.contains("/sent/")) bits |= SRC_WHATSAPP_SENT;
        }
        if (p.contains("/org.telegram.messenger/") || p.contains("/org.thunderdog.challegram/")
                || p.startsWith("/telegram/") || p.contains("/download/telegram/")) {
            bits |= SRC_TELEGRAM;
        }
        if (kind.equals("photo") && p.contains("/screenshots/")) bits |= SRC_SCREENSHOT;
        if (kind.equals("video") && (p.contains("/screenrecordings/") || p.contains("/screen recordings/")
                || p.contains("/screenrecorder/") || p.contains("/screenrecord/"))) {
            bits |= SRC_SCREENREC;
        }
        return bits;
    }

    static boolean isTempJunk(Entry e) {
        if (e.bytes == 0) return true;
        String lower = e.name.toLowerCase(Locale.ROOT);
        if (lower.equals("thumbs.db") || lower.equals("desktop.ini")) return true;
        switch (extension(lower)) {
            case "tmp": case "temp": case "bak": case "old":
            case "part": case "crdownload": case "chk": case "exo":
            case "log":
                return true;
            default:
                return false;
        }
    }

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String category(String name) {
        switch (extension(name)) {
            case "apk": return "apk";
            case "mp4": case "mkv": case "mov": case "avi": case "webm": case "3gp": case "m4v":
            case "flv": case "wmv": case "ts": case "mpeg": case "mpg": case "vob":
                return "video";
            case "jpg": case "jpeg": case "png": case "webp": case "gif": case "heic": case "heif":
            case "dng": case "avif": case "bmp": case "tiff": case "tif": case "svg": case "ico":
            case "raw": case "cr2": case "nef": case "arw":
                return "photo";
            case "mp3": case "m4a": case "wav": case "ogg": case "flac": case "opus": case "aac":
            case "amr": case "wma": case "mid": case "midi": case "aiff": case "alac":
                return "audio";
            case "zip": case "rar": case "7z": case "gz": case "tar": case "xz": case "bz2":
            case "tgz": case "tbz2": case "iso": case "cab": case "zst": case "jar":
                return "archive";
            case "pdf": case "doc": case "docx": case "xls": case "xlsx": case "txt": case "csv":
            case "tsv": case "ppt": case "pptx": case "epub": case "odt": case "md": case "log":
            case "json": case "xml": case "srt": case "vtt": case "html": case "htm": case "css":
            case "js": case "java": case "kt": case "py": case "sh": case "bat": case "yaml":
            case "yml": case "ini": case "conf": case "properties": case "sql": case "rtf":
                return "doc";
            default: return "other";
        }
    }
}
