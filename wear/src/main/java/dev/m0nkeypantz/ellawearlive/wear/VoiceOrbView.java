package dev.m0nkeypantz.ellawearlive.wear;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Renders the supplied ChatGPT cloud-orb artwork with restrained audio and breathing motion. */
public final class VoiceOrbView extends View {
    public enum Mode { IDLE, CONNECTING, LISTENING, THINKING, SEARCHING, SPEAKING, MUTED, ERROR }
    private static final long ACTIVE_FRAME_MS = 33L, IDLE_FRAME_MS = 90L;
    private static final int CLOUD_MESH = 4;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint focusPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix bitmapMatrix = new Matrix();
    private final float[] cloudMesh = new float[(CLOUD_MESH + 1) * (CLOUD_MESH + 1) * 2];
    private final Bitmap cloud;
    private Mode mode = Mode.IDLE;
    private float centerX, centerY, radius, inputTarget, outputTarget, input, output;
    private long lastFrame, meterAt = -1, startedAt = SystemClock.uptimeMillis(), frameCount;
    private boolean attached, windowFocused = true, ambient, ambientLowBit, frameScheduled;
    private final Runnable frameCallback = () -> { frameScheduled = false; invalidate(); };

    public VoiceOrbView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(true);
        setDefaultFocusHighlightEnabled(false);
        cloud = BitmapFactory.decodeResource(getResources(), R.drawable.chatgpt_orb_cloud);
        ambientPaint.setStyle(Paint.Style.STROKE);
        ambientPaint.setStrokeWidth(1.5f);
        focusPaint.setStyle(Paint.Style.STROKE);
        focusPaint.setStrokeWidth(2f);
    }

    public void setMode(Mode value) {
        if (mode != value) { mode = value; if (!ambient) invalidate(); }
    }

    public void setAudioLevels(float inputLevel, float outputLevel) {
        inputTarget = perceived(inputLevel);
        outputTarget = perceived(outputLevel);
        meterAt = SystemClock.uptimeMillis();
        if (!ambient) invalidate();
    }

    public void clearAudio() {
        inputTarget = outputTarget = input = output = 0;
        meterAt = -1;
        if (!ambient) invalidate();
    }

    /** Ambient uses a static low-power outline; it deliberately never samples or schedules animation. */
    public void setAmbient(boolean enabled, boolean lowBit) {
        if (ambient == enabled && ambientLowBit == lowBit) return;
        ambient = enabled;
        ambientLowBit = lowBit;
        lastFrame = 0;
        if (ambient) cancelFrame();
        invalidate();
    }

    private static float perceived(float value) {
        if (!Float.isFinite(value) || value <= .006f) return 0;
        return Math.min(1, (float) Math.sqrt(value - .006f) * 2.8f);
    }

    private static float approach(float value, float target, float delta, float duration) {
        return value + (target - value) * (1 - (float) Math.exp(-delta / duration));
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        centerX = width * .5f;
        centerY = height * .5f;
        // 0.47 leaves room for the maximum 4% speech expansion on a square watch viewport.
        radius = Math.min(width, height) * .47f;
        lastFrame = 0;
    }

    @Override protected void drawableStateChanged() { super.drawableStateChanged(); if (!ambient) invalidate(); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attached = true; lastFrame = 0; invalidate(); }
    @Override protected void onDetachedFromWindow() { attached = false; cancelFrame(); clearAudio(); super.onDetachedFromWindow(); }
    @Override protected void onWindowVisibilityChanged(int visibility) { super.onWindowVisibilityChanged(visibility); lastFrame = 0; if (visibility == VISIBLE) invalidate(); else cancelFrame(); }
    @Override protected void onVisibilityChanged(View changed, int visibility) { super.onVisibilityChanged(changed, visibility); lastFrame = 0; if (visibility == VISIBLE) invalidate(); else cancelFrame(); }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); windowFocused = focus; lastFrame = 0; if (focus) invalidate(); else cancelFrame(); }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName(isClickable() ? "android.widget.Button" : "android.view.View");
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (radius <= 0) return;
        frameCount++;
        if (ambient) { drawAmbient(canvas); return; }
        if (cloud == null || cloud.isRecycled()) return;
        long now = SystemClock.uptimeMillis();
        boolean motion = ValueAnimator.areAnimatorsEnabled();
        float delta = lastFrame == 0 ? 16 : Math.min(50, Math.max(1, now - lastFrame));
        lastFrame = now;
        boolean stale = meterAt < 0 || now - meterAt > 500;
        float inTarget = stale ? 0 : inputTarget, outTarget = stale ? 0 : outputTarget;
        input = motion ? approach(input, inTarget, delta, inTarget > input ? 70 : 210) : inTarget;
        output = motion ? approach(output, outTarget, delta, outTarget > output ? 48 : 180) : outTarget;
        float seconds = motion ? (now - startedAt) / 1000f : 0;
        float breathing = motion ? .008f * (float) Math.sin(seconds * 1.2f) : 0;
        float voiceResponse = motion && mode == Mode.SPEAKING ? output * .04f : output * .018f;
        float listeningResponse = motion && mode == Mode.LISTENING ? input * .006f : 0;
        float press = isPressed() && isClickable() ? -.025f : 0;
        float scale = (radius * 2 / cloud.getWidth()) * (1 + breathing + voiceResponse + listeningResponse + press);
        bitmapMatrix.reset();
        bitmapMatrix.postScale(scale, scale);
        bitmapMatrix.postTranslate(centerX - cloud.getWidth() * scale * .5f, centerY - cloud.getHeight() * scale * .5f);
        bitmapPaint.setAlpha(mode == Mode.MUTED ? 180 : mode == Mode.ERROR ? 195 : 255);
        int save = canvas.save();
        canvas.clipPath(circlePath());
        canvas.drawBitmap(cloud, bitmapMatrix, bitmapPaint);
        if (motion) {
            updateCloudMesh(seconds, scale);
            bitmapPaint.setAlpha(mode == Mode.SPEAKING ? 30 : 20);
            canvas.drawBitmapMesh(cloud, CLOUD_MESH, CLOUD_MESH, cloudMesh, 0, null, 0, bitmapPaint);
        }
        canvas.restoreToCount(save);
        bitmapPaint.setAlpha(255);
        if (isFocused() && !isInTouchMode()) {
            focusPaint.setColor(0x70ffffff);
            canvas.drawCircle(centerX, centerY, radius * 1.005f, focusPaint);
        }
        if (shouldSchedule(motion)) scheduleFrame(isActive() ? ACTIVE_FRAME_MS : IDLE_FRAME_MS);
    }

    private void drawAmbient(Canvas canvas) {
        ambientPaint.setAntiAlias(!ambientLowBit);
        ambientPaint.setColor(ambientLowBit ? 0x80ffffff : 0x99b7c5d2);
        ambientPaint.setStrokeWidth(Math.max(1f, radius * .009f));
        canvas.drawCircle(centerX, centerY, radius, ambientPaint);
    }

    private boolean isActive() {
        return mode == Mode.CONNECTING || mode == Mode.LISTENING || mode == Mode.THINKING || mode == Mode.SEARCHING || mode == Mode.SPEAKING || input > .01f || output > .01f;
    }

    private boolean shouldSchedule(boolean motion) {
        return motion && attached && isShown() && getWindowVisibility() == VISIBLE && windowFocused && !ambient;
    }

    private void scheduleFrame(long delayMs) {
        if (frameScheduled) return;
        frameScheduled = true;
        postDelayed(frameCallback, delayMs);
    }

    private void cancelFrame() {
        if (!frameScheduled) return;
        removeCallbacks(frameCallback);
        frameScheduled = false;
    }

    private final android.graphics.Path clipCircle = new android.graphics.Path();
    private android.graphics.Path circlePath() {
        clipCircle.reset();
        clipCircle.addCircle(centerX, centerY, radius, android.graphics.Path.Direction.CW);
        return clipCircle;
    }

    /** A faint mesh overlay moves only the cloud detail; the original artwork remains the opaque base. */
    private void updateCloudMesh(float seconds, float scale) {
        int index = 0;
        float side = cloud.getWidth() * scale;
        float left = centerX - side * .5f, top = centerY - side * .5f;
        for (int row = 0; row <= CLOUD_MESH; row++) {
            float y = row / (float) CLOUD_MESH;
            for (int column = 0; column <= CLOUD_MESH; column++) {
                float x = column / (float) CLOUD_MESH;
                float edge = (float) Math.sin(Math.PI * x) * (float) Math.sin(Math.PI * y);
                cloudMesh[index++] = left + side * x + edge * radius * .010f * (float) Math.sin(seconds * 1.15f + y * 4.1f);
                cloudMesh[index++] = top + side * y + edge * radius * .008f * (float) Math.cos(seconds * .91f + x * 3.7f);
            }
        }
    }

    float diagnosticOutputEnvelope() { return output; }
    Mode diagnosticMode() { return mode; }
    boolean diagnosticAmbient() { return ambient; }
    long diagnosticFrameCount() { return frameCount; }
}
