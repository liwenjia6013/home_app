package com.home.assistant.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.animation.ValueAnimator;
import android.animation.Animator;

/**
 * 自绘滚轮：5 行可见、行高 44、选中行居中带底，松手吸附到最近一行。
 * 无第三方依赖；年月日三列各自的候选项由调用方用 {@link #setItems(String[], int)} 重建。
 */
public class Wheel extends View {
    public interface OnPick {
        void onPick(int index);
    }

    private static final int VISIBLE = 5;

    private String[] items = new String[0];
    private int selected;
    private float pos;
    private OnPick listener;
    private final int rowHeight = Ui.dp(44);

    private final Paint normalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boldPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pill = new RectF();

    private float downY;
    private float downPos;
    private boolean dragging;
    private ValueAnimator snap;

    public Wheel(Context c) {
        super(c);
        normalPaint.setTextAlign(Paint.Align.CENTER);
        normalPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15,
                getResources().getDisplayMetrics()));
        normalPaint.setColor(Ui.INK3);
        boldPaint.setTextAlign(Paint.Align.CENTER);
        boldPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 22,
                getResources().getDisplayMetrics()));
        boldPaint.setColor(Ui.INK);
        boldPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        pillPaint.setColor(Ui.TINT_SAND);
    }

    public void setItems(String[] items, int index) {
        this.items = items == null ? new String[0] : items;
        this.selected = Math.max(0, Math.min(index, this.items.length - 1));
        this.pos = selected;
        invalidate();
    }

    public int selected() {
        return selected;
    }

    public void setOnPick(OnPick l) {
        listener = l;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(resolveSize(getSuggestedMinimumWidth(), widthSpec), rowHeight * VISIBLE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (items.length == 0) {
            return;
        }
        float centerY = getHeight() / 2f;
        // 选中行底：固定在中间，不随滚动移动
        pill.set(getPaddingLeft() + Ui.dp(4), centerY - Ui.dp(20),
                getWidth() - getPaddingRight() - Ui.dp(4), centerY + Ui.dp(20));
        canvas.drawRoundRect(pill, Ui.dp(10), Ui.dp(10), pillPaint);

        float baselineShift = -(boldPaint.descent() + boldPaint.ascent()) / 2f;
        for (int i = 0; i < items.length; i++) {
            float dy = (i - pos) * rowHeight;
            if (Math.abs(dy) > rowHeight * (VISIBLE / 2f + 1)) {
                continue;
            }
            float y = centerY + dy;
            boolean picked = Math.abs(dy) < rowHeight / 2f;
            float alpha = picked ? 1f : Math.max(0.22f, 1f - Math.abs(dy) / rowHeight * 0.5f);
            Paint p = picked ? boldPaint : normalPaint;
            int color = p.getColor();
            p.setAlpha((int) (255 * alpha));
            canvas.drawText(items[i], getWidth() / 2f, y + baselineShift, p);
            p.setAlpha(255);
            p.setColor(color);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (items.length == 0) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancelSnap();
                downY = e.getY();
                downPos = pos;
                dragging = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    float raw = downPos - (e.getY() - downY) / rowHeight;
                    pos = Math.max(0f, Math.min(items.length - 1f, raw));
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    snapTo(Math.round(pos));
                }
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void snapTo(final int target) {
        cancelSnap();
        ValueAnimator a = ValueAnimator.ofFloat(pos, target);
        a.setDuration(160);
        a.addUpdateListener(animation -> {
            pos = (float) animation.getAnimatedValue();
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                pos = target;
                if (selected != target) {
                    selected = target;
                    if (listener != null) {
                        listener.onPick(target);
                    }
                }
                invalidate();
            }
        });
        snap = a;
        a.start();
    }

    private void cancelSnap() {
        if (snap != null) {
            snap.cancel();
            snap = null;
        }
    }
}
