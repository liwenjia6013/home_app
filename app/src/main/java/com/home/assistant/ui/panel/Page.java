package com.home.assistant.ui.panel;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Ui;

public abstract class Page extends FrameLayout {
    protected final HomeActivity act;
    protected final LinearLayout body;
    protected final ScrollView scroll;
    private final TextView rightView;
    private LinearLayout shell;
    private View bottomBar;
    private FrameLayout back;
    private TextView titleView;
    private View headerRightView;
    private boolean rendered;

    public boolean fromBottom;

    /** 无转场动画：push/pop 时直接切换、不做滑动/淡入（如笔记编辑页）。 */
    public boolean noTransition = false;

    protected Page(HomeActivity a) {
        this(a, null, null, null);
    }

    protected Page(HomeActivity a, String title, String right, final Runnable rightAction) {
        super(a);
        act = a;
        setBackgroundColor(Ui.PAGE);
        LinearLayout shell = Ui.col();
        this.shell = shell;
        addView(shell, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rightView = right == null ? null : Ui.headerAction(right);
        if (title != null) {
            shell.addView(header(title, rightView));
            if (rightAction != null) {
                setRightAction(rightAction);
            }
        }

        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        body = Ui.col();
        body.setPadding(Ui.dp(20), Ui.dp(6), Ui.dp(20), Ui.dp(30));
        scroll.addView(body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        shell.addView(scroll, slp);
    }

    /** 上传等耗时动作期间改右上按钮文案（如「上传中…」）。 */
    protected void setRightLabel(String label) {
        if (rightView != null) {
            rightView.setText(label);
        }
    }

    /** 隐藏/显示右上按钮（多选态把「取消」挪进浮条后，右上不再放第二个取消）。 */
    protected void setRightVisible(boolean visible) {
        if (rightView != null) {
            rightView.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        }
    }

    /** 右上按钮切换成橙色文字动作（多选态「取消」用）；传 false 恢复深色胶囊。 */
    protected void setRightAsText(boolean asText) {
        if (rightView != null) {
            rightView.setBackground(asText ? null : Ui.bg(Ui.INK, 14));
            rightView.setTextColor(asText ? Ui.BRAND : 0xFFFFFFFF);
            rightView.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        }
    }

    /** 耗时动作期间置灰右上按钮，防连点。 */
    protected void setRightEnabled(boolean enabled) {
        if (rightView != null) {
            rightView.setEnabled(enabled);
            rightView.setAlpha(enabled ? 1f : 0.5f);
        }
    }

    /** 底部固定栏（编辑器工具栏等）：加在滚动区下方，随键盘上浮；幂等——重复调用先移除旧栏。 */
    /** 底部固定栏：加在滚动区下方；传 null 表示移除（只移除旧栏、不加新栏）。 */
    protected void setBottomBar(View v) {
        if (shell != null) {
            if (bottomBar != null) {
                shell.removeView(bottomBar);
            }
            bottomBar = v;
            if (v != null) {
                shell.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
    }

    protected void setRightAction(final Runnable r) {        if (rightView != null) {
            Motion.press(rightView);
            rightView.setOnClickListener(v -> {
                r.run();
            });
        }
    }

    /** 页头右侧放自定义视图（如无底色文字按钮），替换默认深色胶囊；在 build() 里调用，幂等。 */
    protected void setHeaderRight(View v) {
        if (titleView == null) {
            return;
        }
        View p = (View) titleView.getParent();
        if (!(p instanceof LinearLayout)) {
            return;
        }
        LinearLayout h = (LinearLayout) p;
        if (headerRightView != null && headerRightView.getParent() == h) {
            h.removeView(headerRightView);
        }
        if (rightView != null && rightView.getParent() == h) {
            h.removeView(rightView);
        }
        headerRightView = v;
        h.addView(v);
    }

    private View header(String title, TextView right) {
        LinearLayout h = Ui.row();
        h.setPadding(Ui.dp(14), Ui.dp(6), Ui.dp(14), Ui.dp(6));
        h.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(52)));

        back = new FrameLayout(getContext());
        back.setBackground(Ui.bg(Ui.CARD, 16));
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(32), Ui.dp(32)));
        back.setVisibility(View.GONE);
        back.setContentDescription("返回");
        IconView chev = Ui.icon("back", 18, Ui.INK);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER);
        back.addView(chev, ilp);
        back.setOnClickListener(v -> {
            if (!onBackPressed()) {
                act.pop();
            }
        });
        Motion.press(back);
        h.addView(back);

        TextView t = Ui.title(title, 17f);
        t.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = Ui.dp(6);
        h.addView(t, tlp);
        titleView = t;

        if (right != null) {
            h.addView(right);
        }
        return h;
    }

    public void render() {
        if (rendered) {
            return;
        }
        rendered = true;

        boolean pop = act.canPop();
        if (back != null) {
            back.setVisibility(pop ? View.VISIBLE : View.GONE);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) titleView.getLayoutParams();
            lp.leftMargin = Ui.dp(pop ? 9 : 6);
            titleView.setLayoutParams(lp);
        }
        build();
    }

    /** 页面成为栈顶（显示）时回调；子类可借它切换窗口样式（如深色预览页的状态栏）。 */
    public void onShown() {
        applyWindowStyle(darkWindow());
    }

    /** 是否深色页面（状态栏/导航栏深底白字）；默认 false。 */
    protected boolean darkWindow() {
        return false;
    }

    /** 按页面深浅切换状态栏/导航栏配色与图标明暗，避免深色页出现浅色条或看不见图标。 */
    private void applyWindowStyle(boolean dark) {
        android.view.Window w = act.getWindow();
        if (w == null) {
            return;
        }
        int bar = dark ? 0xFF12100E : Ui.PAGE;
        w.setStatusBarColor(bar);
        w.setNavigationBarColor(bar);
        android.view.View deco = w.getDecorView();
        int light = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                | android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        int flags = deco.getSystemUiVisibility();
        deco.setSystemUiVisibility(dark ? (flags & ~light) : (flags | light));
    }

    public void reload() {
        body.removeAllViews();
        build();
    }

    public boolean onResult(int requestCode, int resultCode, android.content.Intent data) {
        return false;
    }

    /** 返回键/页头返回先问子类：返回 true 表示已消费（如退出多选态），false 才走默认 pop。 */
    public boolean onBackPressed() {
        return false;
    }

    /** Activity onResume 时转发给栈顶页：页面可据此重查权限/刷新状态（例如从系统设置授权后返回）。 */
    public void onPageResume() {
    }

    /** 运行时权限结果路由：默认无处理，子类按需重写（如保存到相册的存储权限）。 */
    public void onPermissionResult(int requestCode, boolean granted) {
    }

    protected abstract void build();

    protected void add(View v) {
        add(v, 0);
    }

    /**
     * 往滚动区追加一个块。
     * 高度规则（踩过三次的坑，务必保持）：调用方自带固定高度（height > 0 且不是 MATCH_PARENT/WRAP_CONTENT）
     * 就沿用它的高度；否则才用 WRAP_CONTENT。
     * 原因：普通 View 在 LinearLayout 里拿到 AT_MOST 约束时，View.getDefaultSize() 会返回「可用空间」，
     * 把固定 1dp 的分割线拉成整屏高度，后面的内容会被顶出视口（短页面 fillViewport 下还滚不动）。
     */
    protected void add(View v, float topGapDp) {
        ViewGroup.LayoutParams old = v.getLayoutParams();
        int h = ViewGroup.LayoutParams.WRAP_CONTENT;
        if (old != null && old.height > 0) {
            h = old.height;   // 保留调用方自带的固定高度（分割线 1dp、行高 72dp 等）
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h);
        lp.topMargin = Ui.dp(topGapDp);
        body.addView(v, lp);
    }

    protected void add(View v, float topGapDp, int heightPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightPx);
        lp.topMargin = Ui.dp(topGapDp);
        body.addView(v, lp);
    }

    protected void addWeight(View v, float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, weight);
        body.addView(v, lp);
    }

    protected void navInset() {
        body.setPadding(Ui.dp(20), Ui.dp(6), Ui.dp(20), Ui.dp(118));
    }

    protected void focusGroup(final View group) {
        scroll.post(() -> {
            scroll.smoothScrollTo(0, Math.max(0, group.getTop() - Ui.dp(8)));
            Motion.flash(group, 0xFFFFF3EA, Ui.CARD);
        });
    }

    public void scrollTop() {
        scroll.scrollTo(0, 0);
    }
}
