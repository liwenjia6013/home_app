package com.home.assistant.ui.view;

import android.content.Context;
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
    private final View indicator;
    private final TextView[] tabs;
    private OnSelect listener;

    public Segment(Context c, String[] items, int index) {
        super(c);
        count = items.length;
        selected = index;
        setBackground(Ui.bg(Ui.CHIP, 12));
        int h = Ui.dp(40);
        setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h));

        indicator = new View(c);
        indicator.setBackground(Ui.bg(0xFFFFFFFF, 9));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(0, Ui.dp(34));
        ilp.topMargin = Ui.dp(3);
        ilp.leftMargin = Ui.dp(3);
        addView(indicator, ilp);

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
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) indicator.getLayoutParams();
        lp.width = cell - Ui.dp(6);
        lp.leftMargin = Ui.dp(3);
        indicator.setLayoutParams(lp);
        float x = selected * cell;
        if (animate) {
            indicator.animate().translationX(x).setDuration(220).setInterpolator(Motion.SPRING).start();
        } else {
            indicator.setTranslationX(x);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        place(false);
    }
}
