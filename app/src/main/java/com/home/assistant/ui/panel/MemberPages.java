package com.home.assistant.ui.panel;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.Data;
import com.home.assistant.data.Lunar;
import com.home.assistant.data.Store;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Ui;

import java.util.ArrayList;
import java.util.List;

public final class MemberPages {
    private MemberPages() {
    }

    public static class Members extends Page {
        private LinearLayout grid;
        private TextView addBtn;
        private boolean jiggling;
        private final List<View> cards = new ArrayList<>();
        private final List<ObjectAnimator> wiggle = new ArrayList<>();

        public Members(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();
            LinearLayout head = Ui.row();
            LinearLayout left = Ui.col();
            left.addView(Ui.title("家庭成员", 24f));
            TextView sub = Ui.text(Data.MEMBERS.size() + " 位成员", 13f, Ui.INK2, false);
            sub.setPadding(0, Ui.dp(5), 0, 0);
            left.addView(sub);
            head.addView(left, Ui.weight(0, 1f));
            TextView add = Ui.pill("添加", true);
            addBtn = add;
            Ui.tap(add, v -> {
                if (jiggling) {
                    toggleWiggle();
                    return;
                }

                act.pushUp(new MemberEdit(act, null, () -> {
                    reload();
                }));
            });
            head.addView(add);
            add(head, 16);

            grid = Ui.col();
            add(grid, 20);
            renderGrid();

            LinearLayout privacy = Ui.card(0xFFF2EBDF, 12f, 0);
            privacy.setPadding(Ui.dp(10), Ui.dp(11), Ui.dp(12), Ui.dp(11));
            privacy.addView(Ui.text("成员资料仅家人可见", 12f, Ui.INK2, false));
            TextView note = Ui.text("证件、医保等敏感信息只存在这台设备，App 不联网", 11f, Ui.INK3, false);
            note.setPadding(0, Ui.dp(3), 0, 0);
            privacy.addView(note);
            add(privacy, 13);
        }

        private void renderGrid() {
            stopWiggle();
            grid.removeAllViews();
            cards.clear();
            List<Data.Member> list = Data.MEMBERS;
            if (list.isEmpty()) {
                LinearLayout empty = Ui.card();
                empty.addView(Ui.text("还没有添加家庭成员", 13f, Ui.INK, true));
                TextView tip = Ui.text("点右上角「添加」把家人加进来，生日会自动生成提醒。", 11f, Ui.INK3, false);
                tip.setPadding(0, Ui.dp(5), 0, 0);
                empty.addView(tip);
                grid.addView(empty);
                return;
            }
            for (int i = 0; i < list.size(); i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(70));
                if (i > 0) {
                    lp.topMargin = Ui.dp(13);
                }
                grid.addView(memberRow(list.get(i)), lp);
            }
        }

        private View memberRow(final Data.Member m) {
            final FrameLayout wrap = new FrameLayout(Ui.ctx());
            final LinearLayout c = Ui.card(Ui.CARD, 16f, 0);
            LinearLayout inner = Ui.row();
            inner.setPadding(Ui.dp(11), 0, Ui.dp(15), 0);
            c.addView(inner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(70)));
            inner.addView(Ui.avatar(m, 48));

            LinearLayout col = Ui.col();
            LinearLayout line = Ui.row();
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(Ui.text(m.name, 15f, Ui.INK, true));
            TextView chip = Ui.smallPill(m.role, Ui.roleBg(m.role), Ui.roleFg(m.role));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(19));
            clp.leftMargin = Ui.dp(7);
            line.addView(chip, clp);
            line.addView(Ui.spacer());
            col.addView(line);

            TextView sub = Ui.text(m.sub(), 11f, Ui.INK2, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, Ui.dp(2), 0, 0);
            col.addView(sub);

            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            colLp.leftMargin = Ui.dp(11);
            inner.addView(col, colLp);

            FrameLayout chev = new FrameLayout(Ui.ctx());
            chev.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(14), Ui.dp(14)));
            chev.addView(Ui.icon("chev", 14, Ui.INK3), new FrameLayout.LayoutParams(Ui.dp(14), Ui.dp(14)));
            inner.addView(chev);

            FrameLayout del = new FrameLayout(Ui.ctx());
            del.setBackground(Ui.bg(Ui.DANGER, 11));
            del.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            del.addView(Ui.icon("x", 10, 0xFFFFFFFF), new FrameLayout.LayoutParams(Ui.dp(10), Ui.dp(10), Gravity.CENTER));
            del.setVisibility(View.GONE);
            del.setOnClickListener(v -> {
                confirmRemove(m);
            });
            inner.addView(del);

            wrap.addView(c, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(70)));
            cards.add(c);
            c.setTag(new View[]{chev, del});

            Ui.tap(c, v -> {
                if (jiggling) {
                    return;
                }
                act.push(new MemberDetail(act, m));
            });
            c.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                toggleWiggle();
                return true;
            });
            return wrap;
        }

        private void toggleWiggle() {
            jiggling = !jiggling;

            if (addBtn != null) {
                addBtn.setText(jiggling ? "完成" : "添加");
            }
            for (View c : cards) {
                View[] parts = (View[]) c.getTag();
                if (parts != null) {
                    parts[0].setVisibility(jiggling ? View.GONE : View.VISIBLE);
                    parts[1].setVisibility(jiggling ? View.VISIBLE : View.GONE);
                }
                c.animate().rotation(0f).setDuration(120).start();
            }
            stopWiggle();
            if (jiggling) {
                for (View c : cards) {
                    ObjectAnimator a = ObjectAnimator.ofFloat(c, "rotation", -2f, 2f);
                    a.setDuration(160);
                    a.setRepeatMode(ValueAnimator.REVERSE);
                    a.setRepeatCount(ValueAnimator.INFINITE);
                    a.start();
                    wiggle.add(a);
                }
                Overlay.toast(act, "编辑模式：点 × 移出成员");
            }
        }

        private void stopWiggle() {
            for (ObjectAnimator a : wiggle) {
                a.cancel();
            }
            wiggle.clear();
        }

        private void confirmRemove(final Data.Member m) {
            Overlay.confirm(act, "移出家庭？", "移出后" + m.name + "将无法查看家庭档案，其创建的笔记与提醒会保留。之后可重新邀请。", "移出家庭", true, () -> {
                Data.MEMBERS.remove(m);
                Data.dropBirthday(m.name);
                Data.log(Data.ME.name, "移出成员「" + m.name + "」");
                Store.save(act);
                jiggling = false;
                renderGrid();
                Overlay.toast(act, m.name + " 已移出家庭");
            });
        }

        @Override
        protected void onDetachedFromWindow() {
            stopWiggle();
            super.onDetachedFromWindow();
        }
    }

    public static class MemberDetail extends Page {
        private final Data.Member m;

        public MemberDetail(HomeActivity a, Data.Member m) {
            super(a, "成员详情", null, null);
            this.m = m;
        }

        @Override
        protected void build() {
            LinearLayout hero = Ui.card(Ui.CARD, 16f, 0);
            LinearLayout heroRow = Ui.row();
            heroRow.setPadding(Ui.dp(15), 0, Ui.dp(15), 0);
            hero.addView(heroRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(80)));
            heroRow.addView(Ui.avatar(m, 48));

            LinearLayout col = Ui.col();
            col.addView(Ui.text(m.name, 16f, Ui.INK, true));
            String age = m.age();
            // 农历生日：主显示农历原文（闰月带「闰」），公历生日保持原格式
            String birthText = m.isLunarBirth() ? "农历 " + m.lunarText() : m.birth;
            TextView meta = Ui.text(birthText + (age.isEmpty() ? "" : " · " + age), 11f, Ui.INK2, false);
            meta.setSingleLine(true);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            meta.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            colLp.leftMargin = Ui.dp(11);
            heroRow.addView(col, colLp);

            TextView chip = Ui.smallPill(m.role, 0xFFF2EBDF, Ui.INK2);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            chip.setGravity(Gravity.CENTER);
            heroRow.addView(chip, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(21)));

            add(hero, 0);

            LinearLayout info = Ui.card(Ui.CARD, 16f, 0);
            info.setPadding(Ui.dp(15), Ui.dp(9), Ui.dp(15), Ui.dp(9));
            info.addView(infoRow("出生日期", birthDetail(m), null, null));
            info.addView(infoRow("身份证号", Data.idGroups(m.id), m.id, "已复制身份证号"));
            for (int i = 0; i < m.phones.size(); i++) {
                String label = i == 0 ? "手机号" : "手机号 " + (i + 1);
                info.addView(infoRow(label, Data.idGroups(m.phones.get(i)), m.phones.get(i), "已复制手机号"));
            }
            add(info, 13);

            List<Data.Doc> docs = Store.allDocs();
            LinearLayout files = Ui.card(Ui.CARD, 16f, 0);
            files.setPadding(Ui.dp(15), Ui.dp(13), Ui.dp(15), Ui.dp(11));
            files.addView(Ui.text("家庭档案 · " + docs.size() + " 份", 13f, Ui.INK, false));
            int shown = Math.min(3, docs.size());
            for (int i = 0; i < shown; i++) {
                final Data.Doc d = docs.get(i);
                LinearLayout row = Ui.row();
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(30));
                if (i == 0) {
                    rlp.topMargin = Ui.dp(6);
                }
                row.setLayoutParams(rlp);
                row.addView(Ui.text(d.name, 12f, Ui.INK, false), Ui.weight(0, 1f));
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> {
                    act.push(new ArchivePages.DocDetail(act, d, null, null));
                });
                files.addView(row);
            }
            LinearLayout all = Ui.row();
            all.setGravity(Gravity.CENTER_VERTICAL);
            all.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(30)));
            all.addView(Ui.text(docs.isEmpty() ? "还没有上传档案" : "查看全部档案", 12f, Ui.BRAND, true), Ui.weight(0, 1f));
            all.addView(Ui.icon("chev", 14, Ui.BRAND));
            Ui.tap(all, v -> {
                act.popToTab();
                act.showTab(0);
            });
            files.addView(all);
            add(files, 13);

            TextView edit = Ui.pill("编辑资料", true);
            edit.setGravity(Gravity.CENTER);
            Ui.tap(edit, v -> {
                act.push(new MemberEdit(act, m, () -> {
                    reload();
                }));
            });
            add(edit, 8, Ui.dp(44));

            TextView out = Ui.ghost("移出家庭");
            out.setTextColor(Ui.DANGER);
            out.setBackground(Ui.bg(0xFFF2EBDF, 12));
            out.setGravity(Gravity.CENTER);
            Ui.tap(out, v -> {
                Overlay.confirm(act, "移出家庭？", "移出后" + m.name + "将无法查看家庭档案，其创建的笔记与提醒会保留。之后可重新邀请。", "移出家庭", true, () -> {
                    Data.MEMBERS.remove(m);
                    Data.dropBirthday(m.name);
                    Data.log(Data.ME.name, "移出成员「" + m.name + "」");
                    Store.save(act);
                    act.pop();
                    Overlay.toast(act, m.name + " 已移出家庭");
                });
            });
            add(out, 11, Ui.dp(44));
        }

        private LinearLayout infoRow(String label, String shown, final String raw, final String toast) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(33)));
            row.addView(Ui.text(label, 13f, Ui.INK2, false));
            row.addView(Ui.spacer());
            row.addView(Ui.text(shown, 13f, Ui.INK, false));
            if (raw == null) {
                return row;
            }
            TextView copy = Ui.smallPill("复制", 0xFFFBEFE9, Ui.BRAND);
            copy.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            copy.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(21));
            clp.leftMargin = Ui.dp(8);
            Ui.tap(copy, v -> {
                Overlay.copy(act, raw, toast);
            });
            row.addView(copy, clp);
            return row;
        }
    }

    /** 成员详情「出生日期」：农历生日显示「乙巳年 四月初九（今年 5 月 25 日）」。 */
    static String birthDetail(Data.Member m) {
        if (m == null || !m.isLunarBirth()) {
            return m == null ? "" : m.birth;
        }
        int[] l = m.lunarParts();
        int by = m.lunarBirthYear();
        String ganzhi = by > 0 ? Lunar.ganzhi(by) + "年 " : "";
        int[] lunarToday = Lunar.solarToLunar(Data.year(), Data.month(), Data.day());
        int ly = lunarToday == null ? Data.year() : lunarToday[0];
        int[] fold = Lunar.fold(l[0], l[1], ly);
        String tail = fold == null ? "" : "（今年 " + fold[1] + " 月 " + fold[2] + " 日）";
        return ganzhi + m.lunarText() + tail;
    }

    public static class MemberEdit extends Page {
        private final Data.Member m;
        private final Runnable after;
        private EditText nameInput;
        private EditText birthInput;
        private EditText idInput;
        private Segment roleSegment;
        private LinearLayout phoneBox;
        private final List<EditText> phoneInputs = new ArrayList<>();

        public MemberEdit(HomeActivity a, Data.Member m) {
            this(a, m, null);
        }

        public MemberEdit(HomeActivity a, Data.Member m, Runnable after) {
            super(a, m == null ? "添加成员" : "编辑成员", "保存", null);
            this.m = m;
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                save();
            });

            LinearLayout card = Ui.card();
            nameInput = new EditText(Ui.ctx());
            card.addView(Ui.fieldRow("姓名", m == null ? "" : m.name, "成员姓名", nameInput));
            card.addView(Ui.divider());
            TextView roleLabel = Ui.text("角色", 12.5f, Ui.INK2, false);
            roleLabel.setPadding(0, Ui.dp(12), 0, Ui.dp(8));
            card.addView(roleLabel);
            String[] roles = {"户主", "配偶", "子女", "长辈"};
            int idx = 2;
            if (m != null) {
                for (int i = 0; i < roles.length; i++) {
                    if (m.role.startsWith(roles[i])) {
                        idx = i;
                    }
                }
            }
            roleSegment = new Segment(Ui.ctx(), roles, idx);
            card.addView(roleSegment);
            card.addView(Ui.divider());
            birthInput = new EditText(Ui.ctx());
            card.addView(Ui.fieldRow("出生日期", m == null ? "" : m.birth, "2017-04-12", birthInput));
            card.addView(Ui.divider());
            idInput = new EditText(Ui.ctx());
            card.addView(Ui.fieldRow("身份证号", m == null ? "" : m.id, "18 位身份证号", idInput));
            TextView hint = Ui.text("仅家人可见 · 只存本机", 10.5f, Ui.INK3, false);
            hint.setPadding(0, Ui.dp(6), 0, Ui.dp(8));
            card.addView(hint);
            add(card, 4);

            add(Ui.section("手机号", null), 8);
            LinearLayout phoneCard = Ui.card();
            phoneBox = Ui.col();
            phoneCard.addView(phoneBox);
            if (m != null) {
                for (String p : m.phones) {
                    addPhoneRow(p);
                }
            } else {
                addPhoneRow("");
            }
            LinearLayout addRow = Ui.row();
            addRow.setPadding(0, Ui.dp(10), 0, Ui.dp(2));
            addRow.addView(Ui.icon("plus", 15, Ui.BRAND));
            TextView addText = Ui.text("添加手机号", 12.5f, Ui.BRAND, true);
            addText.setPadding(Ui.dp(6), 0, 0, 0);
            addRow.addView(addText);
            Ui.tap(addRow, v -> {
                addPhoneRow("");
            });
            phoneCard.addView(addRow);
            add(phoneCard);

            TextView tip = Ui.text("修改后立即对该成员可见。", 10.5f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 14);
        }

        private void shake(View v) {
            v.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
            v.animate().translationX(Ui.dp(6)).setDuration(60).withEndAction(() -> {
                v.animate().translationX(0f).setDuration(160).setInterpolator(Motion.EASE).start();
            }).start();
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        }

        private void addPhoneRow(String value) {
            final LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            final EditText e = new EditText(Ui.ctx());
            e.setText(value);
            e.setHint("新增手机号");
            e.setHintTextColor(Ui.INK3);
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            e.setBackground(null);
            e.setSingleLine(true);
            e.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            row.addView(e, Ui.weight(0, 1f));
            TextView remove = Ui.text("移除", 12f, Ui.INK3, false);
            remove.setPadding(Ui.dp(10), Ui.dp(8), 0, Ui.dp(8));
            Ui.tap(remove, v -> {
                phoneBox.removeView(row);
                phoneInputs.remove(e);
            });
            row.addView(remove);
            phoneBox.addView(row);
            phoneInputs.add(e);
        }

        private void save() {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                Overlay.toast(act, "姓名不能为空");
                shake(nameInput);
                return;
            }
            // 「我」是系统里户主本人的固定身份（Data.ME），成员里再有同名会让人分不清谁是谁
            if (name.equals(Data.ME.name) && (m == null || !name.equals(m.name))) {
                Overlay.toast(act, "「我」是户主本人，请换个名字");
                shake(nameInput);
                return;
            }
            String birth = birthInput.getText().toString().trim();
            if (!birth.isEmpty() && !birth.matches("\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])")) {
                Overlay.toast(act, "出生日期按 2017-04-12 填写");
                shake(birthInput);
                return;
            }
            String[] roles = {"户主", "配偶", "子女", "长辈"};
            List<String> phones = new ArrayList<>();
            for (EditText e : phoneInputs) {
                String p = e.getText().toString().trim();
                if (!p.isEmpty()) {
                    phones.add(p);
                }
            }
            if (m == null) {
                Data.Member nm = new Data.Member(name, roles[roleSegment.selected()], birth,
                        idInput.getText().toString().trim());
                nm.phones.addAll(phones);
                Data.MEMBERS.add(nm);
                Data.syncBirthday(nm, "");
            } else {
                String oldName = m.name;
                m.name = name;
                m.role = roles[roleSegment.selected()];
                m.birth = birth;
                m.id = idInput.getText().toString().trim();
                m.phones.clear();
                m.phones.addAll(phones);
                Data.syncBirthday(m, oldName);
            }
            Data.log(Data.ME.name, (m == null ? "添加成员「" : "修改成员「") + name + "」");
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "成员资料已保存");
        }
    }
}
