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
        body.setPadding(Ui.dp(Ui.PAGE_PAD), Ui.dp(8), Ui.dp(Ui.PAGE_PAD), Ui.dp(32));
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

    /** 耗时动作期间置灰右上按钮，防连点。 */
    protected void setRightEnabled(boolean enabled) {
        if (rightView != null) {
            rightView.setEnabled(enabled);
            rightView.setAlpha(enabled ? 1f : 0.5f);
        }
    }

    /** 底部固定栏（编辑器工具栏等）：加在滚动区下方，随键盘上浮；幂等——重复调用先移除旧栏。 */
    protected void setBottomBar(View v) {
        if (shell != null) {
            if (bottomBar != null) {
                shell.removeView(bottomBar);
            }
            bottomBar = v;
            shell.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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

    /** 方向 B 页头：总高 76；返回热区 48（视觉 24）；标题顶层 28 / 二级页 22；右侧文字动作热区 48。 */
    private View header(String title, TextView right) {
        LinearLayout h = Ui.row();
        h.setPadding(Ui.dp(Ui.PAGE_PAD), Ui.dp(8), Ui.dp(12), Ui.dp(12));
        h.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(76)));

        back = new FrameLayout(getContext());
        back.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(Ui.HIT), Ui.dp(Ui.HIT)));  // 热区 48，无底色
        back.setVisibility(View.GONE);
        back.setContentDescription("返回");
        IconView chev = Ui.icon("back", 24, Ui.INK);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(Ui.dp(24), Ui.dp(24), Gravity.CENTER);
        back.addView(chev, ilp);
        back.setOnClickListener(v -> {
            if (!onBackPressed()) {
                act.pop();
            }
        });
        Motion.press(back);
        h.addView(back);

        TextView t = Ui.title(title, Ui.FS_TAB_TITLE);
        t.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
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
        }
        if (titleView != null) {
            titleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, pop ? Ui.FS_PAGE_TITLE : Ui.FS_TAB_TITLE);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) titleView.getLayoutParams();
            lp.leftMargin = Ui.dp(pop ? 4 : 0);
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

    /** 运行时权限结果路由：默认无处理，子类按需重写（如保存到相册的存储权限）。 */
    public void onPermissionResult(int requestCode, boolean granted) {
    }

    protected abstract void build();

    protected void add(View v) {
        add(v, 0);
    }

    protected void add(View v, float topGapDp) {
        // 保住调用方自带的高度：分割线/固定行高这类 WRAP_CONTENT 会被「内容不足一屏 + fillViewport」
        // 二次测量成 EXACTLY(视口高) 的第一个子 View 吃掉全部剩余高度，后面兄弟被压成 0 高（批1 P0）。
        int h = ViewGroup.LayoutParams.WRAP_CONTENT;
        ViewGroup.LayoutParams cur = v.getLayoutParams();
        if (cur != null && cur.height > 0) {
            h = cur.height;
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
        body.setPadding(Ui.dp(Ui.PAGE_PAD), Ui.dp(8), Ui.dp(Ui.PAGE_PAD), Ui.dp(108));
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
