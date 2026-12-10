package com.home.assistant.ui.panel;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.AppLock;
import com.home.assistant.data.Store;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Ui;

/**
 * 6 位密码锁屏与设置/修改密码页。
 * pinLock 是全屏覆盖层（盖在 HomeActivity 内容上），SetPin 是普通二级页。
 */
public final class LockPages {
    public interface Callback {
        void onUnlock();
        void onQuit();
        void onForgot();
    }

    private LockPages() {
    }

    /** 6 位锁屏覆盖层：App 名 + 圆点 + 数字键盘 + 忘记密码。 */
    public static FrameLayout pinLock(final HomeActivity act, final Callback cb) {
        final FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(Ui.PAGE);

        LinearLayout col = Ui.col();
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(24), Ui.dp(60), Ui.dp(24), Ui.dp(24));

        TextView name = Ui.text("家庭小管家", Ui.FS_HERO, Ui.TEXT, true);
        name.setGravity(Gravity.CENTER);
        col.addView(name);

        TextView hint = Ui.text("输入 6 位密码", 11f, Ui.INK3, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, Ui.dp(8), 0, 0);
        col.addView(hint);

        // 圆点
        final TextView[] dots = new TextView[6];
        LinearLayout dotRow = Ui.row();
        dotRow.setGravity(Gravity.CENTER);
        dotRow.setPadding(0, Ui.dp(20), 0, 0);
        for (int i = 0; i < 6; i++) {
            final TextView d = Ui.text("○", 22f, Ui.INK3, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30));
            if (i > 0) {
                dlp.leftMargin = Ui.dp(10);
            }
            dotRow.addView(d, dlp);
            dots[i] = d;
        }
        col.addView(dotRow);

        final TextView err = Ui.text("", 11f, Ui.DANGER, false);
        err.setGravity(Gravity.CENTER);
        err.setPadding(0, Ui.dp(12), 0, 0);
        col.addView(err);

        final TextView forgot = Ui.text("忘记密码？", 12f, Ui.BRAND, true);
        forgot.setGravity(Gravity.CENTER);
        forgot.setPadding(0, Ui.dp(20), 0, 0);
        Ui.tap(forgot, v -> cb.onForgot());
        col.addView(forgot);

        col.addView(Ui.spacer(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 数字键盘
        final StringBuilder entered = new StringBuilder();
        final Runnable render = () -> {
            for (int i = 0; i < 6; i++) {
                dots[i].setText(i < entered.length() ? "●" : "○");
                dots[i].setTextColor(i < entered.length() ? Ui.INK : Ui.INK3);
            }
        };

        final Runnable submit = () -> {
            if (entered.length() != 6) {
                return;
            }
            // 锁定期内不允许提交解锁：5 次失败后 30 秒里输对也不放行
            if (AppLock.remainingAttempts(act) <= 0) {
                return;
            }
            if (AppLock.verify(act, entered.toString())) {
                AppLock.resetFail(act);
                cb.onUnlock();
            } else {
                AppLock.recordFail(act);
                entered.setLength(0);
                render.run();
                int left = AppLock.remainingAttempts(act);
                if (left <= 0) {
                    err.setText("尝试次数过多，请 30 秒后再试");
                } else {
                    err.setText("密码错误，还可尝试 " + left + " 次");
                }
            }
        };

        LinearLayout pad = Ui.col();
        int[] keys = {1, 2, 3, 4, 5, 6, 7, 8, 9, -1, 0, -2};
        for (int r = 0; r < 4; r++) {
            LinearLayout line = Ui.row();
            line.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final int k = keys[r * 3 + c];
                TextView b;
                if (k == -2) {
                    b = Ui.text("删除", 13f, Ui.INK, true);
                } else if (k == -1) {
                    b = Ui.text("", 16f, Ui.INK, true);
                } else {
                    b = Ui.text(String.valueOf(k), 20f, Ui.INK, true);
                }
                b.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, Ui.dp(56), 1f);
                if (c > 0) {
                    blp.leftMargin = Ui.dp(6);
                }
                line.addView(b, blp);
                if (k >= 0) {
                    final int digit = k;
                    Ui.tap(b, v -> {
                        if (entered.length() >= 6) {
                            return;
                        }
                        entered.append(digit);
                        render.run();
                        if (entered.length() == 6) {
                            submit.run();
                        }
                    });
                } else if (k == -2) {
                    Ui.tap(b, v -> {
                        if (entered.length() > 0) {
                            entered.deleteCharAt(entered.length() - 1);
                            render.run();
                        }
                    });
                }
            }
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r > 0) {
                llp.topMargin = Ui.dp(10);
            }
            pad.addView(line, llp);
        }
        col.addView(pad);

        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    /** 设置 6 位密码页（两次输入）。 */
    public static class SetPin extends Page {
        private final Runnable after;
        private EditText first;
        private EditText second;

        public SetPin(HomeActivity a, Runnable after) {
            super(a, "设置 6 位密码", "保存", null);
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(this::save);
            LinearLayout card = Ui.card();
            TextView l1 = Ui.text("输入密码", 10.5f, Ui.INK3, false);
            card.addView(l1);
            first = pinField();
            card.addView(first);
            card.addView(Ui.divider());
            TextView l2 = Ui.text("再次输入", 10.5f, Ui.INK3, false);
            l2.setPadding(0, Ui.dp(8), 0, 0);
            card.addView(l2);
            second = pinField();
            card.addView(second);
            add(card, 4);

            TextView hint = Ui.text("6 位数字，只存在本机；忘记可用手机锁屏重置", 10.5f, Ui.INK3, false);
            hint.setLineSpacing(Ui.dp(3), 1f);
            add(hint, 8);
            first.requestFocus();
        }

        private EditText pinField() {
            EditText e = new EditText(Ui.ctx());
            e.setTextColor(Ui.INK);
            e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Ui.FS_HERO);
            e.setBackground(null);
            e.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            e.setSingleLine(true);
            e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
            return e;
        }

        private void save() {
            String a = first.getText().toString();
            String b = second.getText().toString();
            if (a.length() != 6) {
                Overlay.toast(act, "请输入 6 位数字");
                return;
            }
            if (!a.equals(b)) {
                Overlay.toast(act, "两次输入不一致");
                return;
            }
            AppLock.setPin(act, a);
            AppLock.setMode(act, AppLock.MODE_PIN);
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "6 位密码已设置");
        }
    }
}
