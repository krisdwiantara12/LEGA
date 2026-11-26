package id.lega.storage;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.ThumbnailUtils;
import android.os.CancellationSignal;
import android.os.Environment;
import android.util.LruCache;
import android.util.Size;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;

final class Thumbnails {
    private static final Size SIZE = new Size(144, 144);
    private final FileIndex index;
    private final int revision;
    private final CancellationSignal signal = new CancellationSignal();
    private final LruCache<Integer, byte[]> cache = new LruCache<Integer, byte[]>(3 * 1024 * 1024) {
        @Override protected int sizeOf(Integer key, byte[] value) { return Math.max(64, value.length); }
    };

    Thumbnails(FileIndex index, int revision) { this.index = index; this.revision = revision; }
    void cancel() { signal.cancel(); cache.evictAll(); }

    synchronized WebResourceResponse get(int requestedRevision, int id) {
        if (requestedRevision != revision || id < 0 || id >= index.entries.size()
                || signal.isCanceled() || !Environment.isExternalStorageManager()) return null;
        FileIndex.Entry file = index.entries.get(id);
        if (file.removed) return null;
        boolean photo = file.kind.equals("photo");
        if (!photo && !file.kind.equals("video")) return null;
        try {
            if (!index.unchanged(file)) return null;
            byte[] data = cache.get(id);
            if (data == null) {
                Bitmap bitmap = null;
                try {
                    bitmap = photo ? ThumbnailUtils.createImageThumbnail(file.path.toFile(), SIZE, signal)
                        : ThumbnailUtils.createVideoThumbnail(file.path.toFile(), SIZE, signal);
                } catch (IOException | RuntimeException primaryError) {
                    if (photo) bitmap = decodeSampledBitmap(file.path.toString(), 144);
                }
                if (bitmap == null) {
                    if (!signal.isCanceled()) cache.put(id, new byte[0]);
                    return null;
                }
                try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 80, output);
                    data = output.toByteArray();
                } finally {
                    bitmap.recycle();
                }
                if (signal.isCanceled()) return null;
                cache.put(id, data);
            }
            if (data.length == 0) return null;
            return new WebResourceResponse("image/jpeg", null, 200, "OK",
                Collections.singletonMap("Cache-Control", "no-store"), new ByteArrayInputStream(data));
        } catch (IOException | RuntimeException error) {
            if (!signal.isCanceled()) cache.put(id, new byte[0]);
            return null;
        }
    }

    static Bitmap decodeSampledBitmap(String path, int maxSide) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeFile(path, opts);
    }
}
