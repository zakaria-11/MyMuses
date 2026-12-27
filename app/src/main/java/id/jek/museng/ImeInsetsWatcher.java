package id.jek.museng;

import android.content.res.Configuration;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * SATU helper insets untuk MainActivity dan FloatingService
 * (v4.3.4). API query insets maksimum IME dibuang total dari
 * seluruh kode: crash IllegalArgumentException di OEM saat
 * keyboard dibuka (HP v4.3.3). Target tinggi keyboard dari
 * upperBound WindowInsetsAnimationCompat.onStart + cache per
 * orientasi + koreksi settle getInsets biasa 160ms.
 *
 * Anti-flicker: layout hanya berubah saat target berubah,
 * nilai animasi per frame tidak diterapkan. Semua pemanggilan
 * getInsets/isVisible/listener insets hanya di file ini,
 * dikunci tests/check-regressions.py.
 */
public final class ImeInsetsWatcher {

    public interface Listener {
        /** bars = systemBars+cutout; imeTargetPx = target akhir. */
        void onInsets(Insets bars, int imeTargetPx);
    }

    private final View view;
    private final Listener listener;
    private final int settleThresholdPx;
    private final int[] cacheByOrientation = new int[2];
    private int targetPx;
    private int lastVisiblePx;
    private boolean imeVisible;
    private boolean animating;
    private Insets lastBars = Insets.NONE;
    private Runnable settleRunnable;

    private ImeInsetsWatcher(View view, Listener listener) {
        this.view = view;
        this.listener = listener;
        this.settleThresholdPx = Math.max(1, Math.round(
                24f * view.getResources()
                        .getDisplayMetrics().density));
    }

    public static ImeInsetsWatcher attach(View view,
                                          Listener listener) {
        ImeInsetsWatcher watcher = new ImeInsetsWatcher(view, listener);
        watcher.install();
        return watcher;
    }

    private int orientationIndex() {
        boolean landscape = view.getResources().getConfiguration()
                .orientation == Configuration.ORIENTATION_LANDSCAPE;
        return ImePolicy.orientationIndex(landscape);
    }

    private void emit() {
        listener.onInsets(lastBars, targetPx);
    }

    private void setTarget(int next) {
        if (next == targetPx) return;
        targetPx = next;
        emit();
    }

    private void scheduleSettle() {
        cancelSettle();
        settleRunnable = () -> {
            settleRunnable = null;
            if (!imeVisible) return;
            int idx = orientationIndex();
            cacheByOrientation[idx] = ImePolicy.cacheUpdate(
                    cacheByOrientation[idx], lastVisiblePx);
            setTarget(ImePolicy.settleCorrection(
                    targetPx, lastVisiblePx, settleThresholdPx));
        };
        view.postDelayed(settleRunnable, ImePolicy.SETTLE_MS);
    }

    private void cancelSettle() {
        if (settleRunnable != null) {
            view.removeCallbacks(settleRunnable);
            settleRunnable = null;
        }
    }

    private void install() {
        ViewCompat.setWindowInsetsAnimationCallback(view,
                new WindowInsetsAnimationCompat.Callback(
                        WindowInsetsAnimationCompat.Callback
                                .DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                    @Override
                    public WindowInsetsAnimationCompat.BoundsCompat
                            onStart(
                            WindowInsetsAnimationCompat animation,
                            WindowInsetsAnimationCompat.BoundsCompat
                                    bounds) {
                        if ((animation.getTypeMask()
                                & WindowInsetsCompat.Type.ime()) != 0) {
                            animating = true;
                            int idx = orientationIndex();
                            int target = ImePolicy.animationTarget(
                                    bounds.getUpperBound().bottom,
                                    cacheByOrientation[idx]);
                            cacheByOrientation[idx] =
                                    ImePolicy.cacheUpdate(
                                            cacheByOrientation[idx],
                                            target);
                            if (target > 0) setTarget(target);
                        }
                        return bounds;
                    }

                    @Override
                    public WindowInsetsCompat onProgress(
                            WindowInsetsCompat insets,
                            java.util.List<WindowInsetsAnimationCompat>
                                    running) {
                        // Nilai per frame sengaja tidak diterapkan:
                        // target upperBound yang dipakai.
                        return insets;
                    }

                    @Override
                    public void onEnd(
                            WindowInsetsAnimationCompat animation) {
                        if ((animation.getTypeMask()
                                & WindowInsetsCompat.Type.ime()) != 0) {
                            animating = false;
                            if (imeVisible) scheduleSettle();
                        }
                    }
                });
        ViewCompat.setOnApplyWindowInsetsListener(view,
                (v, insets) -> {
                    lastBars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                                    | WindowInsetsCompat.Type
                                            .displayCutout());
                    imeVisible = insets.isVisible(
                            WindowInsetsCompat.Type.ime());
                    lastVisiblePx = insets.getInsets(
                            WindowInsetsCompat.Type.ime()).bottom;
                    if (!imeVisible) {
                        cancelSettle();
                        animating = false;
                        setTarget(0);
                        emit();
                        return insets;
                    }
                    int idx = orientationIndex();
                    int target = ImePolicy.applyTarget(true,
                            lastVisiblePx, cacheByOrientation[idx],
                            targetPx);
                    boolean changed = target != targetPx;
                    targetPx = target;
                    emit();
                    if (!animating) scheduleSettle();
                    return insets;
                });
        ViewCompat.requestApplyInsets(view);
    }

    public void detach() {
        cancelSettle();
        ViewCompat.setOnApplyWindowInsetsListener(view, null);
        ViewCompat.setWindowInsetsAnimationCallback(view, null);
    }
}
