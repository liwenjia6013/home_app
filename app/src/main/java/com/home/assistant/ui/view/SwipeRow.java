package com.home.assistant.ui.view;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * 左滑操作容器：底层「置顶 72 + 删除 88」两格，上层内容左移露出；只处理横向手势，纵向交还滚动。
 * 几何：容器圆角 16 并裁剪子层（红底/置顶格与内容同顶同底一整块、不外露上下边）；闭合态动作层完全不可见。
 */
public class SwipeRow extends FrameLayout {
    public interface OnDelete {
        void onDelete();
    }

    public interface OnPin {
        void onPin();
    }

    public interface OnOpen {
        void onOpen(SwipeRow row);
    }

    private static final int PIN_W = 72;
    private static final int DEL_W = 88;

    private final int maxSlide;
    private final View content;
    private final TextView pin;
    private final TextView red;
    private boolean pinned;
    private OnDelete onDelete;
    private OnPin onPin;
    private OnOpen onOpen;
    private boolean open;
    private float downX, downY;
    private boolean horizontal;
    private float lastX;

    public SwipeRow(Context c, View content, OnDelete del) {
        this(c, content, del, null);
    }

    public SwipeRow(Context c, View content, OnDelete del, OnPin pinAction) {
        super(c);
        // 容器整体圆角 16 并裁剪：红底/置顶格不会超出内容卡的上下边（修「红底上下边漏头」）
        setBackground(Ui.bg(Ui.CARD, 16));
        setClipToOutline(true);
        this.content = content;
        this.onDelete = del;
        this.onPin = pinAction;
        maxSlide = Ui.dp(PIN_W + DEL_W);

        pin = Ui.text("置顶", 12f, Ui.INK2, true);
        pin.setGravity(Gravity.CENTER);
        pin.setBackground(Ui.bg(0xFFF2EBDF, 0));
        pin.setVisibility(View.INVISIBLE);
        addView(pin, new FrameLayout.LayoutParams(Ui.dp(PIN_W), FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.CENTER_VERTICAL));
        // 删除格右缘对齐容器右缘：置顶格在其左边
        ((FrameLayout.LayoutParams) pin.getLayoutParams()).rightMargin = Ui.dp(DEL_W);

        red = Ui.text("删除", 13f, 0xFFFFFFFF, true);
        red.setGravity(Gravity.CENTER);
        red.setBackground(Ui.bg(Ui.DANGER, 0));
        red.setVisibility(View.INVISIBLE);
        addView(red, new FrameLayout.LayoutParams(Ui.dp(DEL_W), FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.CENTER_VERTICAL));
        addView(content, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT));
    }

    /** 取消内容卡上的按压缩放反馈：左滑时卡片不能比红底矮（content 上可能有 Motion.press 的 0.96 缩放）。 */
    private void resetContentScale() {
        content.animate().cancel();
        content.setScaleX(1f);
        content.setScaleY(1f);
    }

    private void showActions(boolean show) {
        int want = show ? View.VISIBLE : View.INVISIBLE;
        if (red.getVisibility() != want) {
            red.setVisibility(want);
            pin.setVisibility(want);
        }
    }

    public void setOnOpen(OnOpen o) {
        this.onOpen = o;
    }

    /** 置顶格文案随状态切换：未置顶「置顶」、已置顶「取消置顶」（4 字降 11sp 不折行）。 */
    public void setPinned(boolean on) {
        this.pinned = on;
        pin.setText(on ? "取消置顶" : "置顶");
        pin.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, on ? 11f : 12f);
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = true;
        showActions(true);
        content.animate().cancel();
        content.animate().translationX(-maxSlide).setDuration(150).start();
    }

    public void close() {
        open = false;
        content.animate().cancel();
        content.animate().translationX(0f).setDuration(150).withEndAction(() -> showActions(false)).start();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                lastX = downX;
                horizontal = false;
                if (open) {
                    return true;   // 展开态整行接管
                }
                break;
            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (!horizontal && Math.abs(dx) > Ui.dp(12) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    horizontal = true;
                    resetContentScale();   // 左滑开始，取消按压缩放，保证卡片与红底同高
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                break;
            }
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                lastX = downX;
                horizontal = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (!horizontal) {
                    if (open && Math.abs(dy) > Ui.dp(8)) {
                        close();
                        getParent().requestDisallowInterceptTouchEvent(false);
                        return false;
                    }
                    if (Math.abs(dx) > Ui.dp(12) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                        horizontal = true;
                        resetContentScale();   // 左滑开始，取消按压缩放
                        getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (Math.abs(dy) > Ui.dp(8)) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                        return false;
                    }
                }
                if (horizontal) {
                    content.animate().cancel();
                    float tx = Math.max(-maxSlide, Math.min(0, content.getTranslationX() + (ev.getX() - lastX)));
                    content.setTranslationX(tx);
                    showActions(tx < 0);
                    lastX = ev.getX();
                    return true;
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (horizontal) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                    if (content.getTranslationX() <= -maxSlide / 2f) {
                        open();
                        if (onOpen != null) {
                            onOpen.onOpen(this);
                        }
                    } else {
                        close();
                    }
                } else if (open) {
                    // 展开态：点删除区 → 删除；点置顶区 → 置顶；点内容区 → 收起
                    float x = ev.getX();
                    int w = getWidth();
                    if (x > w - Ui.dp(DEL_W)) {
                        close();
                        if (onDelete != null) {
                            onDelete.onDelete();
                        }
                    } else if (x > w - Ui.dp(PIN_W + DEL_W)) {
                        close();
                        if (onPin != null) {
                            onPin.onPin();
                        }
                    } else {
                        close();
                    }
                }
                horizontal = false;
                return true;
            default:
                return super.onTouchEvent(ev);
        }
    }
}
