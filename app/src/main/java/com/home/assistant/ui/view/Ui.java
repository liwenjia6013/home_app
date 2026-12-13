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

    public static final int INK = 0xFF2A1F14;
    public static final int INK2 = 0xFF6B5B47;
    public static final int INK3 = 0xFFA89880;
    public static final int BRAND = 0xFFE07856;
    public static final int DANGER = 0xFFB4553B;
    public static final int OK = 0xFF8CA07C;
    public static final int LINE = 0xFFEFE6D9;
    public static final int PAGE = 0xFFF8F3EC;
    public static final int CARD = 0xFFFFFFFF;
    public static final int CHIP = 0xFFF5EDE2;
    public static final int TINT_WARM = 0xFFFBEBE4;
    public static final int TINT_SAND = 0xFFF5EDE2;
    public static final int TINT_SAGE = 0xFFEBF0E6;
    public static final int TINT_CLAY = 0xFFF7E9E2;
    public static final int SCRIM = 0x732A1F14;

    public static GradientDrawable bg(int color, float radiusDp) {
        // 不再跨 View 共享同一个 Drawable：Drawable 只能挂一个 Callback（View），
        // 共享时某一次 setVisible(false)/setBounds 会把其它卡片的白底一起抹掉——
        // 实测「息屏再亮屏后卡片失去白底、内容裸浮」就是它：每次新建，互不影响。
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    /**
     * 多选勾选圈（22dp）：选中 = 品牌色实心 + 白色 ✓；未选中 = 透明底 + LINE 描边。
     * 备注 / 成员 / 合同 / 证件 / 关联成员多选共用这一套，避免三处硬编码不一致。
     */
    public static TextView checkCircle(boolean checked) {
        TextView v = text(checked ? "✓" : "", 12f, 0xFFFFFFFF, true);
        v.setGravity(android.view.Gravity.CENTER);
        v.setBackground(checked ? bg(BRAND, 11) : strokeBg(0x00000000, 11, LINE, 1.5f));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
        return v;
    }

    /** 多选底部浮条（统一白卡 r16/56 高/350 宽，四要素：取消 · 已选 N 项 · 全选 · 删除）。 */
    public static LinearLayout multiSelectBar(int selected, boolean all,
                                              Runnable onCancel, Runnable onToggleAll, Runnable onDelete) {
        LinearLayout bar = row();
        bar.setPadding(dp(14), 0, dp(14), 0);
        bar.setBackground(bg(CARD, 16));
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setLayoutParams(new LinearLayout.LayoutParams(dp(350), dp(56)));
        TextView cancel = text("取消", 12f, BRAND, true);
        tap(cancel, v -> onCancel.run());
        bar.addView(cancel);
        bar.addView(new View(ctx), new LinearLayout.LayoutParams(dp(26), 1));
        bar.addView(text("已选 " + selected + " 项", 12f, INK, false), weight(0, 1f));
        TextView allBtn = text(all ? "全不选" : "全选", 12f, BRAND, true);
        tap(allBtn, v -> onToggleAll.run());
        bar.addView(allBtn);
        TextView delBtn = text("删除", 12f, selected == 0 ? INK3 : DANGER, true);
        delBtn.setEnabled(selected > 0);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.leftMargin = dp(16);
        tap(delBtn, v -> {
            if (selected > 0) {
                onDelete.run();
            }
        });
        bar.addView(delBtn, dlp);
        return bar;
    }

    /** 勾选圈状态回写（复用同一控件时用，避免重建）。 */
    public static void setCheckCircle(TextView v, boolean checked) {
        if (v == null) {
            return;
        }
        v.setText(checked ? "✓" : "");
        v.setBackground(checked ? bg(BRAND, 11) : strokeBg(0x00000000, 11, LINE, 1.5f));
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

    /** 正文（可长按选字/复制）：只给需要复制的只读正文用，编辑区不要用。 */
    public static TextView bodySelectable(CharSequence s) {
        TextView v = body(s);
        v.setTextIsSelectable(true);   // 交还系统选字/复制；容器点击与长按仍照常工作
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
    /** 列表行网格（小设「列表行对齐规范 v1」）：首列固定宽 48 + 间距 12 → 标题起点 x=72；右元素右边距 12；空态左对齐 x=32。 */
    public static final float LIST_COL1_W = 48f;
    public static final float LIST_COL_GAP = 12f;
    public static final float LIST_RIGHT_PAD = 12f;
    public static final float LIST_EMPTY_X = 32f;
    /** 勾选圈相对 chev 的「可见边缘」补偿：chev 是斜线居中在 14dp view 里（右缘内缩约 4dp），圈是 22dp 实体描边 flush，按可见右缘对齐给圈加 5dp 右缩。 */
    public static final float LIST_CHECK_VISUAL_INSET = 4f;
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

    public static TextView headerAction(String label) {
        TextView v = text(label, 12.5f, 0xFFFFFFFF, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(14), dp(8), dp(14), dp(8));
        v.setBackground(bg(INK, 14));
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

    public static LinearLayout section(String title, String right) {
        LinearLayout r = row();
        r.setPadding(0, dp(18), 0, dp(8));
        r.addView(text(title, 13f, INK2, true));
        r.addView(spacer());
        if (right != null) {
            r.addView(text(right, 11f, INK3, false));
        }
        return r;
    }

    public static void tap(View v, View.OnClickListener l) {
        v.setOnClickListener(l);
        Motion.press(v);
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
