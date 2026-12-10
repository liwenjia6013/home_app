package com.home.assistant.ui.view;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** 左滑删除容器：底层红底「删除」，上层内容左移露出；只处理横向手势，纵向交还给滚动。 */
public class SwipeRow extends FrameLayout {
    public interface OnDelete {
        void onDelete();
    }

    public interface OnOpen {
        void onOpen(SwipeRow row);
    }

    private final int maxSlide;
    private final View content;
    private final TextView red;
    private OnDelete onDelete;
    private OnOpen onOpen;
    private boolean open;
    private float downX, downY;
    private boolean horizontal;
    private float lastX;

    public SwipeRow(Context c, View content, OnDelete del) {
        super(c);
        // 方向 B：容器底色取页面底（不再铺白卡）；红底静止时 INVISIBLE，所以按压/圆角都不会透红
        setBackgroundColor(Ui.BG);
        this.content = content;
        this.onDelete = del;
        maxSlide = Ui.dp(88);

        red = Ui.text("删除", 13f, 0xFFFFFFFF, true);
        red.setGravity(Gravity.CENTER);
        red.setBackground(Ui.bg(Ui.DANGER, 16));
        red.setVisibility(View.INVISIBLE);  // 闭合态隐藏：未左滑时绝不露红
        addView(red, new FrameLayout.LayoutParams(maxSlide, FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END | Gravity.CENTER_VERTICAL));
        // 根治：保留 content 自带的固定高度（合同/成员/备忘行设了 72 不能被覆盖成 WRAP_CONTENT）
        ViewGroup.LayoutParams clp = content.getLayoutParams();
        int contentH = (clp != null && clp.height > 0) ? clp.height : FrameLayout.LayoutParams.WRAP_CONTENT;
        addView(content, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, contentH));
    }

    /** 红底只在左滑/展开时可见；闭合态隐藏，避免页面背景或圆角透红。 */
    private void showRed(boolean show) {
        int want = show ? View.VISIBLE : View.INVISIBLE;
        if (red.getVisibility() != want) {
            red.setVisibility(want);
        }
    }

    public void setOnOpen(OnOpen o) {
        this.onOpen = o;
    }

    public boolean isOpen() {
        return open;
    }

    public void open() {
        open = true;
        showRed(true);
        content.animate().cancel();
        content.animate().translationX(-maxSlide).setDuration(150).start();
    }

    public void close() {
        open = false;
        content.animate().cancel();
        // 回弹到 0 之后才隐藏红底，避免途中突然消失
        content.animate().translationX(0f).setDuration(150).withEndAction(() -> showRed(false)).start();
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
                    // 展开态：整行接管，在 onTouchEvent 里区分「点删除」/「点内容收起」
                    return true;
                }
                break;
            case MotionEvent.ACTION_MOVE: {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (!horizontal && Math.abs(dx) > Ui.dp(12) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    horizontal = true;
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
                        getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (Math.abs(dy) > Ui.dp(8)) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                        return false;
                    }
                }
                if (horizontal) {
                    content.animate().cancel();  // 拖动接管动画，避免回弹动画和手指抢 translationX
                    float tx = Math.max(-maxSlide, Math.min(0, content.getTranslationX() + (ev.getX() - lastX)));
                    content.setTranslationX(tx);
                    showRed(tx < 0);  // 只有真的左移了才露红底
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
                    // 展开态：点删除区 → 删除；点内容区 → 收起
                    if (ev.getX() > getWidth() - maxSlide) {
                        close();
                        if (onDelete != null) {
                            onDelete.onDelete();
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
