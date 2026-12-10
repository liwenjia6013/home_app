package com.home.assistant.ui.view;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.Data;


public final class Ui {
    private static Context ctx;
    private static float density = 2.7f;

    private Ui() {
    }

    public static void install(Context app) {
        ctx = app;
        density = app.getResources().getDisplayMetrics().density;
    }

    public static Context ctx() {
        return ctx;
    }

    public static int dp(float v) {
        return Math.round(v * density);
    }

    public static int c(int colorRes) {
        return ctx.getColor(colorRes);
    }

    // ---- 方向 B 设计 token（方向B-详细设计 v1.1 第二节）----
    public static final int INK = 0xFF1A1815;          // TEXT：主文字/标题
    public static final int INK2 = 0xFF6B5B47;         // TEXT_2：正文/次级
    public static final int INK3 = 0xFF7A6A55;         // TEXT_MUTED：meta/说明/字段标签（4.65:1）
    public static final int INK3_SOFT = 0xFFA89880;    // 只留给禁用态/装饰，不再承载文字
    public static final int BRAND = 0xFFB9573A;        // ACCENT_FILL：实心按钮/选中/勾选
    public static final int BRAND_TEXT = 0xFFA94E33;   // ACCENT_TEXT：文字动作/链接
    public static final int BRAND_DECOR = 0xFFE07856;  // 只做装饰/插画，不再承载文字或按钮填充
    public static final int DANGER = 0xFFB4553B;
    public static final int OK = 0xFF8CA07C;
    public static final int LINE = 0xFFDED7C9;         // 分割线/描边
    public static final int PAGE = 0xFFF6F4EF;         // BG：页面底（暖白）
    public static final int CARD = 0xFFFFFFFF;         // SURFACE：仅弹窗/表格/预览等例外
    public static final int CHIP = 0xFFF5EDE2;
    public static final int TINT_WARM = 0xFFFBEBE4;    // ACCENT_SOFT
    public static final int TINT_SAND = 0xFFF5EDE2;
    public static final int TINT_SAGE = 0xFFEBF0E6;
    public static final int TINT_CLAY = 0xFFF7E9E2;
    public static final int SCRIM = 0x732A1F14;

    // 语义别名（新组件用，旧代码可继续用 INK/PAGE/BRAND）
    public static final int BG = PAGE;
    public static final int SURFACE = CARD;
    public static final int TEXT = INK;
    public static final int TEXT_2 = INK2;
    public static final int TEXT_MUTED = INK3;
    public static final int ACCENT_FILL = BRAND;
    public static final int ACCENT_TEXT = BRAND_TEXT;
    public static final int ACCENT_SOFT = TINT_WARM;

    /** 方向 B 行高/间距/字号常量。 */
    public static final int ROW_H = 72;        // 两行列表行
    public static final int ROW_H_ONE = 64;    // 单行设置行
    public static final int PAGE_PAD = 20;     // 页面左右边距 / 分割线内缩
    public static final int HIT = 48;          // 最小热区
    public static final float FS_TAB_TITLE = 28f;
    public static final float FS_PAGE_TITLE = 22f;
    public static final float FS_DETAIL_TITLE = 24f;
    public static final float FS_HERO = 20f;
    public static final float FS_ROW = 15f;
    public static final float FS_BODY = 13f;
    public static final float FS_META = 11f;

    public static GradientDrawable bg(int color, float radiusDp) {
        // 不再跨 View 共享同一个 Drawable：Drawable 只能挂一个 Callback（View），
        // 共享时某一次 setVisible(false)/setBounds 会把其它卡片的白底一起抹掉——
        // 实测「息屏再亮屏后卡片失去白底、内容裸浮」就是它：每次新建，互不影响。
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    public static GradientDrawable strokeBg(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    public static GradientDrawable topRounded(int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadii(new float[]{dp(radiusDp), dp(radiusDp), dp(radiusDp), dp(radiusDp), 0, 0, 0, 0});
        return d;
    }

    public static TextView text(CharSequence s, float sp, int color, boolean medium) {
        TextView v = new TextView(ctx);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        if (medium) {
            v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
        return v;
    }

    public static TextView title(String s, float sp) {
        return text(s, sp, INK, true);
    }

    public static TextView sub(String s) {
        return text(s, 12.5f, INK3, false);
    }

    public static TextView body(CharSequence s) {
        TextView v = text(s, 13.5f, INK2, false);
        v.setLineSpacing(dp(5), 1f);
        return v;
    }

    public static LinearLayout col() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout card() {
        return card(c(R.color.card), 16, 18);
    }

    /** 列表页数据卡内边距（v1.3.2 密排）：日历 / 账单 / 生日 / 我的提醒。全局 card() 的 18 不动。 */
    public static final float CARD_TIGHT = 12f;
    /** 编辑页卡片内边距（v1.3.2）。 */
    public static final float CARD_EDIT = 14f;
    /** 列表页卡片间距（v1.3.2 密排）。 */
    public static final float GAP_LIST = 8f;
    /** 编辑页卡片间距。 */
    public static final float GAP_EDIT = 8f;

    /**
     * 列表页数据卡：内边距取参数（设计写 cardTight(14)），圆角与底色同全局卡片。
     * 空态卡是明写例外（22/12），不要用它；编辑页沿用 card() 的 18 / 自定 14。
     */
    public static LinearLayout cardTight(float pad) {
        return card(c(R.color.card), 16, pad);
    }

    public static LinearLayout card(int color, float radius, float pad) {
        LinearLayout l = col();
        l.setBackground(bg(color, radius));
        int p = dp(pad);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static LinearLayout card(int color, float radius) {
        return card(color, radius, 0);
    }

    public static View divider() {
        View v = new View(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.8f)));
        v.setBackgroundColor(LINE);
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout.LayoutParams weight(int w, float weight) {
        return new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    public static View spacer() {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    public static void add(LinearLayout parent, View... views) {
        for (View v : views) {
            parent.addView(v);
        }
    }

    public static TextView pill(String label, boolean primary) {
        TextView v = text(label, 13f, primary ? 0xFFFFFFFF : BRAND, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(16), dp(9), dp(16), dp(9));
        v.setBackground(bg(primary ? BRAND : c(R.color.tint_warm), 12));
        return v;
    }

    public static TextView ghost(String label) {
        TextView v = text(label, 13f, INK, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(14), dp(10), dp(14), dp(10));
        v.setBackground(bg(CHIP, 12));
        return v;
    }

    public static TextView smallPill(String label, int bgColor, int fgColor) {
        TextView v = text(label, 10f, fgColor, true);
        v.setPadding(dp(7), dp(3), dp(7), dp(3));
        v.setBackground(bg(bgColor, 8));
        return v;
    }

    /** 页头动作（方向 B）：文字 13/600 ACCENT_TEXT，热区 ≥48，不再用深色胶囊。 */
    public static TextView headerAction(String label) {
        TextView v = text(label, FS_BODY, ACCENT_TEXT, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(HIT));
        v.setMinWidth(dp(HIT));
        v.setPadding(dp(8), 0, dp(8), 0);
        return v;
    }

    public static IconView icon(String name, float sizeDp, int color) {
        return new IconView(ctx, name, color, dp(sizeDp));
    }

    public static FrameLayout iconTile(String name, float sizeDp, int bgColor, int iconColor) {
        FrameLayout f = new FrameLayout(ctx);
        f.setBackground(bg(bgColor, 12));
        int s = dp(sizeDp);
        f.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        IconView ic = icon(name, sizeDp * 0.52f, iconColor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(sizeDp * 0.52f), dp(sizeDp * 0.52f), Gravity.CENTER);
        f.addView(ic, lp);
        return f;
    }

    public static ImageView rounded(int resId, int widthDp, int heightDp, float radiusDp) {
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageResource(resId);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), dp(heightDp)));
        final float r = radiusDp;
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(r));
            }
        });
        return iv;
    }

    public static ImageView circle(int resId, float sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageResource(resId);
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        int s = dp(sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return iv;
    }

    public static View familyAvatar(float sizeDp) {
        String rel = Data.str("avatar", "");
        java.io.File f = rel.isEmpty() ? null : new java.io.File(ctx.getFilesDir(), rel);
        android.graphics.Bitmap bmp = f != null && f.isFile() ? android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
        if (bmp == null) {
            return circle(R.drawable.family, sizeDp);
        }
        ImageView iv = new ImageView(ctx);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageBitmap(bmp);
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        int s = dp(sizeDp);
        iv.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return iv;
    }

    public static TextView initials(String name, float sizeDp) {
        int[] fills = {c(R.color.tint_warm), c(R.color.tint_sage), c(R.color.tint_sand), c(R.color.tint_clay)};
        int[] inks = {BRAND, c(R.color.ok), 0xFF9A7B4F, 0xFFB07A62};
        int slot = name.isEmpty() ? 0 : Math.abs(name.charAt(0) * 31 + name.charAt(name.length() - 1) + name.length()) % 4;
        TextView v = text(name.isEmpty() ? "?" : name.substring(0, 1), 18f, inks[slot], true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(bg(fills[slot], sizeDp / 2));
        int s = dp(sizeDp);
        v.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return v;
    }

    public static LinearLayout kvRow(String k, String v) {
        LinearLayout r = row();
        r.setPadding(0, dp(9), 0, dp(9));
        r.addView(text(k, 12.5f, INK3, false));
        r.addView(spacer());
        TextView val = text(v, 13f, INK, false);
        val.setGravity(Gravity.END);
        r.addView(val);
        return r;
    }

    public static LinearLayout menuRow(String icon, int tileBg, int iconColor, String title, String value, boolean chev) {
        LinearLayout r = row();
        r.setPadding(0, dp(11), 0, dp(11));
        r.addView(iconTile(icon, 34, tileBg, iconColor));
        LinearLayout col = col();
        TextView t = text(title, 14f, INK, true);
        col.addView(t);
        if (value != null) {
            TextView v = text(value, 11f, INK3, false);
            v.setPadding(0, dp(3), 0, 0);
            col.addView(v);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(12);
        r.addView(col, lp);
        if (value != null && !chev) {
        }
        if (chev) {
            View ic = icon("chev", 15, c(R.color.ink3));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(15), dp(15));
            ilp.leftMargin = dp(6);
            r.addView(ic, ilp);
        }
        r.setClickable(true);
        return r;
    }

    /** 方向 B 下划线字段：标签 11 TEXT_MUTED 在上、值 15 TEXT 在下，底边 1px LINE。 */
    public static LinearLayout field(String label, String value, String hint, EditText out) {
        LinearLayout c = col();
        c.setPadding(0, dp(10), 0, 0);
        c.addView(text(label, FS_META, TEXT_MUTED, false));
        EditText e = out;
        e.setText(value == null ? "" : value);
        e.setHint(hint == null ? "" : hint);
        e.setHintTextColor(TEXT_MUTED);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, FS_ROW);
        e.setTextColor(TEXT);
        e.setBackground(null);
        e.setPadding(0, dp(6), 0, dp(8));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setSingleLine(true);
        e.setFocusableInTouchMode(true);
        e.setContentDescription(label);
        c.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
        final View line = new View(ctx);
        line.setBackgroundColor(LINE);
        c.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.8f))));
        // 聚焦时底线变 ACCENT_TEXT（方向 B 输入框口径）
        e.setOnFocusChangeListener((v, has) -> line.setBackgroundColor(has ? ACCENT_TEXT : LINE));
        return c;
    }

    public static LinearLayout fieldRow(String labelText, String value, String hint, EditText out) {
        LinearLayout r = row();
        r.setPadding(0, dp(2), 0, dp(2));
        TextView l = text(labelText, 12.5f, INK2, false);
        l.setLayoutParams(new LinearLayout.LayoutParams(dp(86), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(l);
        EditText e = out;
        e.setText(value == null ? "" : value);
        e.setHint(hint == null ? "" : hint);
        e.setHintTextColor(c(R.color.ink3));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        e.setTextColor(INK);
        e.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        e.setBackground(null);
        e.setPadding(0, dp(11), 0, dp(11));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setSingleLine(true);
        e.setFocusableInTouchMode(true);
        // 输入框本身没有文字、hint 也不进无障碍树，把字段名挂上去：读屏能念，冒烟脚本也能按名点到
        e.setContentDescription(labelText);
        r.addView(e, weight(0, 1f));
        return r;
    }

    public static LinearLayout pair(View a, View b) {
        LinearLayout r = row();
        r.setGravity(Gravity.TOP);
        r.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        View gap = new View(ctx);
        r.addView(gap, new LinearLayout.LayoutParams(dp(12), 1));
        if (b == null) {
            View blank = new View(ctx);
            blank.setBackground(bg(c(R.color.clear), 16));
            r.addView(blank, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            r.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return r;
    }

    /** 区块标题（方向 B）：11/600 TEXT_MUTED，上间距 32、下 8，最小高 32；右侧可带计数。 */
    public static LinearLayout section(String title, String right) {
        LinearLayout r = row();
        r.setPadding(0, dp(32), 0, dp(8));
        r.setMinimumHeight(dp(32));
        r.addView(text(title, FS_META, TEXT_MUTED, true));
        r.addView(spacer());
        if (right != null) {
            r.addView(text(right, FS_META, TEXT_MUTED, false));
        }
        return r;
    }

    public static void tap(View v, View.OnClickListener l) {
        v.setOnClickListener(l);
        Motion.press(v);
    }

    /** 大行按压：0.985 + 1.5% tint（方向 B 交互口径）。 */
    public static void tapRow(View v, View.OnClickListener l) {
        v.setOnClickListener(l);
        Motion.pressLarge(v);
    }

    public interface OnPick {
        void onPick(int index);
    }

    // ---------------- 方向 B 组件（第 1 批） ----------------

    /** 顶层页大标题（28/600）。 */
    public static TextView pageTitle(String s) {
        TextView v = text(s, FS_TAB_TITLE, TEXT, true);
        v.setLineSpacing(dp(4), 1f);
        return v;
    }

    /** 二级页页头标题（22/600）。 */
    public static TextView subPageTitle(String s) {
        return text(s, FS_PAGE_TITLE, TEXT, true);
    }

    /** 页头/列表文字动作（13/600，热区最少 48 高）。 */
    public static TextView actionText(String label, boolean danger) {
        TextView v = text(label, FS_BODY, danger ? DANGER : ACCENT_TEXT, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(HIT));
        v.setMinWidth(dp(HIT));
        v.setPadding(dp(8), 0, dp(8), 0);
        return v;
    }

    /** 主按钮：高 48、实心 ACCENT_FILL、白字 13/600、圆角 10。 */
    public static TextView primary(String label) {
        TextView v = text(label, FS_BODY, 0xFFFFFFFF, true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(bg(ACCENT_FILL, 10));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        return v;
    }

    /** 垂直行容器：内容自适应，最小 minDp、最大 maxDp（超过按上限裁剪，用于「行高自适应 ≤96」）。 */
    public static LinearLayout colCapped(final int minDp, final int maxDp) {
        LinearLayout r = new LinearLayout(ctx) {
            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                super.onMeasure(wSpec, hSpec);
                int max = dp(maxDp);
                if (getMeasuredHeight() > max) {
                    setMeasuredDimension(getMeasuredWidth(), max);
                }
            }
        };
        r.setOrientation(LinearLayout.VERTICAL);
        r.setMinimumHeight(dp(minDp));
        return r;
    }

    /** 整行容器：无卡、minHeight 72、上下留白 14（左右由 body 的 20 负责）。 */
    public static LinearLayout rowBox() {
        LinearLayout r = row();
        // 固定高而不是只靠 minHeight：短页面 fillViewport 时 minHeight 会被压掉（批1 P1）
        r.setMinimumHeight(dp(ROW_H));
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_H)));
        r.setPadding(0, dp(14), 0, dp(14));
        return r;
    }

    /** 单行容器：minHeight 64（设置行/关联成员行）。 */
    public static LinearLayout rowBoxOne() {
        LinearLayout r = row();
        r.setMinimumHeight(dp(ROW_H_ONE));
        r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_H_ONE)));
        r.setPadding(0, dp(12), 0, dp(12));
        return r;
    }

    /** 两行列表行：标题 15/600 + 副行 13 TEXT_2 + 可选 meta 11；右侧 chev。 */
    public static LinearLayout listRow(String title, String sub, String meta, boolean chev) {
        LinearLayout r = rowBox();
        LinearLayout c = col();
        TextView t = text(title == null ? "" : title, FS_ROW, TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(sub, FS_BODY, TEXT_2, false);
            s.setMaxLines(1);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, dp(4), 0, 0);
            c.addView(s);
        }
        if (meta != null && !meta.isEmpty()) {
            TextView m = text(meta, FS_META, TEXT_MUTED, false);
            m.setPadding(0, dp(4), 0, 0);
            c.addView(m);
        }
        r.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (chev) {
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(15), dp(15));
            clp.leftMargin = dp(6);
            r.addView(icon("chev", 15, TEXT_MUTED), clp);  // 显式 15×15，别让它吃掉标题宽度
        }
        if (meta != null && !meta.isEmpty()) {
            // 三行（标题+副行+meta）超过 72 时按内容高走，只保底 72，避免裁字
            r.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            r.setMinimumHeight(dp(ROW_H));
        }
        return r;
    }

    /** 单行设置行：标题 15 + 右值 13 TEXT_MUTED + chev，高 64。 */
    public static LinearLayout settingRow(String title, String value, boolean chev) {
        LinearLayout r = rowBoxOne();
        r.addView(text(title == null ? "" : title, FS_ROW, TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView v = text(value, FS_BODY, TEXT_MUTED, false);
            v.setSingleLine(true);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            v.setPadding(dp(12), 0, 0, 0);
            r.addView(v);
        }
        if (chev) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(15), dp(15));  // 显式尺寸，避免拉伸吃掉标题
            lp.leftMargin = dp(6);
            r.addView(icon("chev", 15, TEXT_MUTED), lp);
        }
        return r;
    }

    /** 文字 tab：13/600，未选 TEXT_2、选中 TEXT，底部 2px ACCENT_FILL；整项热区 48。 */
    public static LinearLayout textTabs(String[] labels, int selected, final OnPick pick) {
        LinearLayout r = row();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean on = idx == selected;
            LinearLayout c = col();
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(0, dp(9), 0, dp(9));
            TextView t = text(labels[i], FS_BODY, on ? TEXT : TEXT_2, true);
            t.setGravity(Gravity.CENTER);
            c.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(20)));
            View line = new View(ctx);
            line.setBackgroundColor(on ? ACCENT_FILL : 0x00000000);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(28), Math.max(2, dp(2)));
            llp.topMargin = dp(8);
            c.addView(line, llp);
            if (pick != null) {
                c.setOnClickListener(v -> pick.onPick(idx));
            }
            r.addView(c, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return r;
    }

    /** 下划线搜索框：高 40，左 18 图标 + 占位 13 TEXT_MUTED，底边 1px LINE。 */
    public static EditText searchField(String hint) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setHintTextColor(TEXT_MUTED);
        e.setTextColor(TEXT);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, FS_BODY);
        e.setSingleLine(true);
        e.setBackground(null);
        e.setPadding(0, 0, 0, dp(10));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    /** 搜索框整行（图标 + 输入 + 底线），高 40。 */
    public static LinearLayout searchRow(String hint, EditText out) {
        LinearLayout wrap = row();
        wrap.setMinimumHeight(dp(40));
        wrap.addView(icon("search", 18, TEXT_MUTED));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(10);
        wrap.addView(out, lp);
        return wrap;
    }

    /** 底部 1px 线（分割线用；body 已有 20 内缩，这里可再指定额外缩进）。 */
    public static View dividerInset(int leftDp) {
        View v = new View(ctx);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.8f)));
        lp.leftMargin = dp(leftDp);
        v.setLayoutParams(lp);
        return v;
    }

    /** 空态：无卡；图标 24 + 标题 13/600 + 说明 11 + 可选文字动作。 */
    public static LinearLayout empty(String iconName, String title, String desc, String action, View.OnClickListener onAction) {
        LinearLayout c = col();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(0, dp(56), 0, dp(56));
        c.addView(icon(iconName == null ? "file" : iconName, 24, TEXT_MUTED));
        TextView t = text(title == null ? "" : title, FS_BODY, TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, 0);
        c.addView(t);
        if (desc != null && !desc.isEmpty()) {
            TextView d = text(desc, FS_META, TEXT_MUTED, false);
            d.setGravity(Gravity.CENTER);
            d.setPadding(0, dp(6), 0, 0);
            c.addView(d);
        }
        if (action != null && !action.isEmpty()) {
            TextView a = actionText(action, false);
            a.setPadding(dp(12), dp(8), dp(12), dp(8));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = dp(14);
            c.addView(a, alp);
            if (onAction != null) {
                tap(a, onAction);
            }
        }
        return c;
    }

    public static View avatar(Data.Member m, float sizeDp) {
        return initials(m.name, sizeDp);
    }

    private static final int ROLE_OWNER_BG = 0xFFFDEBDD;
    private static final int ROLE_SPOUSE_BG = 0xFFEDF2E6;
    private static final int ROLE_CHILD_BG = 0xFFFBF3E2;
    private static final int ROLE_ELDER_BG = 0xFFF3E8E8;
    private static final int ROLE_CHILD_FG = 0xFFB89968;
    private static final int ROLE_ELDER_FG = 0xFFC99996;

    public static int roleBg(String role) {
        switch (role) {
            case "户主":
                return ROLE_OWNER_BG;
            case "配偶":
                return ROLE_SPOUSE_BG;
            case "子女":
                return ROLE_CHILD_BG;
            case "长辈":
                return ROLE_ELDER_BG;
            default:
                return TINT_SAND;
        }
    }

    public static int roleFg(String role) {
        switch (role) {
            case "户主":
                return BRAND;
            case "配偶":
                return OK;
            case "子女":
                return ROLE_CHILD_FG;
            case "长辈":
                return ROLE_ELDER_FG;
            default:
                return INK2;
        }
    }
}
