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
import com.home.assistant.data.Notify;
import com.home.assistant.data.Store;
import com.home.assistant.data.SyncTombstones;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Ui;
import com.home.assistant.ui.view.Wheel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MemberPages {
    private MemberPages() {
    }

    public static class Members extends Page {
        private LinearLayout grid;
        private boolean multi;
        private final java.util.Set<Data.Member> sel = new java.util.HashSet<>();
        private LinearLayout selBar;
        private TextView selCount;
        private com.home.assistant.ui.view.SwipeRow openRow;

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
            if (multi) {
                sub.setVisibility(View.GONE);
            }
            left.addView(sub);
            head.addView(left, Ui.weight(0, 1f));
            TextView add = Ui.pill(multi ? "取消" : "添加", true);
            Ui.tap(add, v -> {
                if (multi) {
                    exitMulti();
                } else {
                    act.pushUp(new MemberEdit(act, null, this::reload));
                }
            });
            head.addView(add);
            add(head, 16);

            selBar = Ui.col();
            add(selBar, 0);
            renderSelBar();

            grid = Ui.col();
            scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
                if (openRow != null && openRow.isOpen()) {
                    openRow.close();
                    openRow = null;
                }
            });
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
            grid.removeAllViews();
            if (Data.MEMBERS.isEmpty()) {
                LinearLayout empty = Ui.card();
                empty.addView(Ui.text("还没有添加家庭成员", 13f, Ui.INK, true));
                TextView tip = Ui.text("点右上角「添加」把家人加进来，生日会自动生成提醒。", 11f, Ui.INK3, false);
                tip.setPadding(0, Ui.dp(5), 0, 0);
                empty.addView(tip);
                grid.addView(empty);
                return;
            }
            for (int i = 0; i < Data.MEMBERS.size(); i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(70));
                if (i > 0) {
                    lp.topMargin = Ui.dp(13);
                }
                grid.addView(memberRow(Data.MEMBERS.get(i)), lp);
            }
        }

        private View memberRow(final Data.Member m) {
            final LinearLayout c = Ui.card(multi && sel.contains(m) ? Ui.TINT_WARM : Ui.CARD, 16f, 0);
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

            if (multi) {
                TextView check = Ui.text(sel.contains(m) ? "✓" : "", 12f, 0xFFFFFFFF, true);
                check.setGravity(Gravity.CENTER);
                if (sel.contains(m)) {
                    check.setBackground(Ui.bg(Ui.BRAND, 11));
                } else {
                    check.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
                }
                check.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
                inner.addView(check);
                Ui.tap(c, v -> toggleSel(m));
                c.setOnLongClickListener(v -> {
                    toggleSel(m);
                    return true;
                });
                return c;
            }

            inner.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(c, v -> {
                if (openRow != null && openRow.isOpen()) {
                    openRow.close();
                    openRow = null;
                    return;
                }
                act.push(new MemberDetail(act, m));
            });
            c.setOnLongClickListener(v -> {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                enterMulti(m);
                return true;
            });

            com.home.assistant.ui.view.SwipeRow sr = new com.home.assistant.ui.view.SwipeRow(Ui.ctx(), c, () -> confirmRemove(m));
            sr.setOnOpen(r -> {
                if (openRow != null && openRow != r) {
                    openRow.close();
                }
                openRow = r;
            });
            return sr;
        }

        private void toggleSel(Data.Member m) {
            if (sel.contains(m)) {
                sel.remove(m);
            } else {
                sel.add(m);
            }
            reload();
            renderSelBar();
        }

        private void enterMulti(Data.Member m) {
            multi = true;
            sel.clear();
            sel.add(m);
            reload();
        }

        private void exitMulti() {
            multi = false;
            sel.clear();
            reload();
        }

        @Override
        public boolean onBackPressed() {
            if (openRow != null && openRow.isOpen()) {
                openRow.close();
                openRow = null;
                return true;
            }
            if (multi) {
                exitMulti();
                return true;
            }
            return false;
        }

        private void renderSelBar() {
            selBar.removeAllViews();
            if (!multi) {
                return;
            }
            LinearLayout bar = Ui.row();
            bar.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            bar.setBackground(Ui.bg(Ui.TINT_WARM, 12));
            bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(48)));
            selCount = Ui.text("已选 " + sel.size() + " 项", 12f, Ui.INK, false);
            bar.addView(selCount, Ui.weight(0, 1f));
            boolean all = Data.MEMBERS.size() > 0 && sel.containsAll(Data.MEMBERS);
            TextView allBtn = Ui.text(all ? "全不选" : "全选", 12f, Ui.BRAND, true);
            Ui.tap(allBtn, v -> {
                if (all) {
                    sel.clear();
                } else {
                    sel.addAll(Data.MEMBERS);
                }
                reload();
                renderSelBar();
            });
            bar.addView(allBtn);
            TextView delBtn = Ui.text("移出", 12f, sel.isEmpty() ? Ui.INK3 : Ui.DANGER, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(16);
            Ui.tap(delBtn, v -> {
                if (sel.isEmpty()) {
                    return;
                }
                Overlay.confirm(act, "将选中的 " + sel.size() + " 位成员移出家庭？", "移出后他们将无法查看家庭档案，其创建的笔记与提醒会保留；生日提醒会一起删除。", "移出家庭", true, () -> {
                    int cnt = sel.size();
                    for (Data.Member m : sel) {
                        Data.MEMBERS.remove(m);
                        SyncTombstones.mark(act, SyncTombstones.CAT_MEMBERS, SyncTombstones.memberClientId(m), m.cloudId);
                        Data.dropBirthday(m.name);
                    }
                    Data.log(Data.ME.name, "移出成员 " + cnt + " 位");
                    Store.save(act);
                    Notify.reschedule(act);
                    exitMulti();
                    Overlay.toast(act, "已移出 " + cnt + " 位");
                });
            });
            bar.addView(delBtn, dlp);
            selBar.addView(bar);
        }

        private void confirmRemove(final Data.Member m) {
            Overlay.confirm(act, "移出家庭？", "移出后" + m.name + "将无法查看家庭档案，其创建的笔记与提醒会保留。之后可重新邀请。", "移出家庭", true, () -> {
                Data.MEMBERS.remove(m);
                SyncTombstones.mark(act, SyncTombstones.CAT_MEMBERS, SyncTombstones.memberClientId(m), m.cloudId);
                Data.dropBirthday(m.name);
                Data.log(Data.ME.name, "移出成员「" + m.name + "」");
                Store.save(act);
                Notify.reschedule(act);
                reload();
                Overlay.toast(act, m.name + " 已移出家庭");
            });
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
                info.addView(infoRow(label, Data.phoneGroups(m.phones.get(i)), m.phones.get(i), "已复制手机号"));
            }
            add(info, 13);

            // 医疗病史卡（规格：信息卡与关联证件之间；摘要只露血型 + 过敏/用药计数）
            LinearLayout med = Ui.card();
            LinearLayout mrow = Ui.row();
            mrow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout mcol = Ui.col();
            mcol.addView(Ui.text("医疗病史", 13f, Ui.INK, false));
            String subText = m.medicalEmpty() ? "未填写 · 点击添加"
                    : (m.medicalBroken() ? "格式异常 · 点击查看" : m.medicalSummary());
            TextView msub = Ui.text(subText, 11f,
                    m.medicalEmpty() ? Ui.INK3 : (m.medicalBroken() ? Ui.DANGER : Ui.INK2), false);
            msub.setPadding(0, Ui.dp(4), 0, 0);
            mcol.addView(msub);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mrow.addView(mcol, mlp);
            mrow.addView(Ui.icon("chev", 14, Ui.INK3));
            med.addView(mrow);
            TextView mpriv = Ui.text("医疗病史属于敏感信息，仅本机家人可见；开启云同步时会随成员资料同步，可在「同步设置」关闭「成员」类别。",
                    10.5f, Ui.INK3, false);
            mpriv.setLineSpacing(Ui.dp(3), 1f);
            mpriv.setPadding(0, Ui.dp(8), 0, 0);
            med.addView(mpriv);
            Ui.tap(med, v -> act.push(new MedicalPage(act, m, this::reload)));
            add(med, 12);

            List<Data.Doc> certs = Data.certDocsOf(m.name);
            LinearLayout files = Ui.card(Ui.CARD, 16f, 0);
            files.setPadding(Ui.dp(15), Ui.dp(13), Ui.dp(15), Ui.dp(11));
            files.addView(Ui.text(certs.isEmpty() ? "关联证件" : "关联证件 · " + certs.size() + " 份", 13f, Ui.INK, false));
            int shown = Math.min(3, certs.size());
            for (int i = 0; i < shown; i++) {
                final Data.Doc d = certs.get(i);
                LinearLayout row = Ui.row();
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(Ui.dp(62));
                row.addView(ArchivePages.thumbTile(act, d, 40, 8));
                LinearLayout ccol = Ui.col();
                TextView nm = Ui.text(d.name, 13f, Ui.INK, true);
                nm.setSingleLine(true);
                nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                ccol.addView(nm);
                TextView cmeta = Ui.text(Data.sizeText(d.size) + " · " + d.date, 10.5f, Ui.INK3, false);
                cmeta.setSingleLine(true);
                cmeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
                cmeta.setPadding(0, Ui.dp(3), 0, 0);
                ccol.addView(cmeta);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(12);
                row.addView(ccol, lp);
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> act.push(new PreviewPage(act, d, Data.CERTS, this::reload)));
                files.addView(row);
            }
            if (certs.isEmpty()) {
                TextView empty = Ui.text("还没有关联证件", 12f, Ui.INK3, false);
                empty.setPadding(0, Ui.dp(6), 0, 0);
                files.addView(empty);
                TextView emptySub = Ui.text("在证件详情里可以关联家庭成员", 10.5f, Ui.INK3, false);
                emptySub.setPadding(0, Ui.dp(3), 0, 0);
                files.addView(emptySub);
            } else if (certs.size() > 3) {
                LinearLayout all = Ui.row();
                all.setGravity(Gravity.CENTER_VERTICAL);
                all.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(30)));
                all.addView(Ui.text("查看全部 " + certs.size() + " 份", 12f, Ui.BRAND, true), Ui.weight(0, 1f));
                all.addView(Ui.icon("chev", 14, Ui.BRAND));
                Ui.tap(all, v -> {
                    act.popToTab();
                    act.showTab(0);
                    act.push(new ArchivePages.Certs(act));
                });
                files.addView(all);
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
                    SyncTombstones.mark(act, SyncTombstones.CAT_MEMBERS, SyncTombstones.memberClientId(m), m.cloudId);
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

    /** 生日选择器状态：公历/农历各存一份，切换时互相换算；未点「确定」前不回写成员。 */
    private static final class BirthPick {
        int mode;              // 0 公历 / 1 农历
        int sy, sm, sd;        // 公历
        int ly, lm, ld;        // 农历（月为平月号 1–12）
        boolean leap;          // 闰月出生
        boolean bad;           // 原农历值无法识别
        boolean empty;         // 成员原本没有生日

        BirthPick copy() {
            BirthPick p = new BirthPick();
            p.mode = mode;
            p.sy = sy;
            p.sm = sm;
            p.sd = sd;
            p.ly = ly;
            p.lm = lm;
            p.ld = ld;
            p.leap = leap;
            p.bad = bad;
            p.empty = empty;
            return p;
        }

        static BirthPick of(Data.Member m) {
            BirthPick p = new BirthPick();
            String birth = m == null || m.birth == null ? "" : m.birth.trim();
            boolean hasSolar = birth.matches("\\d{4}-\\d{2}-\\d{2}");
            int[] l = m == null ? null : m.lunarParts();
            if (l != null) {
                p.mode = 1;
                p.ly = m.lunarBirthYear();
                p.lm = l[0];
                p.ld = l[1];
                p.leap = l[2] == 1;
                int[] solar = Lunar.lunarToSolar(p.ly, p.lm, p.ld, p.leap);
                if (solar == null) {
                    p.bad = true;
                    p.mode = 0;
                } else {
                    p.sy = solar[0];
                    p.sm = solar[1];
                    p.sd = solar[2];
                    return p;
                }
            } else if (m != null && "lunar".equals(m.birthCal)) {
                p.bad = true;   // 标了农历但值非法 → 降级当公历，弹层提示重选
            }
            if (hasSolar) {
                p.mode = 0;
                p.sy = Integer.parseInt(birth.substring(0, 4));
                p.sm = Integer.parseInt(birth.substring(5, 7));
                p.sd = Integer.parseInt(birth.substring(8, 10));
            } else {
                p.empty = true;
                p.mode = 0;
                p.sy = Data.year();
                p.sm = Data.month();
                p.sd = Data.day();
            }
            p.syncLunarFromSolar();
            return p;
        }

        void syncLunarFromSolar() {
            int[] t = Lunar.solarToLunar(sy, sm, sd);
            if (t != null) {
                ly = t[0];
                lm = t[1];
                ld = t[2];
                leap = t[3] == 1;
            }
        }

        void syncSolarFromLunar() {
            int[] s = Lunar.lunarToSolar(ly, lm, ld, leap);
            if (s == null) {
                // 该农历月没有这一天（小月三十）→ 取该月最后一天
                int max = Lunar.monthDays(ly, lm, leap);
                s = Lunar.lunarToSolar(ly, lm, Math.max(1, max), leap);
            }
            if (s != null) {
                sy = s[0];
                sm = s[1];
                sd = s[2];
            }
        }

        String solarText() {
            return String.format(Locale.CHINA, "%04d-%02d-%02d", sy, sm, sd);
        }

        boolean empty() {
            return empty;
        }

        String display() {
            if (empty && mode == 0) {
                return "未填写";
            }
            return mode == 1 ? "农历 " + Lunar.lunarText(lm, ld, leap) : solarText();
        }

        void applyTo(Data.Member target) {
            if (empty) {
                // 没选过生日就是真空值：不写日期、不挂日历口径，提醒/打点/生日卡都不该出现
                target.birth = "";
                target.birthCal = "";
                target.birthLunar = "";
                target.birthLeap = "";
                return;
            }
            target.birth = solarText();
            if (mode == 1) {
                target.birthCal = "lunar";
                target.birthLunar = String.format(Locale.CHINA, "%04d-%02d-%02d", ly, lm, ld);
                target.birthLeap = leap ? "1" : "0";
            } else {
                target.birthCal = "";
                target.birthLunar = "";
                target.birthLeap = "";
            }
        }
    }

    public static class MemberEdit extends Page {
        private final Data.Member m;
        private final Runnable after;
        private EditText nameInput;
        private TextView birthValue;
        private BirthPick pick = new BirthPick();
        private EditText idInput;
        private Segment roleSegment;
        private LinearLayout phoneBox;
        private TextView birthAheadValue;
        private int aheadIdx;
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
            pick = BirthPick.of(m);
            LinearLayout birthRow = Ui.row();
            birthRow.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            birthRow.setContentDescription("出生日期");
            birthRow.addView(Ui.text("出生日期", 12.5f, Ui.INK2, false),
                    new LinearLayout.LayoutParams(Ui.dp(86), ViewGroup.LayoutParams.WRAP_CONTENT));
            birthValue = Ui.text(pick.display(), 13.5f, pick.empty() ? Ui.INK3 : Ui.INK, true);
            birthValue.setSingleLine(true);
            birthValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
            birthValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            birthRow.addView(birthValue, Ui.weight(0, 1f));
            birthRow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(birthRow, v -> openBirthSheet());
            card.addView(birthRow);
            card.addView(Ui.divider());
            aheadIdx = m == null ? -1 : m.birthAheadIdx;
            LinearLayout aheadRow = Ui.row();
            aheadRow.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            aheadRow.setContentDescription("生日提前提醒");
            aheadRow.addView(Ui.text("生日提前提醒", 12.5f, Ui.INK2, false),
                    new LinearLayout.LayoutParams(Ui.dp(86), ViewGroup.LayoutParams.WRAP_CONTENT));
            birthAheadValue = Ui.text(Data.aheadText(aheadIdx), 13.5f, Ui.INK, true);
            birthAheadValue.setSingleLine(true);
            birthAheadValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
            birthAheadValue.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            aheadRow.addView(birthAheadValue, Ui.weight(0, 1f));
            aheadRow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(aheadRow, v -> pickBirthAhead());
            card.addView(aheadRow);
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

        /** 出生日期选择弹层：350×436、上圆角 22、40% 遮罩；公历/农历分段 + 三列滚轮 + 提示行 + 310×48 确定。 */
        private void openBirthSheet() {
            final FrameLayout root = act.findViewById(android.R.id.content);
            if (root == null) {
                return;
            }
            final FrameLayout layer = new FrameLayout(act);
            layer.setTag("overlay");
            layer.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            View scrim = new View(act);
            scrim.setBackgroundColor(0x66000000);
            layer.addView(scrim, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            final LinearLayout sheet = Ui.col();
            sheet.setBackground(Ui.topRounded(Ui.CARD, 22));
            sheet.setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(20));
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(Ui.dp(350), Ui.dp(436),
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            slp.bottomMargin = Ui.dp(10);
            layer.addView(sheet, slp);

            LinearLayout titleRow = Ui.row();
            sheet.addView(titleRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(24)));
            titleRow.addView(Ui.text("出生日期", 17f, Ui.INK, true), Ui.weight(0, 1f));
            TextView cancel = Ui.text("取消", 14f, Ui.INK3, false);
            titleRow.addView(cancel);

            final BirthPick d = pick.copy();
            final boolean lunarAllowed = d.sy >= 1900 && d.sy <= 2100;
            final Segment seg = new Segment(act, new String[]{"公历", "农历"}, lunarAllowed ? d.mode : 0);
            LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(36));
            segLp.topMargin = Ui.dp(14);
            sheet.addView(seg, segLp);

            final Wheel wy = new Wheel(act);
            final Wheel wm = new Wheel(act);
            final Wheel wd = new Wheel(act);
            LinearLayout wheels = Ui.row();
            LinearLayout.LayoutParams whlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(220));
            whlp.topMargin = Ui.dp(14);
            sheet.addView(wheels, whlp);
            wheels.addView(wy, new LinearLayout.LayoutParams(Ui.dp(130), Ui.dp(220)));
            wheels.addView(wm, new LinearLayout.LayoutParams(Ui.dp(90), Ui.dp(220)));
            wheels.addView(wd, new LinearLayout.LayoutParams(Ui.dp(90), Ui.dp(220)));

            final TextView hint = Ui.text("", 10.5f, Ui.INK3, false);
            hint.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(16));
            hlp.topMargin = Ui.dp(10);
            sheet.addView(hint, hlp);

            TextView ok = Ui.text("确定", 15f, 0xFFFFFFFF, true);
            ok.setGravity(Gravity.CENTER);
            ok.setContentDescription("确定");
            ok.setBackground(Ui.bg(Ui.BRAND, 14));
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(48));
            olp.topMargin = Ui.dp(14);
            sheet.addView(ok, olp);

            // 农历月列：(月号, 是否闰) 与文案一起重建
            final int[] monthOf = new int[13];
            final boolean[] leapOf = new boolean[13];

            final Runnable rebuild = new Runnable() {
                @Override
                public void run() {
                    if (d.mode == 0) {
                        wy.setItems(yearLabels(), d.sy - 1900);
                        wm.setItems(solarMonthLabels(), d.sm - 1);
                        wd.setItems(solarDayLabels(d.sy, d.sm), d.sd - 1);
                    } else {
                        wy.setItems(yearLabels(), d.ly - 1900);
                        String[] ml = lunarMonthLabels(d.ly, monthOf, leapOf);
                        wm.setItems(ml, indexOfMonth(monthOf, leapOf, d.lm, d.leap));
                        wd.setItems(lunarDayLabels(d.ly, d.lm, d.leap), d.ld - 1);
                    }
                    hint.setTextColor(d.bad ? Ui.DANGER : Ui.INK3);
                    if (d.bad) {
                        hint.setText("原日期无法识别，请重新选择");
                    } else if (d.mode == 1 && d.leap) {
                        hint.setText("闰月出生：每年按 " + Lunar.monthName(d.lm) + " 过生日");
                    } else {
                        hint.setText("");
                    }
                }
            };

            wy.setOnPick(new Wheel.OnPick() {
                @Override
                public void onPick(int index) {
                    if (d.mode == 0) {
                        d.sy = 1900 + index;
                        d.sd = Math.min(d.sd, java.time.YearMonth.of(d.sy, d.sm).lengthOfMonth());
                        d.syncLunarFromSolar();
                    } else {
                        d.ly = 1900 + index;
                        d.lm = Math.max(1, Math.min(12, d.lm));
                        if (d.leap && Lunar.leapMonth(d.ly) != d.lm) {
                            d.leap = false;   // 新年没有这个闰月 → 回到平月
                        }
                        d.ld = Math.min(d.ld, Math.max(1, Lunar.monthDays(d.ly, d.lm, d.leap)));
                        d.syncSolarFromLunar();
                    }
                    rebuild.run();
                }
            });
            wm.setOnPick(new Wheel.OnPick() {
                @Override
                public void onPick(int index) {
                    if (d.mode == 0) {
                        d.sm = index + 1;
                        d.sd = Math.min(d.sd, java.time.YearMonth.of(d.sy, d.sm).lengthOfMonth());
                        d.syncLunarFromSolar();
                    } else {
                        d.lm = monthOf[index];
                        d.leap = leapOf[index];
                        d.ld = Math.min(d.ld, Math.max(1, Lunar.monthDays(d.ly, d.lm, d.leap)));
                        d.syncSolarFromLunar();
                    }
                    rebuild.run();
                }
            });
            wd.setOnPick(new Wheel.OnPick() {
                @Override
                public void onPick(int index) {
                    if (d.mode == 0) {
                        d.sd = index + 1;
                        d.syncLunarFromSolar();
                    } else {
                        d.ld = index + 1;
                        d.syncSolarFromLunar();
                    }
                    rebuild.run();
                }
            });

            seg.onSelect(new Segment.OnSelect() {
                @Override
                public void onSelect(int index) {
                    if (index == 1 && !lunarAllowed) {
                        Overlay.toast(act, "农历仅支持 1900–2100 年");
                        seg.select(0);
                        return;
                    }
                    d.mode = index;
                    if (index == 1) {
                        d.syncLunarFromSolar();
                    } else {
                        d.syncSolarFromLunar();
                    }
                    rebuild.run();
                }
            });

            cancel.setOnClickListener(v -> closeLayer(layer));
            scrim.setOnClickListener(v -> closeLayer(layer));
            ok.setOnClickListener(v -> {
                d.bad = false;
                // 点「确定」就是明确选定滚轮上这一天（原本没生日也一样）；只有「取消 / 点遮罩」才丢弃草稿。
                // 「未改动点确定视为无操作」在已有日期时自然成立：值没变，写盘内容不变。
                d.empty = false;
                pick = d;
                birthValue.setText(pick.display());
                birthValue.setTextColor(pick.empty ? Ui.INK3 : Ui.INK);
                closeLayer(layer);
            });

            root.addView(layer);
            sheet.setTranslationY(Ui.dp(460));
            sheet.animate().translationY(0f).setDuration(260).setInterpolator(Motion.EASE).start();
            rebuild.run();
        }

        private void closeLayer(View layer) {
            if (layer.getParent() instanceof ViewGroup) {
                ((ViewGroup) layer.getParent()).removeView(layer);
            }
        }

        private String[] yearLabels() {
            String[] out = new String[201];
            for (int i = 0; i < out.length; i++) {
                out[i] = (1900 + i) + " 年";
            }
            return out;
        }

        private String[] solarMonthLabels() {
            String[] out = new String[12];
            for (int i = 0; i < 12; i++) {
                out[i] = (i + 1) + " 月";
            }
            return out;
        }

        private String[] solarDayLabels(int y, int m) {
            int n = java.time.YearMonth.of(y, m).lengthOfMonth();
            String[] out = new String[n];
            for (int i = 0; i < n; i++) {
                out[i] = (i + 1) + " 日";
            }
            return out;
        }

        /** 农历月列：正月…腊月，遇到该年闰月则在其后插入「闰 X 月」。 */
        private String[] lunarMonthLabels(int ly, int[] monthOf, boolean[] leapOf) {
            int leap = Lunar.leapMonth(ly);
            java.util.List<String> labels = new java.util.ArrayList<>();
            int k = 0;
            for (int m = 1; m <= 12; m++) {
                labels.add(Lunar.monthName(m));
                monthOf[k] = m;
                leapOf[k] = false;
                k++;
                if (leap == m) {
                    labels.add("闰" + Lunar.monthName(m));
                    monthOf[k] = m;
                    leapOf[k] = true;
                    k++;
                }
            }
            return labels.toArray(new String[0]);
        }

        private String[] lunarDayLabels(int ly, int lm, boolean leap) {
            int n = Math.max(1, Lunar.monthDays(ly, lm, leap));
            String[] out = new String[n];
            for (int i = 0; i < n; i++) {
                out[i] = Lunar.dayName(i + 1);
            }
            return out;
        }

        private int indexOfMonth(int[] monthOf, boolean[] leapOf, int m, boolean leap) {
            for (int i = 0; i < monthOf.length; i++) {
                if (monthOf[i] == m && leapOf[i] == leap) {
                    return i;
                }
            }
            return 0;
        }

        /** 生日提前提醒 4 档：不提醒 / 提前 1 天 / 提前 3 天 / 提前 7 天。 */
        private void pickBirthAhead() {
            Overlay.sheet(act, "生日提前提醒", Data.AHEAD_LABELS, null, index -> {
                aheadIdx = Data.AHEAD_DAYS[index];
                birthAheadValue.setText(Data.aheadText(aheadIdx));
            });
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
            // 出生日期由选择器产出（不再手输），空 = 不填
            String birth = pick.empty ? "" : pick.solarText();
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
                pick.applyTo(nm);
                nm.birthAheadIdx = aheadIdx;
                nm.updatedAtMs = Data.nextUpdatedAt(0);
                Data.MEMBERS.add(nm);
                Data.syncBirthday(nm, "");
            } else {
                String oldName = m.name;
                m.name = name;
                m.role = roles[roleSegment.selected()];
                m.birth = birth;
                pick.applyTo(m);
                m.birthAheadIdx = aheadIdx;
                m.id = idInput.getText().toString().trim();
                m.phones.clear();
                m.phones.addAll(phones);
                m.updatedAtMs = Data.nextUpdatedAt(m.updatedAtMs);
                Data.syncBirthday(m, oldName);
                // 改名同步：证件关联成员里的旧名换成新名，否则改名后关联证件全丢
                Data.renameMemberInCerts(oldName, name);
            }
            Data.log(Data.ME.name, (m == null ? "添加成员「" : "修改成员「") + name + "」");
            Store.save(act);
            // 生日提前提醒改了也要立即重排闹钟，否则旧闹钟还在、更早的新通知会被整条跳过
            Notify.reschedule(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "成员资料已保存");
        }
    }

    /**
     * 医疗病史：查看 + 编辑（v1 只从成员详情进入）。
     * 字段：血型（6 chip）+ 过敏史 / 既往病史 / 长期用药 / 手术史 / 家族史 多行 + 备注。
     * 存成一个 medical JSON（键 v/blood/allergies/conditions/medications/surgeries/family/note），全空存 ""。
     */
    public static class MedicalPage extends Page {
        /** 血型 chip：显示文案与存储值分开（不填 chip 存 ""，未知存 unknown）。 */
        private static final String[][] BLOOD = {
                {"A", "A"}, {"B", "B"}, {"AB", "AB"}, {"O", "O"},
                {"未知", "unknown"}, {"不填", ""}
        };
        private static final String[] LABELS = {"过敏史", "既往病史", "长期用药", "手术史", "家族史"};

        private final Data.Member m;
        private final Runnable after;
        private boolean editing;
        private String blood = "";
        private final EditText[] inputs = new EditText[LABELS.length];
        private EditText noteInput;

        public MedicalPage(HomeActivity a, Data.Member m, Runnable after) {
            super(a, "医疗病史", "编辑", null);
            this.m = m;
            this.after = after;
            this.blood = Data.Member.normalizeBlood(m.medicalField("blood"));
        }

        @Override
        protected void build() {
            setRightLabel(editing ? "保存" : "编辑");   // 文案必须跟着状态变，否则会误点「编辑」触发保存
            setRightAction(editing ? this::save : () -> {
                editing = true;
                reload();
            });

            if (editing) {
                // 血型 chip
                add(Ui.section("血型", null), 4);
                LinearLayout chips = Ui.row();
                final LinearLayout chipBox = chips;
                final String[] cur = {blood};
                for (final String[] b : BLOOD) {
                    final boolean on = cur[0].equals(b[1]);
                    final TextView chip = Ui.text(b[0], 13f, on ? 0xFFFFFFFF : Ui.INK2, false);
                    chip.setGravity(Gravity.CENTER);
                    chip.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
                    chip.setMinHeight(Ui.dp(44));   // 热区 ≥44dp（视觉仍是小胶囊，靠垂直居中撑开）
                    chip.setGravity(Gravity.CENTER);
                    chip.setBackground(Ui.bg(on ? Ui.BRAND : 0xFFF2EBDF, 14));
                    Ui.tap(chip, v -> {
                        // 再点同一个 chip 取消选择（回到「不填」= ""）
                        blood = on ? "" : b[1];
                        reload();
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.rightMargin = Ui.dp(8);
                    chipBox.addView(chip, lp);
                }
                add(chips, 8);

                String[] keys = {"allergies", "conditions", "medications", "surgeries", "family"};
                for (int i = 0; i < LABELS.length; i++) {
                    add(Ui.section(LABELS[i], null), 14);
                    EditText e = uiInput(m.medicalField(keys[i]));
                    inputs[i] = e;
                    add(e, 4);
                }
                add(Ui.section("备注", null), 14);
                noteInput = uiInput(m.medicalField("note"));
                noteInput.setFilters(new android.text.InputFilter[]{limitCodePoints(1000)});  // 备注上限更宽
                add(noteInput, 4);

                TextView tip2 = Ui.text("两台手机同时修改同一成员时，按较新保存的整条记录为准。", 10.5f, Ui.INK3, false);
                tip2.setLineSpacing(Ui.dp(3), 1f);
                add(tip2, 14);
            } else {
                if (m.medicalEmpty()) {
                    LinearLayout blank = Ui.col();
                    blank.setPadding(0, Ui.dp(24), 0, Ui.dp(16));
                    TextView bt = Ui.text("还没有填写医疗病史", 13f, Ui.INK2, false);
                    bt.setGravity(Gravity.CENTER);
                    blank.addView(bt);
                    TextView bs = Ui.text("补充血型、过敏与用药等信息，仅本机家人可见", 11f, Ui.INK3, false);
                    bs.setGravity(Gravity.CENTER);
                    bs.setPadding(0, Ui.dp(6), 0, 0);
                    blank.addView(bs);
                    TextView go = Ui.pill("添加医疗病史", true);
                    go.setGravity(Gravity.CENTER);
                    Ui.tap(go, v -> {
                        editing = true;
                        reload();
                    });
                    LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(44));
                    glp.topMargin = Ui.dp(16);
                    glp.gravity = Gravity.CENTER_HORIZONTAL;
                    blank.addView(go, glp);
                    add(blank, 0);
                } else if (brokenJson()) {
                    // 损坏 JSON：降级把原文当备注展示，并明确提示，不白屏不丢内容
                    LinearLayout warn = Ui.col();
                    TextView wt = Ui.text("格式异常，已按备注显示", 11f, Ui.DANGER, false);
                    warn.addView(wt);
                    TextView raw = Ui.text(m.medical, 13f, Ui.INK, false);
                    raw.setLineSpacing(Ui.dp(4), 1f);
                    raw.setPadding(0, Ui.dp(8), 0, 0);
                    warn.addView(raw);
                    add(warn, 8);
                } else {
                    add(Ui.section("血型", null), 4);
                    add(viewRow("血型", Data.Member.bloodLabel(m.medicalField("blood"))));
                    String[] keys = {"allergies", "conditions", "medications", "surgeries", "family", "note"};
                    String[] labels = {"过敏史", "既往病史", "长期用药", "手术史", "家族史", "备注"};
                    for (int i = 0; i < labels.length; i++) {
                        String v = m.medicalField(keys[i]);
                        if (v.trim().isEmpty()) {
                            continue;
                        }
                        add(Ui.section(labels[i], null), 12);
                        TextView t = Ui.text(v, 13f, Ui.INK, false);
                        t.setLineSpacing(Ui.dp(4), 1f);
                        add(t, 4);
                    }
                }
                TextView priv = Ui.text("医疗病史属于敏感信息，仅本机家人可见；开启云同步时会随成员资料同步，可在「同步设置」关闭「成员」类别。",
                        10.5f, Ui.INK3, false);
                priv.setLineSpacing(Ui.dp(3), 1f);
                add(priv, 18);
            }
        }

        /** 保存前截断到上限（按 code point，emoji 算 1）。 */
        private static String clamp(String text, int max) {
            if (text == null) {
                return "";
            }
            if (text.codePointCount(0, text.length()) <= max) {
                return text;
            }
            return text.substring(0, text.offsetByCodePoints(0, max));
        }

        /** 按 code point 计长（emoji 只算 1），超限时截断输入。 */
        private static android.text.InputFilter limitCodePoints(final int max) {
            return (source, start, end, dest, dstart, dend) -> {
                String add = source.subSequence(start, end).toString();
                String destStr = dest.toString();
                String kept = destStr.substring(0, dstart) + destStr.substring(dend);
                int used = kept.codePointCount(0, kept.length());
                int avail = max - used;
                if (avail <= 0) {
                    return "";
                }
                if (add.codePointCount(0, add.length()) <= avail) {
                    return null;
                }
                return add.substring(0, add.offsetByCodePoints(0, avail));
            };
        }

        /** 病史字符串非空但 JSON 解析失败（损坏数据，需降级展示）。 */
        private boolean brokenJson() {
            if (m.medicalEmpty()) {
                return false;
            }
            try {
                new org.json.JSONObject(m.medical);
                return false;
            } catch (Exception e) {
                return true;
            }
        }

        private EditText uiInput(String value) {
            EditText e = new EditText(Ui.ctx());
            e.setText(value);
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            e.setHint("可留空；多条按换行分开");
            e.setHintTextColor(Ui.INK3);
            e.setBackground(null);
            e.setLineSpacing(Ui.dp(5), 1f);
            e.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            e.setMinLines(2);
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setFilters(new android.text.InputFilter[]{limitCodePoints(500)});
            return e;
        }

        private View viewRow(String label, String value) {
            LinearLayout r = Ui.row();
            r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
            r.addView(Ui.text(label, 13f, Ui.INK2, false), Ui.weight(0, 1f));
            r.addView(Ui.text(value == null || value.trim().isEmpty() ? "未填写" : value, 13f, Ui.INK, false));
            return r;
        }

        private boolean dirty() {
            if (!editing) {
                return false;
            }
            String[] keys = {"allergies", "conditions", "medications", "surgeries", "family"};
            for (int i = 0; i < inputs.length; i++) {
                if (inputs[i] == null) {
                    continue;
                }
                if (!inputs[i].getText().toString().trim().equals(m.medicalField(keys[i]).trim())) {
                    return true;
                }
            }
            if (noteInput != null && !noteInput.getText().toString().trim().equals(m.medicalField("note").trim())) {
                return true;
            }
            return !blood.equals(m.medicalField("blood").trim());
        }

        private void save() {
            if (!dirty()) {
                act.pop();  // 无改动不写盘：老成员保持 null（不把「没有字段」误写成立「已清空」）
                return;
            }
            StringBuilder[] vals = new StringBuilder[labelLen()];
            String[] keys = {"allergies", "conditions", "medications", "surgeries", "family"};
            String[] v = new String[5];
            for (int i = 0; i < 5; i++) {
                v[i] = inputs[i] == null ? "" : inputs[i].getText().toString();
            }
            // 保存时统一 clamp（老数据/导入的超长值也收口，不只是新输入）
            for (int i = 0; i < 5; i++) {
                v[i] = clamp(v[i], 500);
            }
            String note = clamp(noteInput == null ? "" : noteInput.getText().toString(), 1000);
            String json = Data.Member.buildMedical(blood, v[0], v[1], v[2], v[3], v[4], note);
            if (json.equals(m.medical)) {
                act.pop();
                return;
            }
            m.medical = json;
            m.updatedAtMs = Data.nextUpdatedAt(m.updatedAtMs);
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "医疗病史已保存");
        }

        private int labelLen() {
            return 5;
        }

        @Override
        public boolean onBackPressed() {
            if (!editing || !dirty()) {
                return false;
            }
            Overlay.confirm(act, "放弃这次修改？", "还没保存的医疗病史会丢弃。", "放弃", true, () -> {
                editing = false;
                act.pop();
            });
            return true;
        }
    }
}
