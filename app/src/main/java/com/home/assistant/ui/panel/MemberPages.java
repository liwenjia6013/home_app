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
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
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
            TextView note = Ui.text("证件、医保等敏感信息采用端到端加密存储", 11f, Ui.INK3, false);
            note.setPadding(0, Ui.dp(3), 0, 0);
            privacy.addView(note);
            add(privacy, 13);
        }

        private void renderGrid() {
            stopWiggle();
            grid.removeAllViews();
            cards.clear();
            List<Data.Member> list = Data.MEMBERS;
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
            TextView meta = Ui.text(m.birth + " · " + m.age(), 11f, Ui.INK2, false);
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
            info.addView(infoRow("出生日期", m.birth, null, null));
            info.addView(infoRow("身份证号", Data.idGroups(m.id), m.id, "已复制身份证号"));
            for (int i = 0; i < m.phones.size(); i++) {
                String label = i == 0 ? "手机号" : "手机号 " + (i + 1);
                info.addView(infoRow(label, Data.idGroups(m.phones.get(i)), m.phones.get(i), "已复制手机号"));
            }
            add(info, 13);

            LinearLayout files = Ui.card(Ui.CARD, 16f, 0);
            files.setPadding(Ui.dp(15), Ui.dp(13), Ui.dp(15), Ui.dp(11));
            files.addView(Ui.text("关联档案", 13f, Ui.INK, false));
            final String[] names = {"户口本.pdf", "出生证明.jpg"};
            for (int i = 0; i < names.length; i++) {
                LinearLayout row = Ui.row();
                row.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(27));
                if (i == 0) {
                    rlp.topMargin = Ui.dp(6);
                }
                row.setLayoutParams(rlp);
                row.addView(Ui.text(names[i], 12f, Ui.INK, false), Ui.weight(0, 1f));
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                final String fname = names[i];
                Ui.tap(row, v -> {
                    act.push(new FilePreview(act, fname, "成员档案 · " + m.name));
                });
                files.addView(row);
            }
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
            TextView hint = Ui.text("仅家人可见 · 端到端加密存储", 10.5f, Ui.INK3, false);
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

            TextView tip = Ui.text("修改后立即对该成员可见；修改身份证号需再次验证指纹。", 10.5f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 14);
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
                nameInput.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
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
                Data.Member nm = new Data.Member(name, roles[roleSegment.selected()],
                        birthInput.getText().toString().trim(), idInput.getText().toString().trim());
                nm.phones.addAll(phones);
                Data.MEMBERS.add(nm);
            } else {
                m.name = name;
                m.role = roles[roleSegment.selected()];
                m.birth = birthInput.getText().toString().trim();
                m.id = idInput.getText().toString().trim();
                m.phones.clear();
                m.phones.addAll(phones);
            }
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "成员资料已保存");
        }
    }

    public static class FilePreview extends Page {
        private final String fileName;
        private final String meta;

        public FilePreview(HomeActivity a, String fileName, String meta) {
            super(a, fileName, null, null);
            this.fileName = fileName;
            this.meta = meta;
        }

        @Override
        protected void build() {
            FrameLayout preview = new FrameLayout(Ui.ctx());
            preview.setBackground(Ui.bg(Ui.TINT_SAND, 18));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(360));
            preview.setLayoutParams(plp);
            IconView doc = Ui.icon("file", 60, Ui.INK3);
            prefix(preview, doc);
            TextView page = Ui.text("第 1 页 / 共 4 页", 11f, Ui.INK3, false);
            FrameLayout.LayoutParams plp2 = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            plp2.bottomMargin = Ui.dp(20);
            preview.addView(page, plp2);
            Ui.tap(preview, v -> {
                Overlay.toast(act, "轻点放大 · 支持双指缩放");
            });
            add(preview, 4);

            TextView hint = Ui.text("轻点放大，双指缩放查看细节 · " + meta, 10.5f, Ui.INK3, false);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, Ui.dp(12), 0, Ui.dp(4));
            add(hint);

            LinearLayout actions = Ui.row();
            String[] labels = {"下载", "分享", "删除"};
            String[] icons = {"download", "share", "trash"};
            for (int i = 0; i < labels.length; i++) {
                LinearLayout cell = Ui.card(Ui.CARD, 14, 12);
                cell.setGravity(Gravity.CENTER);
                IconView ic = Ui.icon(icons[i], 20, i == 2 ? Ui.DANGER : Ui.INK2);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(20), Ui.dp(20));
                ilp.gravity = Gravity.CENTER_HORIZONTAL;
                cell.addView(ic, ilp);
                TextView t = Ui.text(labels[i], 11f, i == 2 ? Ui.DANGER : Ui.INK2, false);
                t.setGravity(Gravity.CENTER);
                t.setPadding(0, Ui.dp(7), 0, 0);
                cell.addView(t);
                final String label = labels[i];
                Ui.tap(cell, v -> {
                    if (label.equals("删除")) {
                        Overlay.confirm(act, "删除这份档案？", "文件删除后无法恢复，其他人的档案里也会一起消失。", "删除", true, () -> {
                            act.pop();
                            Overlay.toast(act, "档案已删除");
                        });
                    } else {
                        Overlay.toast(act, "已" + label + "「" + fileName + "」");
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) {
                    lp.leftMargin = Ui.dp(10);
                }
                actions.addView(cell, lp);
            }
            add(actions, 18);
        }

        private void prefix(FrameLayout parent, View child) {
            parent.addView(child, new FrameLayout.LayoutParams(Ui.dp(60), Ui.dp(60), Gravity.CENTER));
        }
    }
}
