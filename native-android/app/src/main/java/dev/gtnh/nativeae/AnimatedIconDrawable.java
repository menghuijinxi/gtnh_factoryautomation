package dev.gtnh.nativeae;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import org.json.JSONArray;
import org.json.JSONObject;

/** Plays explicitly described atlas frames; it never invents animation for a static image. */
final class AnimatedIconDrawable extends Drawable implements Animatable, Runnable {
    static final int MAX_ATLAS_PIXELS = 4 * 1024 * 1024;
    static final int MAX_SEQUENCE_FRAMES = 4096;
    private final Bitmap atlas;
    private final int frameWidth, frameHeight, columns;
    private final int[] frames, durations;
    private final long[] starts;
    private final long cycleDuration;
    private final boolean interpolate;
    private final Paint paint = new Paint();
    private final Paint blendPaint = new Paint();
    private final Rect source = new Rect();
    private final Rect visibleHost = new Rect();
    private boolean requested, clockRunning, scheduled;
    private long position, startedAt;
    private int alpha = 255;

    AnimatedIconDrawable(Bitmap atlas, int frameWidth, int frameHeight, int[] indices,
                         int[] durationMs, boolean interpolate) {
        if (atlas == null || atlas.isRecycled() || atlas.getWidth() <= 0 || atlas.getHeight() <= 0
                || (long) atlas.getWidth() * atlas.getHeight() > MAX_ATLAS_PIXELS)
            throw new IllegalArgumentException("Invalid or oversized icon atlas");
        if (frameWidth <= 0 || frameHeight <= 0 || frameWidth > 512 || frameHeight > 512
                || atlas.getWidth() % frameWidth != 0 || atlas.getHeight() % frameHeight != 0)
            throw new IllegalArgumentException("Atlas dimensions do not match complete frames");
        if (indices == null || durationMs == null || indices.length == 0
                || indices.length != durationMs.length || indices.length > MAX_SEQUENCE_FRAMES)
            throw new IllegalArgumentException("Invalid icon frame sequence");
        this.atlas = atlas;
        this.frameWidth = frameWidth;
        this.frameHeight = frameHeight;
        columns = atlas.getWidth() / frameWidth;
        int available = columns * (atlas.getHeight() / frameHeight);
        frames = indices.clone();
        durations = durationMs.clone();
        starts = new long[frames.length + 1];
        for (int i = 0; i < frames.length; i++) {
            if (frames[i] < 0 || frames[i] >= available || durations[i] < 1 || durations[i] > 600000)
                throw new IllegalArgumentException("Icon frame outside atlas or invalid duration");
            starts[i + 1] = starts[i] + durations[i];
        }
        cycleDuration = starts[frames.length];
        this.interpolate = interpolate && frames.length > 1;
        // Atlas pixels remain sharp at inventory icon sizes.
        paint.setFilterBitmap(false);
        paint.setDither(false);
        blendPaint.setFilterBitmap(false);
        blendPaint.setDither(false);
        blendPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    /** Metadata uses milliseconds. Frames may be indices or {index,timeMs} objects. */
    static AnimatedIconDrawable fromJson(Bitmap atlas, JSONObject metadata) throws Exception {
        int width = metadata.getInt("frameWidth"), height = metadata.getInt("frameHeight");
        int defaultTime = metadata.optInt("frametimeMs", 50);
        JSONArray sequence = metadata.optJSONArray("frames");
        if (width <= 0 || height <= 0 || atlas.getWidth() % width != 0 || atlas.getHeight() % height != 0)
            throw new IllegalArgumentException("Invalid atlas frame geometry");
        int count = sequence == null || sequence.length() == 0
                ? (atlas.getWidth() / width) * (atlas.getHeight() / height) : sequence.length();
        if (count < 1 || count > MAX_SEQUENCE_FRAMES) throw new IllegalArgumentException("Too many icon frames");
        JSONArray timeOverrides = metadata.optJSONArray("durationsMs");
        if (timeOverrides != null && timeOverrides.length() != count) throw new IllegalArgumentException("Frame duration count differs from atlas sequence");
        int[] frames = new int[count], times = new int[count];
        for (int i = 0; i < count; i++) {
            JSONObject frame = sequence == null ? null : sequence.optJSONObject(i);
            frames[i] = sequence == null || sequence.length() == 0 ? i
                    : frame == null ? sequence.getInt(i) : frame.getInt("index");
            times[i] = timeOverrides != null ? timeOverrides.getInt(i)
                    : frame == null ? defaultTime : frame.optInt("timeMs", defaultTime);
        }
        return new AnimatedIconDrawable(atlas, width, height, frames, times, metadata.optBoolean("interpolate"));
    }

    int frameCount() { return frames.length; }
    long cycleDurationMs() { return cycleDuration; }
    int frameIndex() { return frames[sequenceIndex(elapsed())]; }

    private long elapsed() {
        long value = position;
        if (clockRunning) value += Math.max(0, SystemClock.uptimeMillis() - startedAt);
        return value % cycleDuration;
    }

    private int sequenceIndex(long time) {
        int low = 0, high = frames.length - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (starts[middle] <= time) low = middle; else high = middle - 1;
        }
        return low;
    }

    private void pauseClock() {
        if (clockRunning) { position = elapsed(); clockRunning = false; }
        unscheduleSelf(this);
        scheduled = false;
    }

    private void animateIfVisible() {
        if (!requested || frames.length < 2 || !hostVisible()) {
            pauseClock();
            return;
        }
        if (!clockRunning) { startedAt = SystemClock.uptimeMillis(); clockRunning = true; }
        if (!scheduled) {
            long time = elapsed();
            long untilNext = starts[sequenceIndex(time) + 1] - time;
            long delay = interpolate ? Math.min(16, untilNext) : untilNext;
            scheduled = true;
            scheduleSelf(this, SystemClock.uptimeMillis() + Math.max(10, delay));
        }
    }

    @Override public void draw(Canvas canvas) {
        if (atlas.isRecycled() || getBounds().isEmpty()) return;
        animateIfVisible();
        long time = elapsed();
        int current = sequenceIndex(time);
        paint.setAlpha(alpha);
        if (!interpolate) { drawFrame(canvas, frames[current], paint); return; }
        float mix = (time - starts[current]) / (float) durations[current];
        if (mix <= 0) { drawFrame(canvas, frames[current], paint); return; }
        // Add premultiplied weighted frames in an isolated layer so changing alpha masks
        // interpolate as well as RGB, without retaining silhouettes from the prior frame.
        int layer = canvas.saveLayer(getBounds().left, getBounds().top,
                getBounds().right, getBounds().bottom, null);
        paint.setAlpha(Math.round(alpha * (1 - mix)));
        drawFrame(canvas, frames[current], paint);
        blendPaint.setAlpha(Math.round(alpha * mix));
        drawFrame(canvas, frames[(current + 1) % frames.length], blendPaint);
        canvas.restoreToCount(layer);
    }

    private void drawFrame(Canvas canvas, int frame, Paint brush) {
        int left = (frame % columns) * frameWidth, top = (frame / columns) * frameHeight;
        source.set(left, top, left + frameWidth, top + frameHeight);
        canvas.drawBitmap(atlas, source, getBounds(), brush);
    }

    @Override public void run() {
        scheduled = false;
        if (!requested || !hostVisible()) { pauseClock(); return; }
        invalidateSelf();
        animateIfVisible();
    }

    /** Stop preserves the current phase, so reattaching an icon does not flash frame zero. */
    @Override public void start() { requested = true; animateIfVisible(); invalidateSelf(); }
    @Override public void stop() { pauseClock(); requested = false; }
    @Override public boolean isRunning() { return requested && clockRunning && hostVisible(); }

    private boolean hostVisible() {
        Callback callback = getCallback();
        if (!isVisible() || callback == null) return false;
        if (!(callback instanceof View)) return true;
        View host = (View) callback;
        return host.isAttachedToWindow() && host.getWindowVisibility() == View.VISIBLE
                && host.isShown() && host.getGlobalVisibleRect(visibleHost) && !visibleHost.isEmpty();
    }

    @Override public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (!visible) pauseClock();
        else {
            if (restart) { position = 0; startedAt = SystemClock.uptimeMillis(); }
            animateIfVisible();
        }
        if (changed || restart) invalidateSelf();
        return changed;
    }

    @Override public void setAlpha(int value) { alpha = Math.max(0, Math.min(255, value)); invalidateSelf(); }
    @Override public int getAlpha() { return alpha; }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); blendPaint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return frameWidth; }
    @Override public int getIntrinsicHeight() { return frameHeight; }
}
