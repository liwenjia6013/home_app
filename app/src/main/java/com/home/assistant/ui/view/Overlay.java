package com.home.assistant.ui.view;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class Overlay {
    public interface Pick {
        void onPick(int index);
    }

    private Overlay() {
    }

    private static FrameLayout root(Activity a) {
        return a.findViewById(android.R.id.content);
    }

    public static boolean dismissTop(Activity a) {
        FrameLayout root = root(a);
        if (root == null) {
            return false;
        }
        for (int i = root.getChildCount() - 1; i >= 0; i--) {
            View v = root.getChildAt(i);
            if ("overlay".equals(v.getTag())) {
                close(v);
                return true;
            }
        }
        return false;
    }

    public static void toast(Activity a, String msg) {
        toast(a, msg, Ui.dp(104));
    }

    /** 指定 toast 底距（像素）：编辑页有吸底 CTA 时按「CTA 顶 + 20」传，别压按钮。 */
    public static void toast(Activity a, String msg, int bottomMarginPx) {
        final FrameLayout root = root(a);
        if (root == null) {
            return;
        }
        final TextView t = Ui.text(msg, 12f, 0xFFF8F3EC, false);
        t.setBackground(Ui.bg(Ui.INK, 20));
        t.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(10));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = bottomMarginPx;
        root.addView(t, lp);
        t.setAlpha(0f);
        t.setTranslationY(Ui.dp(10));
        t.animate().alpha(1f).translationY(0f).setDuration(160).setInterpolator(Motion.EASE).start();
        t.postDelayed(() -> {
            t.animate().alpha(0f).setDuration(200).withEndAction(() -> {
                root.removeView(t);
            }).start();
        }, 2400L);
    }

    public static void confirm(Activity a, String title, String sub, String okLabel, boolean danger, final Runnable onOk) {
        final FrameLayout root = root(a);
        if (root == null) {
            return;
        }
        final FrameLayout layer = new FrameLayout(a);
        layer.setTag("overlay");
        layer.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final View scrim = new View(a);
        scrim.setBackgroundColor(Ui.SCRIM);
        layer.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = Ui.card(Ui.CARD, 24, 22);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        clp.leftMargin = Ui.dp(24);
        clp.rightMargin = Ui.dp(24);
        layer.addView(card, clp);

        card.addView(Ui.text(title, Ui.FS_HERO, Ui.TEXT, true));
        TextView s = Ui.body(sub);
        s.setPadding(0, Ui.dp(10), 0, Ui.dp(20));
        card.addView(s);

        LinearLayout actions = Ui.row();
        TextView cancel = Ui.ghost("取消");
        cancel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ok1 = new LinearLayout.LayoutParams(0, Ui.dp(Ui.HIT), 1f);
        ok1.rightMargin = Ui.dp(10);
        actions.addView(cancel, ok1);
        final TextView ok = Ui.pill(okLabel, true);
        if (danger) {
            ok.setBackground(Ui.bg(Ui.DANGER, 12));
        }
        LinearLayout.LayoutParams ok2 = new LinearLayout.LayoutParams(0, Ui.dp(Ui.HIT), 1f);
        actions.addView(ok, ok2);
        card.addView(actions);

        root.addView(layer);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(180).start();
        Motion.popIn(card);

        scrim.setOnClickListener(v -> {
            close(layer);
        });
        cancel.setOnClickListener(v -> {
            close(layer);
        });
        ok.setOnClickListener(v -> {
            close(layer);
            if (onOk != null) {
                onOk.run();
            }
        });
    }

    public static void close(final View layer) {
        View card = null;
        if (layer instanceof ViewGroup && ((ViewGroup) layer).getChildCount() > 1) {
            card = ((ViewGroup) layer).getChildAt(1);
        }
        if (card != null) {
            card.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(200).setInterpolator(Motion.EASE).start();
        }
        layer.animate().alpha(0f).setDuration(200).withEndAction(() -> {
            if (layer.getParent() instanceof ViewGroup) {
                ((ViewGroup) layer.getParent()).removeView(layer);
            }
        }).start();
    }

    public static void sheet(Activity a, String title, String[] labels, String[] icons, final Pick pick) {
        sheet(a, title, labels, icons, -1, pick);
    }

    /** dangerFrom >= 0 时，该下标及之后的标签用 DANGER 色（把「删除」放最后）。 */
    public static void sheet(Activity a, String title, String[] labels, String[] icons, int dangerFrom, final Pick pick) {
        final FrameLayout root = root(a);
        if (root == null) {
            return;
        }
        final FrameLayout layer = new FrameLayout(a);
        layer.setTag("overlay");
        layer.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final View scrim = new View(a);
        scrim.setBackgroundColor(Ui.SCRIM);
        scrim.setAlpha(0f);
        layer.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout card = Ui.col();
        card.setBackground(Ui.topRounded(Ui.CARD, 24));
        card.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(20), Ui.dp(24));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        layer.addView(card, clp);

        View handle = new View(a);
        handle.setBackground(Ui.bg(0xFFE5DCC9, 2));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Ui.dp(36), Ui.dp(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.topMargin = Ui.dp(2);
        card.addView(handle, hlp);

        TextView t = Ui.text(title, 12f, Ui.INK3, false);
        t.setPadding(0, Ui.dp(14), 0, Ui.dp(6));
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        card.addView(t);

        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            LinearLayout r = Ui.row();
            r.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            // icons 可以整个不传（新增账单的缴费方式就是这么用的）：不传就不画图标块，别直接下标取
            String glyph = icons == null || i >= icons.length ? null : icons[i];
            if (glyph != null && !glyph.isEmpty()) {
                r.addView(Ui.iconTile(glyph, 36, Ui.TINT_WARM, Ui.BRAND));
            }
            TextView lab = Ui.text(labels[i], 14f, Ui.INK, false);
            if (i >= dangerFrom && dangerFrom >= 0) {
                lab.setTextColor(Ui.DANGER);
            }
            lab.setPadding(glyph == null || glyph.isEmpty() ? 0 : Ui.dp(14), 0, 0, 0);
            r.addView(lab, Ui.weight(0, 1f));
            r.addView(Ui.icon("chev", 15, Ui.INK3));
            r.setOnClickListener(v -> {
                close(layer);
                if (pick != null) {
                    pick.onPick(idx);
                }
            });
            card.addView(r);
        }

        root.addView(layer);
        scrim.animate().alpha(1f).setDuration(200).start();
        card.setTranslationY(Ui.dp(400));
        card.animate().translationY(0f).setDuration(300).setInterpolator(Motion.EASE).start();
        scrim.setOnClickListener(v -> {
            close(layer);
        });
    }

    public static void copy(Context c, String text, String toast) {
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("family", text));
        }
        Overlay.toast((android.app.Activity) c, toast);
    }
}
