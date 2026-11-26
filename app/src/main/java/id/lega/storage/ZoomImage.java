package id.lega.storage;

import android.content.Context;
import android.graphics.Matrix;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

final class ZoomImage extends ImageView {
    interface SwipeListener {
        void onSwipePrev();
        void onSwipeNext();
    }

    private final Matrix transform = new Matrix();
    private final GestureDetector pan;
    private final ScaleGestureDetector pinch;
    private float zoom = 1, dx, dy;
    private int degrees;
    private SwipeListener swipeListener;

    ZoomImage(Context context) {
        super(context);
        setScaleType(ScaleType.MATRIX);
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoomAt(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY()); return true;
            }
        });
        pan = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                zoomAt(zoom > 1.1f ? 1f : 2.5f, e.getX(), e.getY()); return true;
            }
            @Override public boolean onScroll(MotionEvent from, MotionEvent to, float x, float y) {
                if (!pinch.isInProgress()) { dx -= x; dy -= y; update(); }
                return true;
            }
            @Override public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
                if (swipeListener == null || zoom > 1.05f || e1 == null || e2 == null) return false;
                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();
                if (Math.abs(diffX) > 120 && Math.abs(diffX) > Math.abs(diffY) * 1.4f && Math.abs(vx) > 350) {
                    if (diffX > 0) swipeListener.onSwipePrev();
                    else swipeListener.onSwipeNext();
                    return true;
                }
                return false;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { return performClick(); }
        });
    }

    void setSwipeListener(SwipeListener listener) { this.swipeListener = listener; }

    void zoomBy(float factor) { zoomAt(zoom * factor, getWidth() / 2f, getHeight() / 2f); }

    void rotate90() {
        degrees = (degrees + 90) % 360;
        dx = 0;
        dy = 0;
        update();
    }

    void resetView() {
        zoom = 1f;
        degrees = 0;
        dx = 0;
        dy = 0;
        update();
    }

    private void zoomAt(float target, float x, float y) {
        float next = Math.max(1f, Math.min(6f, target));
        float ratio = next / zoom;
        dx = dx * ratio + (x - getWidth() / 2f) * (1f - ratio);
        dy = dy * ratio + (y - getHeight() / 2f) * (1f - ratio);
        zoom = next;
        update();
    }

    void update() {
        if (getDrawable() == null || getWidth() == 0 || getHeight() == 0) return;
        int w = getDrawable().getIntrinsicWidth(), h = getDrawable().getIntrinsicHeight();
        if (w <= 0 || h <= 0) return;
        float rw = (degrees % 180 == 0) ? w : h;
        float rh = (degrees % 180 == 0) ? h : w;
        float scale = Math.min(getWidth() / rw, getHeight() / rh) * zoom;
        float maxDx = Math.max(0f, (rw * scale - getWidth()) / 2f);
        float maxDy = Math.max(0f, (rh * scale - getHeight()) / 2f);
        dx = Math.max(-maxDx, Math.min(maxDx, dx));
        dy = Math.max(-maxDy, Math.min(maxDy, dy));
        transform.setTranslate(-w / 2f, -h / 2f);
        transform.postRotate(degrees);
        transform.postScale(scale, scale);
        transform.postTranslate(getWidth() / 2f + dx, getHeight() / 2f + dy);
        setImageMatrix(transform);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) { super.onSizeChanged(w, h, oldW, oldH); update(); }
    @Override public boolean onTouchEvent(MotionEvent e) { pinch.onTouchEvent(e); pan.onTouchEvent(e); return true; }
    @Override public boolean performClick() { super.performClick(); return true; }
}
