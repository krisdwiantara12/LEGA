package id.lega.storage;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Collections;

final class AppIcons {
    private static final int ICON_PX = 96;
    private final LruCache<String, byte[]> cache = new LruCache<String, byte[]>(2 * 1024 * 1024) {
        @Override protected int sizeOf(String key, byte[] value) { return Math.max(64, value.length); }
    };

    WebResourceResponse get(Context context, String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        byte[] data = cache.get(pkg);
        if (data == null) {
            try {
                PackageManager pm = context.getPackageManager();
                Drawable icon = pm.getApplicationIcon(pkg);
                Bitmap bmp = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(bmp);
                icon.setBounds(0, 0, ICON_PX, ICON_PX);
                icon.draw(canvas);
                try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 90, out);
                    data = out.toByteArray();
                } finally {
                    bmp.recycle();
                }
                cache.put(pkg, data);
            } catch (IOException | PackageManager.NameNotFoundException | RuntimeException e) {
                cache.put(pkg, new byte[0]);
                return null;
            }
        }
        if (data.length == 0) return null;
        return new WebResourceResponse("image/png", null, 200, "OK",
            Collections.singletonMap("Cache-Control", "no-store"), new ByteArrayInputStream(data));
    }

    void clear() { cache.evictAll(); }
}
