package com.home.assistant.ui.panel;

import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.SyncEngine;
import com.home.assistant.data.SyncPrefs;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 同步设置页：服务器地址、登录、类别勾选、手动同步、上次同步时间。 */
public final class SyncPages {
    private SyncPages() {
    }

    private static final String[][] CAT_LABELS = {
            {"members", "成员"},
            {"notes", "备忘"},
            {"bills", "账单"},
            {"reminders", "提醒"},
            {"contracts", "合同"},
            {"certs", "证件"},
            {"welfare_cards", "福利卡"},
            {"property", "房产"},
            {"me", "昵称"},
            {"settings", "设置"},
    };

    public static class SyncSettings extends Page {
        private EditText serverInput;
        private EditText userInput;
        private EditText passInput;

        public SyncSettings(HomeActivity a) {
            super(a, "同步设置", null, null);
        }

        @Override
        protected void build() {
            add(Ui.section("服务器", null), 2);
            LinearLayout card = Ui.col();  // 方向 B：去卡
            card.addView(fieldRow("服务器地址", SyncPrefs.server(act), "http://192.168.1.10:8080", serverInput = input()));
            card.addView(Ui.divider());
            card.addView(fieldRow("账号", SyncPrefs.username(act), "admin", userInput = input()));
            card.addView(Ui.divider());
            passInput = input();
            passInput.setHint("密码");
            passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            card.addView(passRow());
            add(card, 4);

            boolean logged = !SyncPrefs.token(act).isEmpty();
            TextView loginBtn = Ui.pill(logged ? "退出登录" : "登录", true);
            loginBtn.setGravity(Gravity.CENTER);
            Ui.tap(loginBtn, v -> {
                if (logged) {
                    SyncEngine.logout(act);
                    reload();
                    Overlay.toast(act, "已退出登录");
                } else {
                    doLogin();
                }
            });
            add(loginBtn, 12, Ui.dp(Ui.HIT));

            TextView syncBtn = Ui.ghost("立即同步");
            syncBtn.setGravity(Gravity.CENTER);
            Ui.tap(syncBtn, v -> {
                if (!logged) {
                    Overlay.toast(act, "请先登录");
                    return;
                }
                syncBtn.setText("同步中…");
                syncBtn.setEnabled(false);
                SyncEngine.sync(act, (ok, msg) -> {
                    act.runOnUiThread(() -> {
                        syncBtn.setText("立即同步");
                        syncBtn.setEnabled(true);
                        Overlay.toast(act, msg);
                        reload();
                    });
                });
            });
            add(syncBtn, 8, Ui.dp(Ui.HIT));

            long last = SyncPrefs.lastSyncAt(act);
            TextView lastTxt = Ui.text(last == 0 ? "还没有同步过" : "上次同步 " + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(last)),
                    10.5f, Ui.INK3, false);
            lastTxt.setGravity(Gravity.CENTER);
            add(lastTxt, 6);

            add(Ui.section("参与同步的类别", null), 16);
            LinearLayout cats = Ui.col();  // 方向 B：类别区去卡
            for (int i = 0; i < CAT_LABELS.length; i++) {
                final String key = CAT_LABELS[i][0];
                final String label = CAT_LABELS[i][1];
                LinearLayout row = Ui.row();
                row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
                row.addView(Ui.text(label, 13f, Ui.INK, false), Ui.weight(0, 1f));
                Toggle t = new Toggle(Ui.ctx(), SyncPrefs.enabled(act, key));
                t.setOnChange(on -> {
                    SyncPrefs.setEnabled(act, key, on);
                });
                row.addView(t);
                cats.addView(row);
                if (i < CAT_LABELS.length - 1) {
                    cats.addView(Ui.divider());
                }
            }
            add(cats, 4);

            TextView tip = Ui.text("数据同步到自建的云端服务（NAS），本机仍保留完整数据。", 10.5f, Ui.INK3, false);
            tip.setGravity(Gravity.CENTER);
            add(tip, 16);
        }

        private EditText input() {
            EditText e = new EditText(Ui.ctx());
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            e.setBackground(null);
            e.setSingleLine(true);
            e.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            e.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            return e;
        }

        private View fieldRow(String label, String value, String hint, EditText out) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(2), 0, Ui.dp(2));
            TextView l = Ui.text(label, 12.5f, Ui.INK2, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(80), ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(l, llp);
            out.setText(value == null ? "" : value);
            out.setHint(hint);
            out.setHintTextColor(Ui.INK3);
            row.addView(out, Ui.weight(0, 1f));
            return row;
        }

        private View passRow() {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(2), 0, Ui.dp(2));
            TextView l = Ui.text("密码", 12.5f, Ui.INK2, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(80), ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(l, llp);
            passInput.setHint("密码");
            passInput.setHintTextColor(Ui.INK3);
            row.addView(passInput, Ui.weight(0, 1f));
            return row;
        }

        private void doLogin() {
            String server = serverInput.getText().toString().trim();
            String user = userInput.getText().toString().trim();
            String pass = passInput.getText().toString();
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Overlay.toast(act, "请填服务器地址、账号和密码");
                return;
            }
            if (!server.startsWith("http://") && !server.startsWith("https://")) {
                server = "http://" + server;
                serverInput.setText(server);
            }
            final String s = server;
            SyncEngine.login(act, s, user, pass, (ok, msg) -> {
                act.runOnUiThread(() -> {
                    Overlay.toast(act, msg);
                    if (ok) {
                        reload();
                    }
                });
            });
        }
    }
}
