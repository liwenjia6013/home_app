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
            LinearLayout card = Ui.card();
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
            add(loginBtn, 12, Ui.dp(44));

            TextView syncBtn = Ui.ghost("立即同步");
            syncBtn.setGravity(Gravity.CENTER);
            Ui.tap(syncBtn, v -> {
                if (!logged) {
                    Overlay.toast(act, "请先登录");
                    return;
                }
                if (com.home.assistant.data.FriendSyncManager.active()) {
                    Overlay.toast(act, "好友同步进行中，先等它结束");
                    return;
                }
                syncBtn.setText("同步中…");
                syncBtn.setEnabled(false);
                com.home.assistant.data.AutoSync.markManualBusy();
                SyncEngine.sync(act, (ok, msg) -> {
                    act.runOnUiThread(() -> {
                        com.home.assistant.data.AutoSync.markManualDone();
                        if (ok) {
                            com.home.assistant.data.AutoSync.clearState(act);  // 手动成功后清掉自动同步的失败提示
                        }
                        syncBtn.setText("立即同步");
                        syncBtn.setEnabled(true);
                        Overlay.toast(act, msg);
                        reload();
                    });
                });
            });
            add(syncBtn, 8, Ui.dp(44));

            long last = SyncPrefs.lastSyncAt(act);
            TextView lastTxt = Ui.text(last == 0 ? "还没有同步过" : "上次同步 " + new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(last)),
                    10.5f, Ui.INK3, false);
            lastTxt.setGravity(Gravity.CENTER);
            add(lastTxt, 6);

            // 云端 push 部分失败：必须让用户看见，并能看每条类别/身份/原因
            int errCount = SyncPrefs.pushErrorCount(act);
            if (errCount > 0) {
                TextView errLine = Ui.text("上次同步部分失败 " + errCount + " 条 · 查看详情", 11f, Ui.DANGER, false);
                errLine.setGravity(Gravity.CENTER);
                Ui.tap(errLine, v -> showPushErrors());
                add(errLine, 6);
            }
            // 连续失败的记录已暂停推送：给一个能恢复重试的出口
            com.home.assistant.data.sync.SyncQuarantine quarantine =
                    com.home.assistant.data.sync.SyncQuarantine.parse(SyncPrefs.quarantine(act));
            if (quarantine.size() > 0) {
                TextView qLine = Ui.text(quarantine.size() + " 条记录连续失败，已暂停推送 · 点此恢复重试",
                        11f, Ui.INK3, false);
                qLine.setGravity(Gravity.CENTER);
                Ui.tap(qLine, v -> restoreQuarantine(quarantine.size()));
                add(qLine, 6);
            }

            // 自动同步：总开关（默认关）+ 仅 Wi-Fi 子开关（默认开）+ 行内状态
            add(Ui.section("自动同步", null), 16);
            LinearLayout auto = Ui.col();
            auto.addView(autoRow("自动同步", SyncPrefs.autoSync(act), on -> {
                SyncPrefs.setAutoSync(act, on);
                reload();
            }));
            if (SyncPrefs.autoSync(act)) {
                auto.addView(Ui.divider());
                auto.addView(autoRow("仅 Wi-Fi 下自动同步", SyncPrefs.wifiOnly(act), on -> {
                    SyncPrefs.setWifiOnly(act, on);
                    reload();
                }));
            }
            String autoState = com.home.assistant.data.AutoSync.state(act);
            if (!autoState.isEmpty()) {
                TextView st = Ui.text(autoState, 11f, Ui.DANGER, false);
                st.setPadding(0, Ui.dp(8), 0, 0);
                auto.addView(st);
            }
            add(auto, 0);

            add(Ui.section("参与同步的类别", null), 16);
            LinearLayout cats = Ui.card();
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

            // 与好友同步（P1，不带文件）：入口放在同步设置底部，与云端同步并列
            add(Ui.section("与好友同步", null), 16);
            LinearLayout friend = Ui.card();
            LinearLayout frow = Ui.row();
            frow.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            frow.addView(Ui.iconTile("people", 34, Ui.TINT_SAGE, Ui.BRAND));
            LinearLayout fcol = Ui.col();
            fcol.addView(Ui.text("与好友同步", 14f, Ui.INK, false));
            TextView fsub = Ui.text("两台手机靠近，不经过云端", 10.5f, Ui.INK3, false);
            fsub.setPadding(0, Ui.dp(3), 0, 0);
            fcol.addView(fsub);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            flp.leftMargin = Ui.dp(12);
            frow.addView(fcol, flp);
            frow.addView(Ui.icon("chev", 14, Ui.INK3));
            friend.addView(frow);
            Ui.tap(friend, v -> act.push(new FriendSyncPage(act)));
            add(friend, 6);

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

        /** 一行「标题 + 开关」，整行可点。 */
        /** 一行「标题 + 状态文字 + 开关」：状态文字与 Toggle 同步（关闭/开启），整行可点。 */
        private LinearLayout autoRow(String title, boolean on, final Toggle.OnChange change) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.setMinimumHeight(Ui.dp(60));
            LinearLayout col = Ui.col();
            col.addView(Ui.text(title, 14f, Ui.INK, false));
            TextView st = Ui.text(on ? "开启" : "关闭", 11f, Ui.INK3, false);  // 一眼可见当前状态
            st.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(st);
            row.addView(col, Ui.weight(0, 1f));
            Toggle t = new Toggle(Ui.ctx(), on);
            t.setOnChange(change);
            row.addView(t);
            row.setOnClickListener(v -> t.performClick());
            return row;
        }

        /** 上次 push 失败详情：类别 · 身份 · 原因，最多 10 条。 */
        private void showPushErrors() {
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            try {
                org.json.JSONObject root = new org.json.JSONObject(SyncPrefs.pushErrors(act));
                org.json.JSONArray errors = root.optJSONArray("errors");
                for (int i = 0; errors != null && i < errors.length(); i++) {
                    org.json.JSONObject e = errors.optJSONObject(i);
                    if (e == null) {
                        continue;
                    }
                    if (shown >= 10) {
                        sb.append("\n… 还有 ").append(errors.length() - 10).append(" 条");
                        break;
                    }
                    String id = e.optString("clientId", "");
                    if (id.isEmpty()) {
                        id = e.optString("cloudId", "");
                    }
                    String reason = e.optString("reason", "未知原因");
                    if (shown > 0) {
                        sb.append('\n');
                    }
                    sb.append("· ").append(e.optString("category", "未知类别"))
                            .append(id.isEmpty() ? "" : " · " + id)
                            .append(" · ").append(reason);
                    shown++;
                }
            } catch (Exception ignore) {
            }
            if (sb.length() == 0) {
                sb.append("没有可展示的失败详情");
            }
            Overlay.confirm(act, "上次同步失败详情", sb.toString(), "知道了", false, () -> {
            });
        }

        /** 清空退避表：下轮重新尝试这些连续失败的记录。 */
        private void restoreQuarantine(int count) {
            Overlay.confirm(act, "恢复重推？",
                    "会把 " + count + " 条连续失败的记录放回同步队列，下次同步重新尝试。",
                    "恢复", false, () -> {
                        SyncPrefs.setQuarantine(act, "");
                        reload();
                        Overlay.toast(act, "已恢复，下次同步会重试这些记录");
                    });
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
