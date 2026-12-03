package local.holdlock;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.Window;

import java.lang.ref.WeakReference;
import java.text.DecimalFormat;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.youtube.patches.VideoInformation;
import app.morphe.extension.youtube.patches.playback.speed.CustomPlaybackSpeedPatch;
import app.morphe.extension.youtube.patches.playback.speed.RememberPlaybackSpeedPatch;
import app.morphe.extension.youtube.shared.PlayerType;
import app.morphe.extension.youtube.shared.ShortsPlayerState;

/**
 * X's hold for 2x. Tap and hold the player to play at the tap and hold speed. Dragging down
 * 100dp fills the ring of the speed badge; lifting the finger with a full ring keeps the speed.
 * Holding again and lifting before the ring is full goes back to the speed before the lock.
 */
public final class HoldLock {
    private static final String TAG = "HoldLock";
    private static final float LOCK_DISTANCE_DP = 100;
    /** The app or another patch sets the speed of a new video. A lock outlasts that. */
    private static final long KEEP_LOCK_AFTER_VIDEO_CHANGE_MS = 5000;
    private static final String PREFS = "hold_lock";
    private static final String HAS_LOCKED = "has_locked";
    private static final HoldLock instance = new HoldLock();

    /** The badge of the regular player. */
    private WeakReference<HoldLockView> viewRef = new WeakReference<>(null);
    /** The badge of the current hold, on the regular player or on a Shorts page. */
    private WeakReference<HoldLockView> activeRef = new WeakReference<>(null);
    private WeakReference<Window> windowRef = new WeakReference<>(null);
    private WindowTouchInterceptor interceptor;
    private boolean observersRegistered;

    private boolean fingerDown;
    private int fingerId;
    private long fingerDownTime;
    private float fingerX;
    private float fingerY;

    /** From the long press until the finger is lifted. The app gets no touches meanwhile. */
    private boolean holding;
    private float pressY;
    private float progress;
    /** The speed a hold that ends without a lock goes back to. */
    private float speedToRestore;
    private float holdSpeed;

    /** 0 while no speed is locked. */
    private float lockedSpeed;
    /** Shorts and regular videos play in different players, each with its own speed. */
    private boolean lockedInShorts;
    /** Set when the window touches were not seen before this hold, so the first move sets the start. */
    private boolean pressYUnknown;
    private float speedBeforeLock;
    private long keepLockUntil;

    private HoldLock() {
    }

    // region injection points

    /** Injection point. Called every time YouTube builds the player layout. */
    public static void initialize(ViewGroup overlayRoot) {
        try {
            instance.attach(overlayRoot);
        } catch (Exception ex) {
            Log.e(TAG, "initialize failure", ex);
        }
    }

    /**
     * Injection point. Called when a long press on the player is reached
     * and the app is about to play faster while the press lasts.
     *
     * @return Whether this took over, and the app should do nothing for this long press.
     */
    public static boolean onTapAndHold() {
        try {
            return instance.begin();
        } catch (Exception ex) {
            Log.e(TAG, "onTapAndHold failure", ex);
            return false;
        }
    }

    /**
     * Injection point. Called when a long press on a Shorts page is about to play the Short faster.
     *
     * @return Whether this took over, and the app should do nothing for this long press.
     */
    public static boolean onShortsTapAndHold(ViewGroup page) {
        try {
            return instance.beginShorts(page);
        } catch (Exception ex) {
            Log.e(TAG, "onShortsTapAndHold failure", ex);
            return false;
        }
    }

    /**
     * Injection point. YouTube buzzes for 25ms as tap and hold starts, which would cut off
     * the long press haptic of a hold here, so there is no vibrator for it then.
     */
    public static Object tapAndHoldVibrator(Object vibrator) {
        return instance.holding ? null : vibrator;
    }

    // endregion

    /** @return Whether the interceptor was already in place, so it saw this touch begin. */
    private boolean interceptTouches() {
        final Activity activity = Utils.getActivity();
        if (activity == null) return false;

        final Window window = activity.getWindow();
        if (windowRef.get() == window && interceptor != null) return true;
        windowRef = new WeakReference<>(window);
        interceptor = WindowTouchInterceptor.install(window, this::onWindowTouchEvent);
        return false;
    }

    private void attach(ViewGroup overlayRoot) {
        interceptTouches();
        if (holding && activeRef.get() == viewRef.get()) {
            // The badge belongs to the player layout that is replaced now.
            cancelHold();
        }

        final HoldLockView previous = viewRef.get();
        if (previous != null && previous.getParent() instanceof ViewGroup) {
            ((ViewGroup) previous.getParent()).removeView(previous);
        }
        final HoldLockView view = new HoldLockView(overlayRoot.getContext());
        overlayRoot.addView(view, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        viewRef = new WeakReference<>(view);

        if (!observersRegistered) {
            observersRegistered = true;
            PlayerType.getOnChange().addObserver(type ->
                    Utils.runOnMainThreadNowOrLater(() -> playerTypeChanged(type)));
            ShortsPlayerState.getOnChange().addObserver(open ->
                    Utils.runOnMainThreadNowOrLater(this::shortsChanged));
            VideoInformation.onPlaybackSpeedChange.addObserver(speed ->
                    Utils.runOnMainThreadNowOrLater(() -> speedChanged(speed)));
            VideoInformation.onVideoIdChange.addObserver(videoId ->
                    Utils.runOnMainThreadNowOrLater(this::videoChanged));
        }
    }

    // region touch

    private boolean onWindowTouchEvent(WindowTouchInterceptor source, MotionEvent event) {
        try {
            // An interceptor of an earlier window can still be in a chain of callbacks.
            if (source != interceptor) return false;
            return handleTouch(event);
        } catch (Exception ex) {
            Log.e(TAG, "touch failure", ex);
            return false;
        }
    }

    private boolean handleTouch(MotionEvent event) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            fingerDown = true;
            fingerId = event.getPointerId(0);
            fingerDownTime = event.getDownTime();
            fingerX = event.getX();
            fingerY = event.getY();
            return false;
        }
        if (!fingerDown) return false;

        final int index = event.findPointerIndex(fingerId);
        if (index >= 0) {
            fingerX = event.getX(index);
            fingerY = event.getY(index);
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            fingerDown = false;
        }
        if (!holding) return false;

        if (action == MotionEvent.ACTION_UP) {
            endHold();
        } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN
                || (action == MotionEvent.ACTION_POINTER_UP && event.getActionIndex() == index)) {
            // Like X, a second finger cancels the hold without changing the lock.
            cancelHold();
        } else if (action == MotionEvent.ACTION_MOVE) {
            moveHold();
        }
        return true;
    }

    /** Ends the touch for the app's views, which saw it begin and now get nothing more of it. */
    private void cancelTouchForApp() {
        final WindowTouchInterceptor current = interceptor;
        if (current == null) return;
        final MotionEvent cancel = MotionEvent.obtain(fingerDownTime, SystemClock.uptimeMillis(),
                MotionEvent.ACTION_CANCEL, fingerX, fingerY, 0);
        cancel.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        current.dispatchToViews(cancel);
        cancel.recycle();
    }

    // endregion

    // region hold

    private boolean begin() {
        if (ShortsPlayerState.isOpen()) return false;
        return begin(viewRef.get(), false);
    }

    private boolean beginShorts(ViewGroup page) {
        if (holding) return false;
        if (!interceptTouches()) {
            // The touch began before the interceptor was in place. Follow it from here on.
            fingerDown = true;
            fingerId = 0;
            fingerDownTime = SystemClock.uptimeMillis();
            pressYUnknown = true;
        }
        HoldLockView view = null;
        for (int i = 0; i < page.getChildCount(); i++) {
            if (page.getChildAt(i) instanceof HoldLockView) view = (HoldLockView) page.getChildAt(i);
        }
        if (view == null) {
            view = new HoldLockView(page.getContext());
            page.addView(view, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        view.bringToFront();
        return begin(view, true);
    }

    private boolean begin(HoldLockView view, boolean shorts) {
        if (view == null || !view.isAttachedToWindow() || !fingerDown || holding) {
            pressYUnknown = false;
            return false;
        }
        if (lockedSpeed > 0 && lockedInShorts != shorts) {
            // A lock of the other player does not apply here.
            lockedSpeed = 0;
        }
        activeRef = new WeakReference<>(view);
        lockedInShorts = shorts;
        holdSpeed = lockedSpeed > 0 ? lockedSpeed : CustomPlaybackSpeedPatch.getTapAndHoldSpeed();
        speedToRestore = lockedSpeed > 0 ? speedBeforeLock : VideoInformation.getPlaybackSpeed();
        holding = true;
        pressY = fingerY;
        progress = 0;
        applySpeed(holdSpeed);
        if (!pressYUnknown) view.post(this::cancelTouchForApp);
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        view.showHold(new DecimalFormat("#.##x").format(holdSpeed), !hasLocked(view.getContext()));
        return true;
    }

    private void moveHold() {
        final HoldLockView view = activeRef.get();
        if (view == null) return;
        if (pressYUnknown) {
            pressYUnknown = false;
            pressY = fingerY;
            cancelTouchForApp();
        }
        final float distance = (fingerY - pressY) / view.getResources().getDisplayMetrics().density;
        final float next = Math.max(0, Math.min(1, distance / LOCK_DISTANCE_DP));
        if (next >= 1 && progress < 1) {
            view.performHapticFeedback(Build.VERSION.SDK_INT >= 34
                    ? HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                    : HapticFeedbackConstants.CLOCK_TICK);
        }
        progress = next;
        view.setProgress(progress);
    }

    /** The finger is lifted: a full ring locks the speed, anything less ends the hold and any lock. */
    private void endHold() {
        holding = false;
        pressYUnknown = false;
        final HoldLockView view = activeRef.get();
        if (progress >= 1) {
            speedBeforeLock = speedToRestore;
            lockedSpeed = holdSpeed;
            keepShortsSpeed(lockedSpeed);
            if (view != null) {
                view.getContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(HAS_LOCKED, true).apply();
                view.showLocked();
            }
        } else {
            if (lockedSpeed > 0) keepShortsSpeed(speedToRestore);
            lockedSpeed = 0;
            applySpeed(speedToRestore);
            if (view != null) view.hide();
        }
    }

    /** Back to how it was before the hold, which keeps a lock from earlier. */
    private void cancelHold() {
        holding = false;
        pressYUnknown = false;
        applySpeed(lockedSpeed > 0 ? lockedSpeed : speedToRestore);
        final HoldLockView view = activeRef.get();
        if (view != null) view.hide();
    }

    private static boolean hasLocked(Context context) {
        final SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getBoolean(HAS_LOCKED, false);
    }

    // endregion

    // region speed

    private void applySpeed(float speed) {
        if (VideoInformation.getPlaybackSpeed() == speed) return;
        if (ShortsPlayerState.isOpen()) {
            // The Shorts player ignores changePlaybackSpeed.
            VideoInformation.setShortsPlaybackSpeed(speed);
        } else {
            VideoInformation.changePlaybackSpeed(speed);
        }
    }

    /**
     * The app sets the speed of every new Short, and Morphe replaces it with the speed selected
     * in the Shorts player until that closes. A lock in Shorts is such a speed.
     */
    private void keepShortsSpeed(float speed) {
        if (lockedInShorts && ShortsPlayerState.isOpen()) {
            RememberPlaybackSpeedPatch.setShortsSelectedPlaybackSpeed(speed);
        }
    }

    private void speedChanged(float speed) {
        // In Shorts, Morphe keeps the locked speed for each new Short.
        if (lockedSpeed <= 0 || holding || lockedInShorts || speed == lockedSpeed) return;

        if (SystemClock.uptimeMillis() < keepLockUntil) {
            // The app or another patch set the speed of the new video.
            applySpeed(lockedSpeed);
        } else {
            // A speed picked elsewhere, such as in the speed menu, ends the lock.
            lockedSpeed = 0;
        }
    }

    private void videoChanged() {
        if (holding) cancelHold();
        if (lockedSpeed <= 0) return;
        // Like X, a lock carries over to the next videos.
        keepLockUntil = SystemClock.uptimeMillis() + KEEP_LOCK_AFTER_VIDEO_CHANGE_MS;
        applySpeed(lockedSpeed);
    }

    /** Opening or closing Shorts switches player, which ends a hold and a lock of the other player. */
    private void shortsChanged() {
        if (holding) cancelHold();
        if (lockedSpeed > 0 && lockedInShorts != ShortsPlayerState.isOpen()) lockedSpeed = 0;
    }

    private void playerTypeChanged(PlayerType type) {
        if (holding && !type.isMaximizedOrFullscreen()) cancelHold();
    }

    // endregion
}
