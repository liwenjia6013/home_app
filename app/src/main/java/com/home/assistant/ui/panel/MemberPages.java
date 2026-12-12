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

        public Members(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();
            LinearLayout head = Ui.row();
            LinearLayout left = Ui.col();
            left.addView(Ui.title("家庭成员", 24f));
            TextView sub = Ui.text(multi ? ("已选 " + sel.size() + " 位") : (Data.MEMBERS.size() + " 位成员"), 13f, Ui.INK2, false);
            sub.setPadding(0, Ui.dp(5), 0, 0);
            left.addView(sub);
            head.addView(left, Ui.weight(0, 1f));
            // 「添加」胶囊（多选态隐藏，取消在底部浮条）
            LinearLayout add = Ui.row();
            add.setGravity(Gravity.CENTER);
            add.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
            add.setBackground(Ui.bg(Ui.BRAND, 12));
            add.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(64), Ui.dp(34)));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(14), Ui.dp(14));
            ilp.rightMargin = Ui.dp(2);
            add.addView(Ui.icon("plus", 14, 0xFFFFFFFF), ilp);
            add.addView(Ui.text("添加", 13f, 0xFFFFFFFF, true));
            add.setVisibility(multi ? View.GONE : View.VISIBLE);
            Ui.tap(add, v -> act.pushUp(new MemberEdit(act, null, this::reload)));
            head.addView(add);
            add(head, 16);

            selBar = Ui.col();
            renderSelBar();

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
            // 2 列块：每块 169×128（360dp 下 154），间距 12；奇数个最后一块左对齐
            int i = 0;
            while (i < Data.MEMBERS.size()) {
                LinearLayout row = Ui.row();
                row.addView(memberBlock(Data.MEMBERS.get(i)),
                        new LinearLayout.LayoutParams(0, Ui.dp(128), 1f));
                View gap = new View(Ui.ctx());
                row.addView(gap, new LinearLayout.LayoutParams(Ui.dp(12), Ui.dp(128)));
                if (i + 1 < Data.MEMBERS.size()) {
                    row.addView(memberBlock(Data.MEMBERS.get(i + 1)),
                            new LinearLayout.LayoutParams(0, Ui.dp(128), 1f));
                } else {
                    View pad = new View(Ui.ctx());   // 奇数：右侧占位保持左对齐
                    row.addView(pad, new LinearLayout.LayoutParams(0, Ui.dp(128), 1f));
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(128));
                if (i > 0) {
                    lp.topMargin = Ui.dp(12);
                }
                grid.addView(row, lp);
                i += 2;
            }
        }

        /** 成员块：头像 48 左上、角色 chip（多选态换 22 勾选圈）右上、姓名 15、副行生日·年龄 10.5。 */
        private View memberBlock(final Data.Member m) {
            final LinearLayout c = Ui.card(multi && sel.contains(m) ? 0xFFF7E6DA : Ui.CARD, 16, 16);
            LinearLayout top = Ui.row();
            top.addView(Ui.avatar(m, 48));
            top.addView(Ui.spacer());
            if (multi) {
                top.addView(checkCircle(m));
            } else {
                TextView chip = Ui.smallPill(m.role, Ui.roleBg(m.role), Ui.roleFg(m.role));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
                chip.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(18));
                top.addView(chip, clp);
            }
            c.addView(top);

            TextView name = Ui.text(m.name, 15f, Ui.INK, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(0, Ui.dp(8), 0, 0);
            c.addView(name);

            String age = m.age();
            String subText;
            if (m.birth == null || m.birth.isEmpty()) {
                subText = m.sub();   // 无生日回退现有逻辑（备注/手机）
            } else {
                // 生日部分与详情 hero meta 同一口径：农历显示「农历闰二月十三」、公历显示 yyyy-MM-dd
                String birthText = m.isLunarBirth() ? "农历 " + m.lunarText() : m.birth;
                subText = birthText + (age.isEmpty() ? "" : " · " + age);   // m.age() 已含「岁」
            }
            TextView sub = Ui.text(subText, 10.5f, Ui.INK2, false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, Ui.dp(3), 0, 0);
            c.addView(sub);

            if (multi) {
                Ui.tap(c, v -> toggleSel(m));
            } else {
                Ui.tap(c, v -> act.push(new MemberDetail(act, m)));
                c.setOnLongClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    enterMulti(m);
                    return true;
                });
            }
            return c;
        }

        /** 22 勾选圈（成员/提醒多选通用样式）。 */
        private TextView checkCircle(Data.Member m) {
            TextView check = Ui.text(sel.contains(m) ? "✓" : "", 12f, 0xFFFFFFFF, true);
            check.setGravity(Gravity.CENTER);
            if (sel.contains(m)) {
                check.setBackground(Ui.bg(Ui.BRAND, 11));
            } else {
                check.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
            }
            check.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            return check;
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
            renderSelBar();
        }

        private void exitMulti() {
            multi = false;
            sel.clear();
            reload();
            renderSelBar();
        }

        @Override
        public boolean onBackPressed() {
            if (multi) {
                exitMulti();
                return true;
            }
            return false;
        }

        private void renderSelBar() {
            if (selBar == null) {
                return;
            }
            selBar.removeAllViews();
            if (!multi) {
                setBottomBar(null);
                return;
            }
            LinearLayout bar = Ui.row();
            bar.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            bar.setBackground(Ui.bg(Ui.CARD, 16));   // r16 浮起白卡
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(350), Ui.dp(56)));
            TextView cancel = Ui.text("取消", 12f, Ui.BRAND, true);
            Ui.tap(cancel, v -> exitMulti());
            bar.addView(cancel);
            View cancelGap = new View(Ui.ctx());
            bar.addView(cancelGap, new LinearLayout.LayoutParams(Ui.dp(26), 1));
            selCount = Ui.text("已选 " + sel.size() + " 位", 12f, Ui.INK, false);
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
            });
            bar.addView(allBtn);
            TextView delBtn = Ui.text("删除", 12f, sel.isEmpty() ? Ui.INK3 : Ui.DANGER, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(16);
            Ui.tap(delBtn, v -> {
                if (sel.isEmpty()) {
                    return;
                }
                Overlay.confirm(act, "删除选中的 " + sel.size() + " 位成员？", "移出后他们将无法查看家庭档案，其创建的笔记与提醒会保留；生日提醒会一起删除。", "删除", true, () -> {
                    int cnt = sel.size();
                    for (Data.Member m : sel) {
                        Data.MEMBERS.remove(m);
                        SyncTombstones.mark(act, SyncTombstones.CAT_MEMBERS, SyncTombstones.memberClientId(m), m.cloudId);
                        Data.dropBirthday(m.name);
                        Data.removeMemberFromCerts(m.name);   // 清证件关联成员
                    }
                    Data.log(Data.ME.name, "删除成员 " + cnt + " 位");
                    Store.save(act);
                    Notify.reschedule(act);
                    exitMulti();
                    Overlay.toast(act, "已删除 " + cnt + " 位");
                });
            });
            bar.addView(delBtn, dlp);
            selBar.setGravity(Gravity.CENTER_HORIZONTAL);
            selBar.addView(bar);
            setBottomBar(selBar);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) selBar.getLayoutParams();
            if (lp != null) {
                lp.bottomMargin = Ui.dp(com.home.assistant.ui.activity.HomeActivity.NAV_HEIGHT_DP + com.home.assistant.ui.activity.HomeActivity.NAV_BOTTOM_MARGIN_DP + 12);   // Tab 页浮条在导航上方   // Tab 页浮条略高于底部导航
            }
        }

    }

    public static class MemberDetail extends Page {
        private final Data.Member m;
        private final java.util.Set<String> expandedMed = new java.util.HashSet<>();  // 本次页面内的展开态

        public MemberDetail(HomeActivity a, Data.Member m) {
            super(a, "成员详情", null, null);
            this.m = m;
        }

        /** 值是否超过一行：按 13sp 实际文字宽度与卡片可用宽度比较（含换行直接算超）。 */
        private boolean medOverflow(String v) {
            if (v == null) {
                return false;
            }
            if (v.contains("\n")) {
                return true;
            }
            android.util.DisplayMetrics dm = Ui.ctx().getResources().getDisplayMetrics();
            float avail = dm.widthPixels - Ui.dp(20 + 15 + 15 + 72 + 50);  // 页面边距 + 卡内边距 + 标签列 + 展开/箭头
            android.graphics.Paint p = new android.graphics.Paint();
            p.setTextSize(13f * dm.scaledDensity);
            return p.measureText(v) > avail;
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

            // 医疗病史：6 张独立卡（血型→过敏史→既往病史→手术史→长期用药→家族病史），放关联证件之后
            {
                String[][] mfields = {
                        {"blood", "血型"}, {"allergies", "过敏史"}, {"conditions", "既往病史"},
                        {"surgeries", "手术史"}, {"medications", "长期用药"}, {"family", "家族病史"}
                };
                boolean anyMed = false;
                for (final String[] f : mfields) {
                    String raw = m.medicalField(f[0]).trim();
                    if (raw.isEmpty()) {
                        continue;                       // 空字段整张隐藏
                    }
                    anyMed = true;
                    String val = "blood".equals(f[0]) ? Data.Member.bloodLabel(raw) : raw;
                    LinearLayout mcard = Ui.card(Ui.CARD, 16f, 0);
                    LinearLayout mrow = Ui.row();
                    mrow.setGravity(Gravity.TOP);
                    mrow.setPadding(Ui.dp(15), Ui.dp(9), Ui.dp(15), Ui.dp(9));
                    mrow.setMinimumHeight(Ui.dp(51));
                    TextView mlab = Ui.text(f[1], 13f, Ui.INK2, false);
                    mlab.setPadding(0, Ui.dp(4), 0, 0);
                    mrow.addView(mlab, new LinearLayout.LayoutParams(Ui.dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
                    boolean over = medOverflow(val);
                    boolean open = expandedMed.contains(f[0]);
                    TextView mval = Ui.text(val, 13f, Ui.INK, false);
                    mval.setGravity(Gravity.END | Gravity.TOP);
                    mval.setLineSpacing(Ui.dp(4), 1f);
                    // 用 setMaxLines 而非 setSingleLine：折叠 1 行省略、展开无上限；底部留 2dp 防 includeFontPadding(false) 裁最后一行 descent
                    if (over && !open) {
                        mval.setMaxLines(1);
                        mval.setEllipsize(TextUtils.TruncateAt.END);
                    } else {
                        mval.setMaxLines(Integer.MAX_VALUE);
                        mval.setEllipsize(null);
                    }
                    mval.setPadding(0, 0, 0, Ui.dp(2));
                    mrow.addView(mval, Ui.weight(0, 1f));
                    if (over) {
                        TextView tg = Ui.text(open ? "收起" : "展开", 12f, Ui.BRAND, false);  // 独立热区 44×32
                        tg.setGravity(Gravity.CENTER);
                        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(32));
                        tlp.leftMargin = Ui.dp(6);
                        mrow.addView(tg, tlp);
                        Ui.tap(tg, v -> {
                            if (expandedMed.contains(f[0])) {
                                expandedMed.remove(f[0]);
                            } else {
                                expandedMed.add(f[0]);
                            }
                            reload();
                        });
                    } else {
                        // 单条/不超一行：右侧不放箭头（不可点击，去掉）
                    }
                    mcard.addView(mrow);
                    mcard.requestLayout();   // 展开/收起后强制重新测量，确保卡片按新内容高度长高
                    // 用户口径：病史卡整卡不响应点击，只有「展开/收起」小热区可点；进编辑页唯一入口是「编辑资料」
                    add(mcard, 12);
                }
                if (!anyMed) {
                    // 六项全空：只留一张「医疗病史」入口卡（51 高，无「未填写」提示）
                    LinearLayout ecard = Ui.card(Ui.CARD, 16f, 0);
                    LinearLayout erow = Ui.row();
                    erow.setPadding(Ui.dp(15), 0, Ui.dp(15), 0);
                    erow.setMinimumHeight(Ui.dp(51));
                    erow.addView(Ui.text("医疗病史", 13f, Ui.INK2, false), Ui.weight(0, 1f));
                    erow.addView(Ui.icon("chev", 14, Ui.INK3));
                    ecard.addView(erow);
                    // 入口卡只作提示，不可点；编辑统一走「编辑资料」
                    add(ecard, 12);
                }
            }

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
                    Data.removeMemberFromCerts(m.name);   // 清证件关联成员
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
        private final String medFocus;                         // 从详情某张病史卡进来时定位的字段
        private String medBlood = "";                          // 病史：血型
        private final EditText[] medInputs = new EditText[5];  // 病史：5 个多行字段
        private boolean medExpanded;
        private boolean medInited;   // 病史初值只算一次
        private boolean built;       // 是否已构建过一次（用于 reload 快照）

        public MemberEdit(HomeActivity a, Data.Member m) {
            this(a, m, null);
        }

        public MemberEdit(HomeActivity a, Data.Member m, Runnable after) {
            this(a, m, after, null);
        }

        /** medFocus：从详情某张病史卡进来时展开病史区（编辑页仍是一个病史区块）。 */
        public MemberEdit(HomeActivity a, Data.Member m, Runnable after, String medFocus) {
            super(a, m == null ? "添加成员" : "编辑成员", "保存", null);
            this.m = m;
            this.after = after;
            this.medFocus = medFocus;
        }

        @Override
        protected void build() {
            // reload() 会重建整页：先快照用户已输入的内容，构建完再回填，避免「点 chip/切折叠把姓名手机号病史清掉」
            final String snapName = built ? (nameInput == null ? null : nameInput.getText().toString()) : null;
            final java.util.List<String> snapPhones = new java.util.ArrayList<>();
            if (built) {
                for (EditText e : phoneInputs) {
                    snapPhones.add(e.getText().toString());
                }
            }
            final int snapRole = built && roleSegment != null ? roleSegment.selected() : -1;
            final String[] snapMed = new String[5];
            final boolean snapMedReady = built && medInputs[0] != null;
            if (snapMedReady) {
                for (int i = 0; i < 5; i++) {
                    snapMed[i] = medInputs[i] == null ? "" : medInputs[i].getText().toString();
                }
            }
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
            // reload 会重建整页：先清空旧输入框，否则 save() 会把旧页面的框也收集进来（手机号重复写入）
            phoneInputs.clear();
            if (m != null) {
                for (String p : m.phones) {
                    addPhoneRow(p);
                }
                if (phoneInputs.isEmpty()) {
                    addPhoneRow("");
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

            // 医疗病史区块（与基本信息同页；没填过默认折叠，有数据或从病史卡进默认展开）
            if (!medInited) {
                // 初值只在首次 build 计算：后续 reload（点 chip / 切折叠）不能覆盖用户刚做的选择
                medBlood = Data.Member.normalizeBlood(m == null ? "" : m.medicalField("blood"));
                medExpanded = medFocus != null || (m != null && !m.medicalEmpty());
                medInited = true;
            }
            LinearLayout medHead = Ui.row();
            medHead.setGravity(Gravity.CENTER_VERTICAL);
            medHead.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            medHead.setMinimumHeight(Ui.dp(44));
            medHead.addView(Ui.text("医疗病史", 12.5f, Ui.INK2, false), Ui.weight(0, 1f));
            medHead.addView(Ui.text(medExpanded ? "收起" : "展开", 12f, Ui.BRAND, false));
            Ui.tap(medHead, v -> {
                medExpanded = !medExpanded;
                reload();
            });
            add(medHead, 10);

            if (medExpanded) {
                java.util.Arrays.fill(medInputs, null);   // 重建前清空，避免残留上一轮的输入框引用

                String[][] bloods = {{"A", "A"}, {"B", "B"}, {"AB", "AB"}, {"O", "O"}, {"未知", "unknown"}, {"不填", ""}};
                LinearLayout chips = Ui.row();
                chips.setPadding(0, Ui.dp(2), 0, Ui.dp(6));
                for (final String[] b : bloods) {
                    final boolean on = medBlood.equals(b[1]);
                    final TextView chip = Ui.text(b[0], 13f, on ? 0xFFFFFFFF : Ui.INK2, false);
                    chip.setGravity(Gravity.CENTER);
                    chip.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
                    chip.setMinHeight(Ui.dp(44));
                    chip.setBackground(Ui.bg(on ? Ui.BRAND : 0xFFF2EBDF, 14));
                    Ui.tap(chip, v -> {
                        medBlood = on ? "" : b[1];
                        reload();
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.rightMargin = Ui.dp(8);
                    chips.addView(chip, lp);
                }
                add(chips, 2);

                String[] mlabels = {"过敏史", "既往病史", "长期用药", "手术史", "家族病史"};
                String[] mkeys = {"allergies", "conditions", "medications", "surgeries", "family"};
                for (int mi = 0; mi < mlabels.length; mi++) {
                    TextView ml = Ui.text(mlabels[mi], 12.5f, Ui.INK2, false);
                    ml.setPadding(0, Ui.dp(8), 0, 0);
                    add(ml, 6);
                    EditText me = new EditText(Ui.ctx());
                    me.setText(m == null ? "" : m.medicalField(mkeys[mi]));
                    me.setTextColor(Ui.INK);
                    me.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    me.setHint("可留空；多条按换行分开");
                    me.setHintTextColor(Ui.INK3);
                    me.setBackground(null);
                    me.setLineSpacing(Ui.dp(5), 1f);
                    me.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
                    me.setMinLines(2);
                    me.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                    medInputs[mi] = me;
                    add(me, 2);
                }
            }

            // 回填快照（姓名 / 手机号 / 病史字段），保证 reload 不丢用户输入
            if (snapName != null && nameInput != null) {
                nameInput.setText(snapName);
            }
            if (snapRole >= 0 && roleSegment != null) {
                roleSegment.select(snapRole);
            }
            for (int i = 0; i < snapPhones.size(); i++) {
                if (i < phoneInputs.size()) {
                    phoneInputs.get(i).setText(snapPhones.get(i));
                } else {
                    addPhoneRow(snapPhones.get(i));
                    phoneInputs.get(phoneInputs.size() - 1).setText(snapPhones.get(i));
                }
            }
            if (snapMedReady && medInputs[0] != null) {
                for (int i = 0; i < 5; i++) {
                    if (medInputs[i] != null) {
                        medInputs[i].setText(snapMed[i]);
                    }
                }
            }
            built = true;

            TextView tip = Ui.text("修改后立即对该成员可见。", 10.5f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 14);
        }

        @Override
        public boolean onBackPressed() {
            if (!dirtyNow()) {
                return false;
            }
            Overlay.confirm(act, "放弃修改？", "还没保存的成员信息与医疗病史会丢弃。", "放弃", true, () -> act.pop());
            return true;
        }

        /** 是否有未保存改动（姓名/手机号/病史）。 */
        private boolean dirtyNow() {
            String name = nameInput == null ? "" : nameInput.getText().toString().trim();
            if (m == null) {
                return !name.isEmpty();
            }
            if (!m.name.equals(name)) {
                return true;
            }
            if (medInputs[0] != null) {   // 病史区展开才可能被改
                String[] k = {"allergies", "conditions", "medications", "surgeries", "family"};
                String[] v = new String[5];
                for (int i = 0; i < 5; i++) {
                    String t = medInputs[i] == null ? "" : medInputs[i].getText().toString();
                    v[i] = t.codePointCount(0, t.length()) <= 500 ? t
                            : t.substring(0, t.offsetByCodePoints(0, 500));
                }
                String now = Data.Member.buildMedical(medBlood, v[0], v[1], v[2], v[3], v[4], "");
                String was = m.medical == null ? "" : m.medical;
                if (!now.equals(was)) {
                    return true;
                }
            }
            return false;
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
            // 病史：与基本信息同一次保存（原子写）；全空 → ""（显式清空，可同步）
            String[] mkeys = {"allergies", "conditions", "medications", "surgeries", "family"};
            String[] mv = new String[5];
            for (int i = 0; i < 5; i++) {
                String t = medInputs[i] == null ? "" : medInputs[i].getText().toString();
                mv[i] = t.codePointCount(0, t.length()) <= 500 ? t
                        : t.substring(0, t.offsetByCodePoints(0, 500));
            }
            // note 不在编辑页显示：只要还有任一可见字段有内容就原样保留（不误清老备注）；
            // 用户把 6 个可见字段全清空时，note 一并清掉，让 medical 真正变成 ""（显式清空，跨端生效）
            boolean allVisibleEmpty = Data.Member.buildMedical(medBlood, mv[0], mv[1], mv[2], mv[3], mv[4], "").isEmpty();
            String medNote = (m == null || allVisibleEmpty) ? "" : m.medicalField("note");
            String medJson = Data.Member.buildMedical(medBlood, mv[0], mv[1], mv[2], mv[3], mv[4], medNote);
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
                if (!medJson.isEmpty()) {
                    nm.medical = medJson;   // 新建时病史为空则保持 null（不写键）
                }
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
                // 病史同一次保存：没动过且原本为空则保持 null；改过则写 JSON 或 ""（显式清空）
                boolean medTouched = medFocus != null || medInputs[0] != null;
                if (medTouched) {
                    if (medJson.isEmpty() && m.medical == null) {
                        m.medical = null;        // 原本没有、现在也空 → 不写键（不能误写成「已清空」）
                    } else {
                        m.medical = medJson;     // 有内容写 JSON；用户清空（原本有值）写 ""（显式清空）
                    }
                }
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
}
