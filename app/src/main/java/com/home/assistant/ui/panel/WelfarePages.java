package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.Data;
import com.home.assistant.data.Store;
import com.home.assistant.data.SyncTombstones;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Ui;

/** 公司福利：列表页 + 新增/编辑页。链接可复制/开浏览器，卡号密码可复制、密码默认掩码。 */
public final class WelfarePages {
    private WelfarePages() {
    }

    /** 链接补全/校验：无 scheme 补 https://；非法 scheme 或无 host 返回 null。 */
    static String normalizeLink(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        if (s.startsWith("http://") || s.startsWith("https://")) {
            // 直接校验 host
            return validHttp(s) ? s : null;
        }
        if (s.contains("://")) {
            // ftp:/javascript:/intent: 等一律非法
            return null;
        }
        // 无 :// 的 scheme 写法（javascript:、mailto:、tel: 等）也非法，别被补成 https://javascript:…
        if (s.matches("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")) {
            return null;
        }
        String full = "https://" + s;
        return validHttp(full) ? full : null;
    }

    private static boolean validHttp(String s) {
        try {
            Uri u = Uri.parse(s);
            String host = u.getHost();
            return host != null && !host.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private static void openBrowser(HomeActivity act, String link) {
        String full = normalizeLink(link);
        if (full == null || full.isEmpty()) {
            Overlay.toast(act, "链接格式不对，请检查");
            return;
        }
        try {
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(full)));
        } catch (ActivityNotFoundException e) {
            Overlay.toast(act, "没有能打开网页的浏览器");
        }
    }

    public static class WelfareList extends Page {
        public WelfareList(HomeActivity a) {
            super(a, "公司福利", null, null);
        }

        @Override
        protected void build() {
            LinearLayout head = Ui.row();
            head.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            TextView title = Ui.title("公司福利", 17f);
            title.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(title, Ui.weight(0, 1f));
            TextView add = Ui.headerAction("＋ 新增");
            Ui.tap(add, v -> {
                if (Data.WELFARE.size() >= 20) {
                    Overlay.toast(act, "最多 20 张福利卡");
                    return;
                }
                act.push(new WelfareEdit(act, null, this::reload));
            });
            head.addView(add);
            add(head, 0);

            if (!Data.WELFARE.isEmpty()) {
                TextView sub = Ui.text(Data.WELFARE.size() + " 张卡 · 点链接直接打开，卡号密码点一下复制", 11f, Ui.INK3, false);
                add(sub, 2);
            }

            if (Data.WELFARE.isEmpty()) {
                LinearLayout empty = Ui.card(Ui.CARD, 14, 14);
                TextView t = Ui.text("还没有福利卡", 12f, Ui.INK3, false);
                t.setGravity(Gravity.CENTER);
                empty.addView(t);
                TextView tip = Ui.text("点右上「新增」录入公司发的福利卡", 10.5f, Ui.INK3, false);
                tip.setGravity(Gravity.CENTER);
                tip.setPadding(0, Ui.dp(6), 0, 0);
                empty.addView(tip);
                add(empty, 8);
                return;
            }

            for (int i = 0; i < Data.WELFARE.size(); i++) {
                add(card(Data.WELFARE.get(i)), i == 0 ? 4 : 12);
            }

            TextView footer = Ui.text("福利卡信息只存在本机；导出备份会一起带走", 10.5f, Ui.INK3, false);
            footer.setGravity(Gravity.CENTER);
            add(footer, 16);
        }

        private View card(final Data.WelfareCard w) {
            LinearLayout card = Ui.card(Ui.CARD, 16, 16);
            LinearLayout top = Ui.row();
            top.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            top.addView(Ui.title(w.name, 15.5f), Ui.weight(0, 1f));
            top.addView(Ui.icon("chev", 15, Ui.INK3));
            Ui.tap(top, v -> act.push(new WelfareEdit(act, w, this::reload)));
            card.addView(top);

            if (w.link != null && !w.link.isEmpty()) {
                card.addView(Ui.divider());
                card.addView(row("使用链接", w.link, true, () -> openBrowser(act, w.link), "已复制链接"));
            }
            if (w.cardNo != null && !w.cardNo.isEmpty()) {
                card.addView(Ui.divider());
                card.addView(row("福利卡号", w.cardNo, false, null, "已复制卡号"));
            }
            if (w.password != null && !w.password.isEmpty()) {
                card.addView(Ui.divider());
                card.addView(passwordRow(w));
            }
            return card;
        }

        private View row(String label, String value, boolean link, Runnable onTap, String copyToast) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            TextView l = Ui.text(label, 10.5f, Ui.INK3, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(70), ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(l, llp);
            TextView v = Ui.text(value, link ? 12f : 13f, link ? Ui.BRAND : Ui.INK, false);
            v.setSingleLine(true);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(v, Ui.weight(0, 1f));
            TextView copy = Ui.smallPill("复制", 0xFFFBEFE9, Ui.BRAND);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(21));
            clp.leftMargin = Ui.dp(8);
            Ui.tap(copy, x -> Overlay.copy(act, value, copyToast));
            row.addView(copy, clp);
            if (link && onTap != null) {
                Ui.tap(v, x -> onTap.run());
            }
            return row;
        }

        private View passwordRow(final Data.WelfareCard w) {
            final LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            TextView l = Ui.text("福利密码", 10.5f, Ui.INK3, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(70), ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(l, llp);
            final TextView v = Ui.text("••••••••", 13f, Ui.INK, false);
            v.setSingleLine(true);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(v, Ui.weight(0, 1f));
            final TextView toggle = Ui.smallPill("显示", 0xFFFBEFE9, Ui.BRAND);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(21));
            tlp.leftMargin = Ui.dp(8);
            Ui.tap(toggle, x -> {
                boolean masked = "••••••••".equals(v.getText().toString());
                v.setText(masked ? w.password : "••••••••");
                toggle.setText(masked ? "隐藏" : "显示");
            });
            row.addView(toggle, tlp);
            TextView copy = Ui.smallPill("复制", 0xFFFBEFE9, Ui.BRAND);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(21));
            clp.leftMargin = Ui.dp(8);
            Ui.tap(copy, x -> Overlay.copy(act, w.password, "已复制密码"));
            row.addView(copy, clp);
            return row;
        }
    }

    public static class WelfareEdit extends Page {
        private final Data.WelfareCard editing;
        private final Runnable after;
        private EditText nameInput;
        private EditText linkInput;
        private EditText cardNoInput;
        private EditText passwordInput;

        public WelfareEdit(HomeActivity a, Data.WelfareCard editing, Runnable after) {
            super(a, editing == null ? "新增福利卡" : "编辑福利卡", "保存", null);
            this.editing = editing;
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(this::save);
            TextView hint = Ui.text("公司发的福利卡，卡号和密码只存在本机", 10.5f, Ui.INK3, false);
            add(hint, 2);

            LinearLayout card = Ui.card();
            card.addView(fieldRow("卡名称", editing == null ? "" : editing.name, "例如：京东 E 卡", nameInput = field()));
            card.addView(Ui.divider());
            card.addView(fieldRow("使用链接", editing == null ? "" : editing.link, "https://…", linkInput = field()));
            card.addView(Ui.divider());
            card.addView(fieldRow("福利卡号", editing == null ? "" : editing.cardNo, "卡号", cardNoInput = field()));
            card.addView(Ui.divider());
            card.addView(fieldRow("福利密码", editing == null ? "" : editing.password, "密码", passwordInput = field()));
            add(card, 4);

            TextView tip = Ui.text("链接不带 http 会自动补 https://；卡号、密码在列表页可一键复制", 10.5f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 8);

            if (editing != null) {
                TextView del = Ui.ghost("删除这张卡");
                del.setTextColor(Ui.DANGER);
                del.setGravity(Gravity.CENTER);
                Ui.tap(del, v -> {
                    Overlay.confirm(act, "删除「" + editing.name + "」？", "删掉后卡号与密码一起消失，无法恢复。", "删除", true, () -> {
                        Data.WELFARE.remove(editing);
                        SyncTombstones.mark(act, SyncTombstones.CAT_WELFARE, SyncTombstones.welfareClientId(editing), editing.cloudId);
                        Store.save(act);
                        if (after != null) {
                            after.run();
                        }
                        act.pop();
                        Overlay.toast(act, "已删除");
                    });
                });
                add(del, 16, Ui.dp(44));
            }
            nameInput.requestFocus();
        }

        private EditText field() {
            EditText e = new EditText(Ui.ctx());
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            e.setBackground(null);
            e.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            return e;
        }

        private View fieldRow(String label, String value, String hintText, EditText out) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(2), 0, Ui.dp(2));
            TextView l = Ui.text(label, 12.5f, Ui.INK2, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(Ui.dp(70), ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(l, llp);
            out.setText(value == null ? "" : value);
            out.setHint(hintText);
            out.setHintTextColor(Ui.INK3);
            out.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            if ("卡名称".equals(label)) {
                out.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
            }
            row.addView(out, Ui.weight(0, 1f));
            return row;
        }

        private void save() {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                Overlay.toast(act, "卡名称不能为空");
                return;
            }
            for (Data.WelfareCard w : Data.WELFARE) {
                if (w != editing && w.name.equals(name)) {
                    Overlay.toast(act, "已有同名福利卡，换一个");
                    return;
                }
            }
            String link = linkInput.getText().toString().trim();
            if (!link.isEmpty()) {
                if (normalizeLink(link) == null) {
                    Overlay.toast(act, "链接格式不对，请检查");
                    return;
                }
                link = normalizeLink(link);
            }
            String cardNo = cardNoInput.getText().toString().trim();
            String password = passwordInput.getText().toString();

            if (editing == null) {
                Data.WelfareCard w = new Data.WelfareCard(name, link, cardNo, password);
                w.updatedAtMs = Data.nextUpdatedAt(0);
                Data.WELFARE.add(w);
            } else {
                editing.name = name;
                editing.link = link;
                editing.cardNo = cardNo;
                editing.password = password;
                editing.updatedAtMs = Data.nextUpdatedAt(editing.updatedAtMs);
            }
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "福利卡已保存");
        }
    }
}
