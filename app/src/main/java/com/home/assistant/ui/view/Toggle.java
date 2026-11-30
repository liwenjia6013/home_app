package com.home.assistant.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class Toggle extends View {
    public interface OnChange {
        void onChanged(boolean on);
    }

    private boolean on;
    private float progress;
    private OnChange listener;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public Toggle(Context c, boolean on) {
        super(c);
        this.on = on;
        this.progress = on ? 1f : 0f;
        knob.setColor(0xFFFFFFFF);
        knob.setStyle(Paint.Style.FILL);
        setLayoutParams(new android.widget.LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(26)));
        setClickable(true);
    }

    public boolean isOn() {
        return on;
    }

    public void setOnChange(OnChange l) {
        listener = l;
    }

    @Override
    public boolean performClick() {
        toggle();
        return true;
    }

    public void toggle() {
        on = !on;
        ValueAnimator a = ValueAnimator.ofFloat(progress, on ? 1f : 0f);
        a.setDuration(150);
        a.setInterpolator(Motion.EASE);
        a.addUpdateListener((anim) -> {
            progress = (float) anim.getAnimatedValue();
            invalidate();
        });
        a.start();
        performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        if (listener != null) {
            listener.onChanged(on);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight();
        float w = getWidth();
        float r = h / 2f;
        int offColor = 0xFFE5DCC9;
        int onColor = Ui.OK;
        int color = blend(offColor, onColor, progress);
        track.setColor(color);
        track.setStyle(Paint.Style.FILL);
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, r, r, track);
        float pad = Ui.dp(3);
        float kr = r - pad;
        float cx = pad + kr + (w - 2 * (pad + kr)) * progress;
        canvas.drawCircle(cx, r, kr, knob);
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
