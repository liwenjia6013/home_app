package com.home.assistant.ui.view;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public class Segment extends FrameLayout {
    public interface OnSelect {
        void onSelect(int index);
    }

    private final int count;
    private int selected;
    private final TextView[] tabs;
    private OnSelect listener;
    /** 选中段白底的横向位置（像素），自绘，不用子 View —— 子 View 首帧改 LayoutParams 不生效 */
    private float pillX;
    private ValueAnimator pillAnim;
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    public Segment(Context c, String[] items, int index) {
        super(c);
        count = items.length;
        selected = index;
        setBackground(Ui.bg(Ui.CHIP, 12));
        int h = Ui.dp(40);
        setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));

        pillPaint.setColor(0xFFFFFFFF);

        LinearLayout bar = Ui.row();
        bar.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));
        tabs = new TextView[count];
        for (int i = 0; i < count; i++) {
            final int idx = i;
            TextView t = new TextView(c);
            t.setText(items[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            t.setIncludeFontPadding(false);
            t.setTextColor(i == index ? Ui.INK : Ui.INK3);
            if (i == index) {
                t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            }
            t.setOnClickListener(v -> {
                select(idx);
            });
            tabs[i] = t;
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        addView(bar);
    }

    public Segment onSelect(OnSelect l) {
        listener = l;
        return this;
    }

    public int selected() {
        return selected;
    }

    public void select(int idx) {
        if (idx == selected) {
            return;
        }
        selected = idx;
        for (int i = 0; i < count; i++) {
            tabs[i].setTextColor(i == idx ? Ui.INK : Ui.INK3);
            tabs[i].setTypeface(i == idx ? Typeface.create("sans-serif-medium", Typeface.NORMAL) : Typeface.DEFAULT);
            tabs[i].animate().alpha(1f).setDuration(150).start();
        }
        place(true);
        performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
        if (listener != null) {
            listener.onSelect(idx);
        }
    }

    private void place(boolean animate) {
        int cell = getWidth() / count;
        if (cell == 0) {
            return;
        }
        float x = selected * cell;
        if (!animate) {
            pillX = x;
            invalidate();
            return;
        }
        if (pillAnim != null) {
            pillAnim.cancel();
        }
        ValueAnimator a = ValueAnimator.ofFloat(pillX, x);
        a.setDuration(220);
        a.setInterpolator(Motion.SPRING);
        a.addUpdateListener(animation -> {
            pillX = (float) animation.getAnimatedValue();
            invalidate();
        });
        pillAnim = a;
        a.start();
    }

    /** 选中段白底画在 tab 文字下面（自绘，保证首帧就有）。 */
    @Override
    protected void dispatchDraw(Canvas canvas) {
        int cell = getWidth() / count;
        if (cell > 0) {
            int inset = Ui.dp(3);
            int top = Ui.dp(3);
            int height = Math.min(Ui.dp(34), getHeight() - inset * 2);
            pillRect.set(pillX + inset, top, pillX + cell - inset, top + height);
            canvas.drawRoundRect(pillRect, Ui.dp(9), Ui.dp(9), pillPaint);
        }
        super.dispatchDraw(canvas);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        place(false);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // 宽度定下来后把白底放到选中段（首帧 before 布局时 getWidth 还是 0）
        int cell = getWidth() / count;
        if (cell > 0 && pillAnim == null) {
            pillX = selected * cell;
        }
    }
}
