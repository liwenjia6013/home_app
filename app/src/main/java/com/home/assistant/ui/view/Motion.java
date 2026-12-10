package com.home.assistant.ui.view;

import android.animation.TimeInterpolator;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;

public final class Motion {
    public static final TimeInterpolator EASE = new PathInterpolator(0.32f, 0.72f, 0f, 1f);

    public static final TimeInterpolator SPRING = new PathInterpolator(0.34f, 1.12f, 0.64f, 1f);

    private Motion() {
    }

    public static void press(final View v) {
        v.setClickable(true);
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                view.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.96f).scaleY(0.96f)
                            .setDuration(80).setInterpolator(EASE).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(220).setInterpolator(SPRING).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** 大行/大卡按压：scale 0.985 + 1.5% tint（按下 100ms / 抬起 160ms ease-out，不震动）。 */
    public static void pressLarge(final View v) {
        v.setClickable(true);
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().scaleX(0.985f).scaleY(0.985f).setDuration(100).setInterpolator(EASE).start();
                    view.animate().alpha(0.985f).setDuration(100).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(160).setInterpolator(EASE).start();
                    view.animate().alpha(1f).setDuration(160).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    public static void pushStack(final View in, final View under, int width) {
        in.setTranslationX(width);
        in.animate().translationX(0f).setDuration(280).setInterpolator(EASE).start();
        if (under != null) {
            under.animate().translationX(-Ui.dp(28)).setDuration(280).setInterpolator(EASE).start();
        }
    }

    public static void popStack(final View out, final View under, int width, final Runnable end) {
        if (under != null) {
            under.animate().translationX(0f).setDuration(250).setInterpolator(EASE).start();
        }
        out.animate().translationX(width).setDuration(250).setInterpolator(EASE)
                .withEndAction(end).start();
    }

    public static void popDown(View out, final Runnable end) {
        out.animate().translationY(Ui.dp(600)).setDuration(300).setInterpolator(EASE)
                .withEndAction(end).start();
    }

    public static void popIn(View v) {
        v.setAlpha(0f);
        v.setScaleX(0.96f);
        v.setScaleY(0.96f);
        v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(180).setInterpolator(EASE).start();
    }

    public static void fadeIn(View v, int duration) {
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(duration).setInterpolator(EASE).start();
    }

    public static void flash(final View v, final int flashColor, final int normalColor) {
        v.setBackground(Ui.bg(flashColor, 16));
        v.postDelayed(() -> {
            v.animate().alpha(0.98f).setDuration(120).withEndAction(() -> {
                v.setBackground(Ui.bg(normalColor, 16));
                v.setAlpha(1f);
            }).start();
        }, 700L);
    }
}
