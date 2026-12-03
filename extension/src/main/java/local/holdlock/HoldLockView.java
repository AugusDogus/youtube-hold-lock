package local.holdlock;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowInsets;

/**
 * X's hold indicator: a "2x" badge at the top center whose ring fills as the finger drags down,
 * a "Swipe down to lock" hint under it, and a lock icon for 2 seconds once the speed is locked.
 */
@SuppressLint("ViewConstructor")
final class HoldLockView extends View {
    private static final int FILL = 0xB3242E36;
    private static final long HINT_MS = 2000;
    private static final long LOCKED_MS = 2000;
    private static final String HINT = "Swipe down to lock";

    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path lock = lockPath();
    private final Path clip = new Path();
    private final RectF rect = new RectF();

    private final Spring badgeAlpha = new Spring(1f, 400f, 0f);
    private final Spring badgeScale = new Spring(0.7f, 400f, 0.8f);
    private final Spring badgeWidth = new Spring(1f, 400f, 0f);
    private final Spring hintAlpha = new Spring(1f, 400f, 0f);
    private final Spring hintScale = new Spring(0.7f, 400f, 0.8f);

    private String speed = "2x";
    private float progress;
    private boolean locked;
    private boolean badgeShown;
    private boolean hintShown;
    private long lastFrame;
    private final Runnable hideHint = () -> setHint(false);
    private final Runnable hideLocked = this::hide;

    HoldLockView(Context context) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        final float sp = getResources().getDisplayMetrics().scaledDensity;
        final int width = getResources().getConfiguration().smallestScreenWidthDp;
        // X's headline2 and subtext1 sizes for the smallest screen width.
        final int step = width >= 720 ? 5 : width >= 600 ? 4 : width >= 480 ? 3 : width >= 400 ? 2 : width >= 320 ? 1 : 0;
        fill.setColor(FILL);
        ring.setColor(0xFFFFFFFF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.BUTT);
        label.setColor(0xFFFFFFFF);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextSize(new int[] {16, 17, 18, 19, 21, 22}[step] * sp);
        hintText.setColor(0xFFFFFFFF);
        hintText.setTypeface(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? Typeface.create(Typeface.DEFAULT, 500, false) : Typeface.DEFAULT);
        hintText.setTextSize((13 + step) * sp);
        icon.setColor(0xFFFFFFFF);
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // region state

    void showHold(String speed, boolean showHint) {
        removeCallbacks(hideLocked);
        this.speed = speed;
        locked = false;
        progress = 0;
        if (!badgeShown) {
            badgeWidth.snap(unlockedWidth());
        }
        badgeWidth.target = unlockedWidth();
        badgeShown = true;
        badgeAlpha.target = 1;
        badgeScale.target = 1;
        setHint(showHint);
        if (showHint) {
            removeCallbacks(hideHint);
            postDelayed(hideHint, HINT_MS);
        }
        animateNow();
    }

    void setProgress(float progress) {
        this.progress = progress;
        if (progress >= 0.08f) setHint(false);
        badgeScale.target = progress >= 1 ? 1.1f : 1f;
        animateNow();
    }

    /** The finger was lifted with a full ring. */
    void showLocked() {
        locked = true;
        progress = 0;
        setHint(false);
        badgeScale.target = 1;
        badgeWidth.target = lockedWidth();
        setContentDescription("Playback speed locked");
        announceForAccessibility("Playback speed locked");
        removeCallbacks(hideLocked);
        postDelayed(hideLocked, LOCKED_MS);
        animateNow();
    }

    void hide() {
        removeCallbacks(hideLocked);
        removeCallbacks(hideHint);
        progress = 0;
        badgeShown = false;
        badgeAlpha.target = 0;
        badgeScale.target = 0.8f;
        setHint(false);
        setContentDescription(null);
        animateNow();
    }

    private void setHint(boolean shown) {
        if (hintShown == shown) return;
        hintShown = shown;
        hintAlpha.target = shown ? 1 : 0;
        hintScale.target = shown ? 1 : 0.8f;
        animateNow();
    }

    // endregion

    // region animation

    private boolean animating;

    private void animateNow() {
        if (animating) return;
        animating = true;
        lastFrame = SystemClock.uptimeMillis();
        postOnAnimation(this::frame);
    }

    private void frame() {
        final long now = SystemClock.uptimeMillis();
        final float seconds = Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        boolean moving = badgeAlpha.step(seconds);
        moving |= badgeScale.step(seconds);
        moving |= badgeWidth.step(seconds);
        moving |= hintAlpha.step(seconds);
        moving |= hintScale.step(seconds);
        invalidate();
        if (moving && isAttachedToWindow()) {
            postOnAnimation(this::frame);
        } else {
            animating = false;
        }
    }

    // endregion

    // region drawing

    private float unlockedWidth() {
        return Math.max(40 * dp, label.measureText(speed) + 16 * dp);
    }

    private float lockedWidth() {
        return 16 * dp + 20 * dp + 4 * dp + label.measureText(speed) + 16 * dp;
    }

    /** Below the status bar when the player reaches under it, as X's statusBarsPadding. */
    private float top() {
        float inset = 0;
        final WindowInsets insets = getRootWindowInsets();
        if (insets != null) {
            final int statusBar = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? insets.getInsets(WindowInsets.Type.statusBars()).top
                    : insets.getSystemWindowInsetTop();
            final int[] location = new int[2];
            getLocationInWindow(location);
            inset = Math.max(0, statusBar - location[1]);
        }
        return inset + 16 * dp;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (badgeAlpha.value <= 0.001f && hintAlpha.value <= 0.001f) return;
        final float centerX = getWidth() / 2f;
        final float top = top();
        final float height = 40 * dp;
        drawBadge(canvas, centerX, top, height);
        drawHint(canvas, centerX, top + height + 16 * dp);
    }

    private void drawBadge(Canvas canvas, float centerX, float top, float height) {
        final float alpha = clamp(badgeAlpha.value);
        if (alpha <= 0.001f) return;
        final float width = badgeWidth.value;
        final int save = canvas.saveLayerAlpha(null, Math.round(alpha * 255));
        canvas.scale(badgeScale.value, badgeScale.value, centerX, top + height / 2);
        rect.set(centerX - width / 2, top, centerX + width / 2, top + height);
        clip.reset();
        clip.addRoundRect(rect, height / 2, height / 2, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawRoundRect(rect, height / 2, height / 2, fill);

        if (progress > 0) {
            final float stroke = (0.5f + (3f - 0.5f) * progress) * dp;
            ring.setStrokeWidth(stroke);
            ring.setAlpha(Math.round(Math.min(progress / 0.25f, 1f) * 255));
            rect.inset(stroke / 2, stroke / 2);
            canvas.drawArc(rect, -90, 360 * progress, false, ring);
        }

        final float textWidth = label.measureText(speed);
        final float contentWidth = locked ? 20 * dp + 4 * dp + textWidth : textWidth;
        float x = centerX - contentWidth / 2;
        final float centerY = top + height / 2;
        if (locked) {
            final int iconSave = canvas.save();
            canvas.translate(x, centerY - 10 * dp);
            canvas.scale(20 * dp / 24f, 20 * dp / 24f);
            canvas.drawPath(lock, icon);
            canvas.restoreToCount(iconSave);
            x += 24 * dp;
        }
        final Paint.FontMetrics metrics = label.getFontMetrics();
        canvas.drawText(speed, x, centerY - (metrics.ascent + metrics.descent) / 2, label);
        canvas.restoreToCount(save);
    }

    private void drawHint(Canvas canvas, float centerX, float top) {
        final float alpha = clamp(hintAlpha.value);
        if (alpha <= 0.001f) return;
        final Paint.FontMetrics metrics = hintText.getFontMetrics();
        final float textHeight = metrics.descent - metrics.ascent;
        final float width = hintText.measureText(HINT) + 32 * dp;
        final float height = textHeight + 24 * dp;
        final int save = canvas.saveLayerAlpha(null, Math.round(alpha * 255));
        canvas.scale(hintScale.value, hintScale.value, centerX, top + height / 2);
        rect.set(centerX - width / 2, top, centerX + width / 2, top + height);
        canvas.drawRoundRect(rect, height / 2, height / 2, fill);
        canvas.drawText(HINT, centerX - (width - 32 * dp) / 2, top + 12 * dp - metrics.ascent, hintText);
        canvas.restoreToCount(save);
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    /** Material Symbols "lock" (Apache-2.0) on a 24 x 24 grid. */
    private static Path lockPath() {
        final Path body = new Path();
        body.addRoundRect(new RectF(4, 8, 20, 22), 2, 2, Path.Direction.CW);
        final Path keyhole = new Path();
        keyhole.addCircle(12, 15, 2, Path.Direction.CW);
        body.op(keyhole, Path.Op.DIFFERENCE);

        final Path shackle = new Path();
        shackle.addCircle(12, 6, 5, Path.Direction.CW);
        shackle.addRect(7, 6, 17, 8, Path.Direction.CW);
        shackle.setFillType(Path.FillType.WINDING);
        final Path inner = new Path();
        inner.addCircle(12, 6, 3.1f, Path.Direction.CW);
        inner.addRect(8.9f, 6, 15.1f, 8, Path.Direction.CW);
        shackle.op(inner, Path.Op.DIFFERENCE);
        // The shackle stops where the body begins.
        final Path belowBody = new Path();
        belowBody.addRect(0, 8, 24, 24, Path.Direction.CW);
        shackle.op(belowBody, Path.Op.DIFFERENCE);

        body.op(shackle, Path.Op.UNION);
        return body;
    }

    // endregion
}
