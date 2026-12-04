package com.home.assistant.ui.panel;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.Data;
import com.home.assistant.data.Notify;
import com.home.assistant.data.Store;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ReminderPages {
    static final String[] AHEAD = {"当天", "提前 1 天", "提前 3 天", "提前 7 天"};

    private ReminderPages() {
    }

    /** 「自定义提醒 · 」是内部前缀（识别/去重用），凡是展示给用户的地方一律去掉。 */
    static String plainTitle(String title) {
        String t = title == null ? "" : title;
        String prefix = "自定义提醒 · ";
        return t.startsWith(prefix) ? t.substring(prefix.length()) : t;
    }

    static View switchRow(String label, boolean on, Toggle.OnChange cb) {
        LinearLayout row = Ui.row();
        row.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        row.addView(Ui.text(label, 13f, Ui.INK, false), Ui.weight(0, 1f));
        Toggle t = new Toggle(Ui.ctx(), on);
        t.setOnChange(cb);
        row.addView(t);
        return row;
    }

    static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    static final Pattern DATE = Pattern.compile("(?:(\\d{4})[-年])?(\\d{1,2})[月-](\\d{1,2})");

    static int datePart(String date, int group) {
        Matcher m = DATE.matcher(date == null ? "" : date);
        if (!m.find() || m.group(group) == null) {
            return 0;
        }
        return Integer.parseInt(m.group(group));
    }

    static String when(int y, int m, int d, int hh, int mm) {
        return String.format(Locale.CHINA, "%04d-%02d-%02d %s:%s", y, m, d, two(hh), two(mm));
    }

    public static class Reminders extends Page {
        private int year = Data.year();
        private int month = Data.month();
        private int selectedDay = Data.day();
        private LinearLayout grid;
        private TextView monthLabel;
        private final Map<Integer, LinearLayout> billRows = new HashMap<>();
        private final Map<Data.Reminder, LinearLayout> reminderRows = new HashMap<>();

        public Reminders(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();
            billRows.clear();
            reminderRows.clear();

            buildHead();

            // 页头到第一张卡留 4，之后列表卡间距统一 10（--space-gap-list）
            float gap = 4;
            if (!Notify.allowed(act)) {
                add(notifyCard(), gap);
                gap = Ui.GAP_LIST;
            }
            add(calendarCard(), gap);

            List<Data.Member> birthdays = membersWithBirthday();
            // S17：A = 月历 → 账单 → 我的提醒 → 家人生日；B = 月历 → 空态卡 → 账单
            if (hasCustomThisWeek()) {
                add(billsCard(false), Ui.GAP_LIST);
                Data.Reminder next = nearestCustom();
                if (next != null) {
                    add(myReminderCard(next), Ui.GAP_LIST);
                }
                if (!birthdays.isEmpty()) {
                    add(birthdayCard(birthdays), Ui.GAP_LIST);
                }
            } else {
                add(emptyCard(), Ui.GAP_LIST);
                add(billsCard(true), Ui.GAP_LIST);
                if (!birthdays.isEmpty()) {
                    add(birthdayCard(birthdays), Ui.GAP_LIST);
                }
            }
        }

        private void buildHead() {
            LinearLayout head = Ui.row();
            // S13：页头显式固定 58（8 上 / 10 下 + 40 高控件），A/B 两态同一个 head，切换不跳
            head.setPadding(0, Ui.dp(8), 0, Ui.dp(10));
            head.addView(Ui.title("提醒", 24f), Ui.weight(0, 1f));

            TextView add = Ui.headerAction("＋ 新增提醒");
            Ui.tap(add, v -> act.push(new ReminderEdit(act, null, this::reload)));
            head.addView(add);

            FrameLayout bell = new FrameLayout(Ui.ctx());
            bell.setContentDescription("提醒设置");
            bell.setBackground(Ui.bg(Ui.CARD, 18));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
            blp.leftMargin = Ui.dp(10);
            bell.setLayoutParams(blp);
            IconView bellIcon = Ui.icon("bell", 19, Ui.INK);
            bell.addView(bellIcon, new FrameLayout.LayoutParams(Ui.dp(19), Ui.dp(19), Gravity.CENTER));
            View dot = new View(Ui.ctx());
            dot.setBackground(Ui.bg(Ui.BRAND, 4));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(7), Ui.dp(7), Gravity.TOP | Gravity.END);
            dlp.topMargin = Ui.dp(10);
            dlp.rightMargin = Ui.dp(11);
            bell.addView(dot, dlp);
            Ui.tap(bell, v -> act.push(new Notice(act, this::reload)));
            head.addView(bell);
            add(head, 0, Ui.dp(58));
        }

        /** S7：通知被关闭时把后果和重新开启的入口直接摆在提醒页顶部，不靠用户自己在设置里找。 */
        private LinearLayout notifyCard() {
            LinearLayout warn = Ui.card();
            LinearLayout wrow = Ui.row();
            wrow.addView(Ui.iconTile("bell", 34, Ui.TINT_WARM, Ui.BRAND));
            LinearLayout wcol = Ui.col();
            wcol.addView(Ui.text("通知已关闭，提醒不会弹出", 13f, Ui.INK, true));
            TextView wsub = Ui.text("点这里重新开启（也可以去 设置 › 提醒通知）", 10.5f, Ui.INK3, false);
            wsub.setPadding(0, Ui.dp(4), 0, 0);
            wcol.addView(wsub);
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            wlp.leftMargin = Ui.dp(12);
            wrow.addView(wcol, wlp);
            wrow.addView(Ui.icon("chev", 14, Ui.INK3));
            warn.addView(wrow);
            Ui.tap(warn, v -> Notify.ask(act));
            return warn;
        }

        /**
         * 月历卡（v1.3）：卡内边距 14，月份行 19 / 星期行 15 / 日期网格随当月周数 4–6 行 × 40。
         * 12 月是 5 行（282 高），6 行月份 322 高、整页滚动（标准 6 的注明）。
         */
        private LinearLayout calendarCard() {
            LinearLayout cal = Ui.cardTight(Ui.CARD_TIGHT);

            LinearLayout calHead = Ui.row();
            monthLabel = Ui.text(year + "年" + month + "月", 13f, Ui.INK2, true);
            calHead.addView(monthLabel, Ui.weight(0, 1f));
            // 回到今天：月份行右侧、翻月箭头之前；当前月也常显，点击回今天所在月并选中今天
            TextView back = Ui.text("回到今天", 11f, Ui.BRAND, true);
            back.setContentDescription("回到今天");
            calHead.addView(back);
            IconView prev = Ui.icon("back", 14, Ui.INK2);
            IconView next = Ui.icon("chev", 14, Ui.INK2);
            prev.setContentDescription("上一月");
            next.setContentDescription("下一月");
            // 画稿：回到今天 44 + 12 + 上 14 + 12 + 下 14 = 96 宽
            calHead.addView(prev, iconLp(14, 12));
            calHead.addView(next, iconLp(14, 12));
            cal.addView(calHead, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(19)));

            LinearLayout week = Ui.row();
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(15));
            wlp.topMargin = Ui.dp(6);
            String[] names = {"日", "一", "二", "三", "四", "五", "六"};
            for (String n : names) {
                TextView w = Ui.text(n, 10.5f, Ui.INK3, false);
                w.setGravity(Gravity.CENTER);
                week.addView(w, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            cal.addView(week, wlp);

            grid = Ui.col();
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.topMargin = Ui.dp(6);
            cal.addView(grid, glp);
            renderCalendar();

            Ui.tap(prev, v -> flipMonth(-1));
            Ui.tap(next, v -> flipMonth(1));
            Ui.tap(back, v -> backToToday());
            return cal;
        }

        private void backToToday() {
            year = Data.year();
            month = Data.month();
            selectedDay = Data.day();
            monthLabel.setText(year + "年" + month + "月");
            renderCalendar();
            clearHighlights();
        }

        private void clearHighlights() {
            for (LinearLayout row : reminderRows.values()) {
                row.setBackground(null);
            }
            for (LinearLayout row : billRows.values()) {
                row.setBackground(null);
            }
        }

        private int unpaid() {
            int n = 0;
            for (Data.Bill b : Data.BILLS) {
                if (!b.paid) {
                    n++;
                }
            }
            return n;
        }

        private LinearLayout.LayoutParams iconLp(int sizeDp, int leftMargin) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(sizeDp), Ui.dp(sizeDp));
            lp.leftMargin = Ui.dp(leftMargin);
            return lp;
        }

        private void flipMonth(int delta) {
            final float dir = delta > 0 ? -1 : 1;
            grid.animate().translationX(dir * Ui.dp(60)).alpha(0f).setDuration(130).setInterpolator(Motion.EASE)
                    .withEndAction(() -> {
                        // 原来 1..12 就卡住，翻到 12 月再也回不来；这里按年月滚动。
                        int y = year;
                        int m = month + delta;
                        if (m < 1) {
                            m = 12;
                            y--;
                        } else if (m > 12) {
                            m = 1;
                            y++;
                        }
                        year = y;
                        month = m;
                        selectedDay = (year == Data.year() && month == Data.month()) ? Data.day() : 1;
                        monthLabel.setText(year + "年" + month + "月");
                        renderCalendar();
                        for (LinearLayout row : reminderRows.values()) {
                            row.setBackground(null);
                        }
                        for (LinearLayout row : billRows.values()) {
                            row.setBackground(null);
                        }
                        grid.setTranslationX(-dir * Ui.dp(60));
                        grid.animate().translationX(0f).alpha(1f).setDuration(240).setInterpolator(Motion.EASE).start();
                    }).start();
        }

        private void renderCalendar() {
            grid.removeAllViews();
            Calendar first = Calendar.getInstance();
            first.set(year, month - 1, 1);
            int firstDow = first.get(Calendar.DAY_OF_WEEK) - 1;
            int days = first.getActualMaximum(Calendar.DAY_OF_MONTH);
            int total = firstDow + days;
            // 按当月周数自适应 4–6 行；画稿 2026年12月是 5 行（卡高 282）
            int rows = (total + 6) / 7;

            Calendar prevCal = (Calendar) first.clone();
            prevCal.add(Calendar.DAY_OF_MONTH, -1);
            int prevDays = prevCal.getActualMaximum(Calendar.DAY_OF_MONTH);

            for (int r = 0; r < rows; r++) {
                LinearLayout weekRow = Ui.row();
                for (int c = 0; c < 7; c++) {
                    int index = r * 7 + c;
                    final int day = index - firstDow + 1;
                    FrameLayout cell = new FrameLayout(Ui.ctx());
                    if (day < 1 || day > days) {
                        // S19：非本月日期 ink-3、不可点、不参与打点
                        int other = day < 1 ? prevDays + day : day - days;
                        int otherMonth = day < 1 ? (month == 1 ? 12 : month - 1) : (month == 12 ? 1 : month + 1);
                        TextView num = Ui.text(String.valueOf(other), 12.5f, Ui.INK3, false);
                        num.setGravity(Gravity.CENTER);
                        cell.addView(num, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
                        cell.setContentDescription(otherMonth + "月" + other + "日 · 非本月");
                    } else {
                        boolean isSelected = day == selectedDay;
                        boolean isToday = year == Data.year() && month == Data.month() && day == Data.day();
                        boolean hasEvent = eventOn(day);
                        if (isSelected) {
                            // S20：选中日 = 实心橙圈 30 + 白字（默认今天即选中）
                            View circle = new View(Ui.ctx());
                            circle.setBackground(Ui.bg(Ui.BRAND, 15));
                            cell.addView(circle, new FrameLayout.LayoutParams(Ui.dp(30), Ui.dp(30), Gravity.CENTER));
                            circle.setScaleX(1.15f);
                            circle.setScaleY(1.15f);
                            circle.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(Motion.SPRING).start();
                        } else if (isToday) {
                            // 今天但未选中（翻到别的月时）：1px 主色描边 + 墨字
                            View ring = new View(Ui.ctx());
                            ring.setBackground(Ui.strokeBg(0x00000000, 15, Ui.BRAND, 1));
                            cell.addView(ring, new FrameLayout.LayoutParams(Ui.dp(30), Ui.dp(30), Gravity.CENTER));
                        }
                        TextView num = Ui.text(String.valueOf(day), 12.5f,
                                isSelected ? 0xFFFFFFFF : Ui.INK, isSelected);
                        num.setGravity(Gravity.CENTER);
                        cell.addView(num, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
                        if (hasEvent) {
                            // 打点：格底 4px，距格底 6；选中日（今天）的白点因此落在圈内底部、距圈底 1
                            View dot = new View(Ui.ctx());
                            dot.setBackground(Ui.bg(isSelected ? 0xFFFFFFFF : Ui.BRAND, 2));
                            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(4), Ui.dp(4),
                                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                            dlp.bottomMargin = Ui.dp(6);
                            cell.addView(dot, dlp);
                        }
                        cell.setContentDescription(day + "日"
                                + (isToday ? " · 今天" : "")
                                + (hasEvent ? " · 有提醒" : ""));
                        final int dayIndex = day;
                        cell.setOnClickListener(v -> selectDay(dayIndex));
                    }
                    weekRow.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
                }
                grid.addView(weekRow);
            }
        }

        private boolean billOn(int day) {
            return year == Data.year() && month == Data.month() && billDay(day);
        }

        private boolean billDay(int day) {
            for (Data.Bill b : Data.BILLS) {
                if (b.day == day) {
                    return true;
                }
            }
            return false;
        }

        /**
         * 某一天是否有提醒（v1.3 打点口径）：
         * 每月 = 同日；每年 = 同月日；自定义 = 编辑页固定「重复间隔 每 1 年」，按每年展开；
         * 不重复 = 完整年月日（date 没写年份时按今年）。
         */
        private boolean reminderOn(Data.Reminder r, int y, int m, int d) {
            int dy = datePart(r.date, 1);
            int dm = datePart(r.date, 2);
            int dd = datePart(r.date, 3);
            if (dd <= 0) {
                return false;
            }
            if (r.repeatIndex == 2) {
                // 每月：目标月没有这一天就取月末（每月 31 日 → 2 月落在 28/29），与通知排期同一口径
                return d == clampToMonthEnd(y, m, dd);
            }
            if (r.repeatIndex == 1 || r.repeatIndex == 3) {
                return dm == m && d == clampToMonthEnd(y, m, dd);
            }
            return dm == m && d == dd && (dy == 0 || dy == y);
        }

        /** 目标年该月不存在这一天时取当月最后一天。 */
        private static int clampToMonthEnd(int y, int m, int day) {
            return Math.min(day, java.time.YearMonth.of(y, m).lengthOfMonth());
        }

        private boolean eventOn(int day) {
            if (billOn(day)) {
                return true;
            }
            for (Data.Reminder r : Data.REMINDERS) {
                if (reminderOn(r, year, month, day)) {
                    return true;
                }
            }
            return false;
        }

        private void selectDay(int day) {
            selectedDay = day;
            renderCalendar();
            View hit = null;
            for (Map.Entry<Data.Reminder, LinearLayout> e : reminderRows.entrySet()) {
                boolean on = reminderOn(e.getKey(), year, month, day);
                e.getValue().setBackground(on ? Ui.bg(Ui.TINT_WARM, 12) : null);
                if (on && hit == null) {
                    hit = e.getValue();
                }
            }
            for (Map.Entry<Integer, LinearLayout> e : billRows.entrySet()) {
                boolean on = billOn(e.getKey()) && e.getKey() == day;
                e.getValue().setBackground(on ? Ui.bg(Ui.TINT_WARM, 12) : null);
                if (on && hit == null) {
                    hit = e.getValue();
                }
            }
            if (hit == null) {
                return;
            }
            final View target = hit;
            scroll.post(() -> {
                scroll.smoothScrollTo(0, Math.max(0, offsetInBody(target) - Ui.dp(140)));
                Motion.flash(target, 0xFFF7E4D8, Ui.TINT_WARM);
            });
        }

        private int offsetInBody(View v) {
            int y = 0;
            while (v != null && v != body) {
                y += v.getTop();
                v = v.getParent() instanceof View ? (View) v.getParent() : null;
            }
            return y;
        }

        private LinearLayout billsCard(boolean emptyState) {
            LinearLayout bills = Ui.cardTight(Ui.CARD_TIGHT);
            LinearLayout billsHead = Ui.row();
            billsHead.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(26)));
            billsHead.addView(Ui.text("即将到期", 13f, Ui.INK2, true));
            billsHead.addView(Ui.spacer());
            // S9：两屏都不再显示页头副行后，待缴汇总挂在空态页的账单卡头；A 屏账单卡不变
            String qty = emptyState
                    ? unpaid() + " 笔待缴 · 共 " + Data.BILLS.size() + " 笔"
                    : "共 " + Data.BILLS.size() + " 笔";
            billsHead.addView(Ui.text(qty, 11f, Ui.INK3, false));

            // 演示数据清掉后账单没有任何新增入口，待缴区会成为一块只能看不能用的死区。
            TextView addBill = Ui.text("＋ 新增", 11f, Ui.BRAND, true);
            addBill.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
            addBill.setBackground(Ui.bg(Ui.TINT_WARM, 11));
            addBill.setContentDescription("新增账单");
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.leftMargin = Ui.dp(8);
            Ui.tap(addBill, v -> act.push(new BillEdit(act)));
            billsHead.addView(addBill, alp);
            bills.addView(billsHead);

            if (Data.BILLS.isEmpty()) {
                bills.addView(Ui.text("本月没有待缴账单", 12f, Ui.INK3, false));
            }
            for (int i = 0; i < Data.BILLS.size(); i++) {
                final Data.Bill b = Data.BILLS.get(i);
                LinearLayout row = billRow(b);
                bills.addView(row);
                billRows.put(b.day, row);
                if (i < Data.BILLS.size() - 1) {
                    bills.addView(Ui.divider());
                }
            }
            return bills;
        }

        /** 家人生日：按「距下次生日天数」升序，点行进成员详情（日期 / 重复只读）。 */
        private LinearLayout birthdayCard(List<Data.Member> list) {
            LinearLayout card = Ui.cardTight(Ui.CARD_TIGHT);
            LinearLayout head = Ui.row();
            head.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(23)));
            head.addView(Ui.text("家人生日", 13f, Ui.INK2, true));
            head.addView(Ui.spacer());
            head.addView(Ui.text("共 " + list.size() + " 位", 11f, Ui.INK3, false));
            card.addView(head);
            for (int i = 0; i < list.size(); i++) {
                final Data.Member m = list.get(i);
                LinearLayout row = Ui.row();
                row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(53)));
                row.addView(Ui.initials(m.name, 34));
                LinearLayout col = Ui.col();
                col.addView(Ui.text(m.name + " · " + m.role, 13f, Ui.INK, true));
                TextView meta = Ui.text(birthMeta(m), 10.5f, Ui.INK3, false);
                // 超长（闰四月初九 + 天数 + 每年）单行省略，不撑高 53 的行
                meta.setSingleLine(true);
                meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
                meta.setPadding(0, Ui.dp(3), 0, 0);
                col.addView(meta);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(12);
                row.addView(col, lp);
                row.addView(Ui.smallPill(AHEAD[Data.num("ahead", 2)], Ui.TINT_SAND, Ui.INK2));
                Ui.tap(row, v -> act.push(new MemberPages.MemberDetail(act, m)));
                card.addView(row);
                if (i < list.size() - 1) {
                    card.addView(Ui.divider());
                }
            }
            return card;
        }

        /** 我的提醒：只展示本屏这条，点行或「查看全部 ›」都直接进编辑页（不设列表页，删除在编辑页内）。 */
        private LinearLayout myReminderCard(final Data.Reminder r) {
            LinearLayout card = Ui.cardTight(Ui.CARD_TIGHT);
            LinearLayout head = Ui.row();
            head.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(25)));
            head.addView(Ui.text("我的提醒", 13f, Ui.INK2, true));
            head.addView(Ui.spacer());
            TextView all = Ui.text("查看全部", 11f, Ui.INK3, false);
            all.setContentDescription("查看全部提醒");
            head.addView(all);
            IconView chev = Ui.icon("chev", 12, Ui.INK3);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(12), Ui.dp(12));
            clp.leftMargin = Ui.dp(4);
            head.addView(chev, clp);
            card.addView(head);

            LinearLayout row = Ui.row();
            row.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(53)));
            LinearLayout col = Ui.col();
            col.addView(Ui.text(reminderTitle(r), 13f, Ui.INK, true));
            TextView meta = Ui.text(reminderMeta(r), 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(meta);
            row.addView(col, Ui.weight(0, 1f));
            row.addView(Ui.icon("chev", 14, Ui.INK3));

            final Runnable open = () -> act.push(new ReminderEdit(act, r, this::reload));
            Ui.tap(row, v -> open.run());
            Ui.tap(all, v -> open.run());
            Ui.tap(chev, v -> open.run());
            card.addView(row);
            reminderRows.put(r, row);
            return card;
        }

        /** B 空态卡：内边距 22 / 间距 12 是明写例外（S11），不复用 cardTight。 */
        private LinearLayout emptyCard() {
            LinearLayout card = Ui.card(Ui.CARD, 16, 22);

            FrameLayout icon = new FrameLayout(Ui.ctx());
            icon.setBackground(Ui.bg(Ui.TINT_WARM, 12));
            icon.addView(Ui.icon("bell", 22, Ui.BRAND),
                    new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
            ilp.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(icon, ilp);

            TextView title = Ui.text("本周无提醒", 14f, Ui.INK, true);
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, Ui.dp(12), 0, 0);
            card.addView(title);

            TextView desc = Ui.text("本周没有自定义提醒。点右上角「新增提醒」记一条；给成员补上生日，系统会自动生成生日提醒。",
                    12f, Ui.INK3, false);
            desc.setGravity(Gravity.CENTER);
            desc.setLineSpacing(Ui.dp(2), 1f);
            desc.setPadding(0, Ui.dp(12), 0, Ui.dp(10));
            card.addView(desc);

            TextView primary = Ui.pill("＋新增提醒", true);
            Ui.tap(primary, v -> act.push(new ReminderEdit(act, null, this::reload)));
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(38));
            plp.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(primary, plp);

            TextView secondary = Ui.ghost("去成员页补生日");
            Ui.tap(secondary, v -> act.showTab(2));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(36));
            slp.gravity = Gravity.CENTER_HORIZONTAL;
            slp.topMargin = Ui.dp(12);
            card.addView(secondary, slp);
            return card;
        }

        /**
         * 空态判定（S23）= 只看自定义提醒：本周（今天所在周，周日为起点）没有任何自定义提醒 → 空态。
         * 账单与生日各有独立卡片，不影响这里的判定；生日自动项也不算自定义提醒。
         */
        private boolean hasCustomThisWeek() {
            Calendar start = Calendar.getInstance();
            start.set(Calendar.HOUR_OF_DAY, 0);
            start.set(Calendar.MINUTE, 0);
            start.set(Calendar.SECOND, 0);
            start.set(Calendar.MILLISECOND, 0);
            start.add(Calendar.DAY_OF_MONTH, -(start.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY));
            for (int i = 0; i < 7; i++) {
                Calendar c = (Calendar) start.clone();
                c.add(Calendar.DAY_OF_MONTH, i);
                int y = c.get(Calendar.YEAR);
                int m = c.get(Calendar.MONTH) + 1;
                int d = c.get(Calendar.DAY_OF_MONTH);
                for (Data.Reminder r : Data.REMINDERS) {
                    if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                        continue;
                    }
                    if (reminderOn(r, y, m, d)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /**
         * 「我的提醒」卡的这一条 = 最近即将触发的一条（S22：按触发时间，不是按创建顺序）。
         * 未来 400 天内找不到就退回最近一条已触发的自定义提醒，卡不空着。
         */
        private Data.Reminder nearestCustom() {
            Calendar now = Calendar.getInstance();
            int nowMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            Calendar start = (Calendar) now.clone();
            start.set(Calendar.HOUR_OF_DAY, 0);
            start.set(Calendar.MINUTE, 0);
            start.set(Calendar.SECOND, 0);
            start.set(Calendar.MILLISECOND, 0);
            for (int i = 0; i < 400; i++) {
                Calendar c = (Calendar) start.clone();
                c.add(Calendar.DAY_OF_MONTH, i);
                int y = c.get(Calendar.YEAR);
                int m = c.get(Calendar.MONTH) + 1;
                int d = c.get(Calendar.DAY_OF_MONTH);
                Data.Reminder best = null;
                int bestMinute = Integer.MAX_VALUE;
                for (Data.Reminder r : Data.REMINDERS) {
                    if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                        continue;
                    }
                    if (!reminderOn(r, y, m, d)) {
                        continue;
                    }
                    int minute = minuteOf(r.time);
                    // 今天已经过点的时段不算「即将触发」
                    if (i == 0 && minute <= nowMinute) {
                        continue;
                    }
                    if (minute < bestMinute) {
                        bestMinute = minute;
                        best = r;
                    }
                }
                if (best != null) {
                    return best;
                }
            }
            for (Data.Reminder r : Data.REMINDERS) {
                if (!r.title.startsWith(Data.BIRTH_PREFIX)) {
                    return r;
                }
            }
            return null;
        }

        private static int minuteOf(String time) {
            java.util.regex.Matcher mt = Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(time == null ? "" : time);
            if (!mt.find()) {
                return 0;
            }
            return Integer.parseInt(mt.group(1)) * 60 + Integer.parseInt(mt.group(2));
        }

        private List<Data.Member> membersWithBirthday() {
            List<Data.Member> list = new ArrayList<>();
            for (Data.Member m : Data.MEMBERS) {
                if (m.birth != null && m.birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
                    list.add(m);
                }
            }
            Collections.sort(list, (a, b) -> daysToBirthday(a) - daysToBirthday(b));
            return list;
        }

        private String birthMeta(Data.Member m) {
            int[] next = Data.nextBirthdayOf(m);
            if (next == null) {
                return "";
            }
            int days = daysFromToday(next);
            String left = days == 0 ? "今天生日" : "还有 " + days + " 天";
            // 农历生日：主显示农历原文，天数仍按折算后的公历算（闰月带「闰」）
            String when = m.isLunarBirth() ? "农历 " + m.lunarText() : next[1] + "月" + next[2] + "日";
            return when + " · " + left + " · 每年";
        }

        /** 折算后的下一次生日距今天几天（当天 = 0）。 */
        private static int daysFromToday(int[] next) {
            java.time.LocalDate today = java.time.LocalDate.now();
            java.time.LocalDate target = java.time.LocalDate.of(next[0], next[1], next[2]);
            return (int) java.time.temporal.ChronoUnit.DAYS.between(today, target);
        }

        private static int daysToBirthday(Data.Member m) {
            int[] next = Data.nextBirthdayOf(m);
            return next == null ? Integer.MAX_VALUE : daysFromToday(next);
        }

        /** 今年生日还没过就是今年，当天也算今年；2 月 29 日在平年钳到 2 月 28 日。 */
        private static Calendar nextBirthday(Calendar today, int m, int d) {
            Calendar c = (Calendar) today.clone();
            for (int i = 0; i < 2; i++) {
                c.set(Calendar.DAY_OF_MONTH, 1);
                c.set(Calendar.MONTH, m - 1);
                c.set(Calendar.DAY_OF_MONTH, Math.min(d, c.getActualMaximum(Calendar.DAY_OF_MONTH)));
                if (!c.before(today)) {
                    return c;
                }
                c.add(Calendar.YEAR, 1);
            }
            return c;
        }

        private String reminderTitle(Data.Reminder r) {
            return plainTitle(r.title);
        }

        private String reminderMeta(Data.Reminder r) {
            String date = datePart(r.date, 2) + "月" + datePart(r.date, 3) + "日";
            String clock = r.time == null || r.time.isEmpty() ? "" : " " + r.time;
            return date + clock + " · " + r.repeat + " · 本机提醒";
        }

        private LinearLayout billRow(final Data.Bill b) {
            LinearLayout row = Ui.row();
            // 行高按设计 54：图标 34 居中即上下各 10，内容列 40 居中即上下各 7（实测原先 61）。
            // 用最小高度而不是死高，账单名过长换行时不会把第二行裁掉
            row.setMinimumHeight(Ui.dp(54));
            LinearLayout col = Ui.col();
            LinearLayout nameRow = Ui.row();
            nameRow.addView(Ui.text(b.name, 13f, Ui.INK, true));
            final TextView status = Ui.smallPill(b.paid ? "已缴费" : b.status,
                    b.paid ? Ui.TINT_SAGE : (b.status.equals("出账中") ? Ui.TINT_WARM : Ui.TINT_SAND),
                    b.paid ? Ui.OK : Ui.INK2);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.leftMargin = Ui.dp(8);
            nameRow.addView(status, slp);
            col.addView(nameRow);
            TextView meta = Ui.text(b.due + " · " + b.days() + " · " + b.method, 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(meta);
            row.addView(col, Ui.weight(0, 1f));

            final TextView pay = Ui.ghost(b.paid ? "已缴费" : "去缴费");
            if (b.paid) {
                pay.setTextColor(Ui.OK);
            }
            Ui.tap(pay, v -> {
                if (b.paid) {
                    Overlay.confirm(act, "撤销「" + b.name + "」的缴费？", "撤销后这一笔会重新记入待缴。", "撤销", true, () -> {
                        b.paid = false;
                        Data.log(Data.ME.name, "撤销「" + b.name + "」缴费");
                        Store.save(act);
                        reload();
                    });
                    return;
                }
                pay.setText("处理中…");
                pay.setEnabled(false);
                pay.postDelayed(() -> {
                    b.paid = true;
                    b.status = "已缴费";
                    status.setText("已缴费");
                    status.setBackground(Ui.bg(Ui.TINT_SAGE, 8));
                    status.setTextColor(Ui.OK);
                    pay.setText("已缴费");
                    pay.setTextColor(Ui.OK);
                    pay.setBackground(Ui.bg(Ui.TINT_SAGE, 12));
                    pay.setEnabled(true);
                    Data.log(Data.ME.name, "标记「" + b.name + "」已缴费");
                    Store.save(act);
                    Overlay.toast(act, b.name + " 已记入本月缴费记录");
                }, 500L);
            });
            row.addView(pay);
            return row;
        }
    }

    public static class ReminderEdit extends Page {
        /** 吸底 CTA：48 高、底距 20；滚动区底部再留 32，保证最底部元素滚到底时不会被 CTA 盖住 */
        private static final int CTA_HEIGHT = 48;
        private static final int CTA_BOTTOM = 20;
        private static final int CTA_GAP = 32;

        private final Data.Reminder editing;
        private final Runnable after;
        private EditText titleInput;
        private EditText noteInput;
        private LinearLayout customBox;
        private LinearLayout titleBlock;
        private TextView errorText;
        private Segment segment;
        private TextView dateLabel;
        private TextView clockLabel;
        private FrameLayout memberAvatar;
        private TextView footerTip;
        private TextView memberValue;
        private String member = "";
        private int year = Data.year();
        private int month = Data.month();
        private int day = Data.day();
        private int hour = 9;
        private int minute = 0;

        public ReminderEdit(HomeActivity a, Data.Reminder editing, Runnable after) {
            super(a, editing == null ? "新增提醒" : "编辑提醒", "保存", null);
            this.editing = editing;
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(this::save);
            // 吸底 CTA 浮在正文上：滚动区底部留白 = CTA 高 + CTA 底距 + 间距，滚到底时最后一行也不会被 CTA 压住
            body.setPadding(Ui.dp(20), Ui.dp(6), Ui.dp(20), Ui.dp(CTA_HEIGHT + CTA_BOTTOM + CTA_GAP));
            addBottomCta();

            if (editing != null) {
                parse(editing.date, editing.time);
                member = editing.member == null ? "" : editing.member;
            }

            // 卡片 1：提醒事项 + 备注（提醒事项字段块整体描红是 D 屏错误态）
            LinearLayout card = Ui.cardTight(Ui.CARD_EDIT);
            titleBlock = Ui.col();
            titleBlock.addView(Ui.text("提醒事项", 10.5f, Ui.INK3, false));
            titleInput = inputField(editing == null ? "" : plainTitle(editing.title));
            titleInput.setHint("例如：续宽带年费");
            titleInput.setHintTextColor(Ui.INK3);
            titleBlock.addView(titleInput);
            card.addView(titleBlock);
            errorText = Ui.text("提醒事项不能为空", 11f, Ui.DANGER, false);
            errorText.setPadding(0, Ui.dp(6), 0, 0);
            errorText.setVisibility(View.GONE);
            card.addView(errorText);
            card.addView(Ui.divider());
            TextView noteLabel = Ui.text("备注", 10.5f, Ui.INK3, false);
            noteLabel.setPadding(0, Ui.dp(10), 0, 0);
            card.addView(noteLabel);
            noteInput = new EditText(Ui.ctx());
            noteInput.setHint("宽带账号、客服电话这类要一起想起来的信息");
            noteInput.setHintTextColor(Ui.INK3);
            noteInput.setTextColor(Ui.INK);
            noteInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            noteInput.setBackground(null);
            noteInput.setLineSpacing(Ui.dp(5), 1f);
            noteInput.setPadding(0, Ui.dp(8), 0, Ui.dp(6));
            noteInput.setMinLines(2);
            noteInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            if (editing != null) {
                noteInput.setText(editing.tail);
            }
            card.addView(noteInput);
            add(card, 4);

            // 卡片 2：日期 + 时间
            LinearLayout time = Ui.cardTight(Ui.CARD_EDIT);
            LinearLayout timeRow = Ui.row();
            timeRow.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            timeRow.addView(Ui.text("日期", 12.5f, Ui.INK3, false), Ui.weight(0, 1f));
            dateLabel = Ui.text(year + "年" + month + "月" + day + "日", 13.5f, Ui.INK, true);
            timeRow.addView(dateLabel);
            timeRow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(timeRow, v -> {
                new DatePickerDialog(act, (picker, y, m, d) -> {
                    year = y;
                    month = m + 1;
                    day = d;
                    dateLabel.setText(year + "年" + month + "月" + day + "日");
                }, year, month - 1, day).show();
            });
            time.addView(timeRow);
            time.addView(Ui.divider());
            LinearLayout clockRow = Ui.row();
            clockRow.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
            clockRow.addView(Ui.text("时间", 12.5f, Ui.INK3, false), Ui.weight(0, 1f));
            clockLabel = Ui.text(two(hour) + ":" + two(minute), 13.5f, Ui.INK, true);
            clockRow.addView(clockLabel);
            clockRow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(clockRow, v -> {
                new TimePickerDialog(act, (picker, h, m) -> {
                    hour = h;
                    minute = m;
                    clockLabel.setText(two(hour) + ":" + two(minute));
                }, hour, minute, true).show();
            });
            time.addView(clockRow);
            add(time, Ui.GAP_EDIT);

            // 卡片 3：重复规则（标题在卡内，4 段；自定义档固定只读「每 1 年」）
            LinearLayout repeat = Ui.cardTight(Ui.CARD_EDIT);
            repeat.addView(Ui.text("重复规则", 10.5f, Ui.INK3, false));
            segment = new Segment(Ui.ctx(), new String[]{"不重复", "每年", "每月", "自定义"},
                    editing == null ? 1 : editing.repeatIndex);
            LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            segLp.topMargin = Ui.dp(10);
            repeat.addView(segment, segLp);
            customBox = Ui.col();
            repeat.addView(customBox);
            add(repeat, Ui.GAP_EDIT);
            segment.onSelect(index -> renderCustom(index == 3));
            renderCustom(segment.selected() == 3);

            // 卡片 4：提醒方式——本机系统通知开关 + 提前提醒（只读）
            LinearLayout notify = Ui.cardTight(Ui.CARD_EDIT);
            notify.addView(switchRow("本机系统通知", Data.on("pushFamily", true), on -> {
                Data.set("pushFamily", on);
                Store.save(act);
            }));
            notify.addView(Ui.divider());
            TextView aheadLabel = Ui.text("提前提醒（只读）", 10.5f, Ui.INK3, false);
            aheadLabel.setPadding(0, Ui.dp(8), 0, 0);
            notify.addView(aheadLabel);
            LinearLayout aheadRow = Ui.row();
            aheadRow.setPadding(0, Ui.dp(8), 0, Ui.dp(2));
            aheadRow.setContentDescription("提前提醒");
            final TextView aheadValue = Ui.text("按系统设置：" + AHEAD[Data.num("ahead", 2)], 13f, Ui.INK, false);
            aheadRow.addView(aheadValue, Ui.weight(0, 1f));
            aheadRow.addView(Ui.text("设置 → 提醒设置", 11f, Ui.INK3, false));
            // 只读：不给开关；点行进提醒设置，改完只刷新这行文案，不重建页面（避免丢掉已输入内容）
            Ui.tap(aheadRow, v -> act.push(new Notice(act, () ->
                    aheadValue.setText("按系统设置：" + AHEAD[Data.num("ahead", 2)]))));
            notify.addView(aheadRow);
            add(notify, Ui.GAP_EDIT);

            // 卡片 5：关联成员
            LinearLayout memberCard = Ui.cardTight(Ui.CARD_EDIT);
            LinearLayout memberRow = Ui.row();
            memberRow.setPadding(0, Ui.dp(2), 0, Ui.dp(2));
            memberRow.setContentDescription("关联成员");
            memberAvatar = new FrameLayout(Ui.ctx());
            memberAvatar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(34), Ui.dp(34)));
            renderMemberAvatar();
            memberRow.addView(memberAvatar);
            LinearLayout mcol = Ui.col();
            mcol.addView(Ui.text("关联成员", 10.5f, Ui.INK3, false));
            memberValue = Ui.text(memberText(), 13f, member.isEmpty() ? Ui.INK3 : Ui.INK, true);
            memberValue.setPadding(0, Ui.dp(3), 0, 0);
            mcol.addView(memberValue);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mlp.leftMargin = Ui.dp(12);
            memberRow.addView(mcol, mlp);
            memberRow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(memberRow, v -> pickMember());
            memberCard.addView(memberRow);
            add(memberCard, Ui.GAP_EDIT);

            footerTip = Ui.text("提前天数按系统设置统一生效，不随单条提醒变化。", 10.5f, Ui.INK3, false);
            footerTip.setLineSpacing(Ui.dp(3), 1f);
            add(footerTip, 8);

            if (editing != null) {
                TextView del = Ui.ghost("删除这条提醒");
                del.setTextColor(Ui.DANGER);
                del.setGravity(Gravity.CENTER);
                Ui.tap(del, v -> {
                    Overlay.confirm(act, "删除「" + plainTitle(editing.title) + "」？", "删掉后不会再提醒。", "删除", true, () -> {
                        Data.REMINDERS.remove(editing);
                        Data.log(Data.ME.name, "删除提醒「" + plainTitle(editing.title) + "」");
                        Store.save(act);
                        // P2-1：删掉就要立刻作废排期，别让已经排好的旧闹钟再响
                        Notify.reschedule(act);
                        if (after != null) {
                            after.run();
                        }
                        act.pop();
                        Overlay.toast(act, "提醒已删除");
                    });
                });
                add(del, 12);
            }
        }

        /** 吸底「保存提醒」CTA：48 高 / r14 / 橙底白字，与页头「保存」同动作；编辑页不显示一级导航。 */
        private void addBottomCta() {
            TextView cta = Ui.text("保存提醒", 13f, 0xFFFFFFFF, true);
            cta.setGravity(Gravity.CENTER);
            cta.setContentDescription("保存提醒");
            cta.setBackground(Ui.bg(Ui.BRAND, 14));
            Ui.tap(cta, v -> save());
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(48));
            lp.gravity = Gravity.BOTTOM;
            lp.leftMargin = Ui.dp(20);
            lp.rightMargin = Ui.dp(20);
            lp.bottomMargin = Ui.dp(20);
            addView(cta, lp);
        }

        private String memberText() {
            if (member.isEmpty()) {
                return "未关联";
            }
            for (Data.Member m : Data.MEMBERS) {
                if (m.name.equals(member)) {
                    return m.name + " · " + m.role;
                }
            }
            return member;
        }

        private void renderMemberAvatar() {
            memberAvatar.removeAllViews();
            TextView head = Ui.initials(member.isEmpty() ? "?" : member, 34);
            memberAvatar.addView(head, new FrameLayout.LayoutParams(Ui.dp(34), Ui.dp(34)));
        }

        private void pickMember() {
            if (Data.MEMBERS.isEmpty()) {
                Overlay.toast(act, "还没有家庭成员，先去成员页添加");
                return;
            }
            final String[] labels = new String[Data.MEMBERS.size() + 1];
            labels[0] = "不关联";
            for (int i = 0; i < Data.MEMBERS.size(); i++) {
                Data.Member m = Data.MEMBERS.get(i);
                labels[i + 1] = m.name + " · " + m.role;
            }
            Overlay.sheet(act, "关联成员", labels, null, index -> {
                member = index == 0 ? "" : Data.MEMBERS.get(index - 1).name;
                renderMemberAvatar();
                memberValue.setText(memberText());
                memberValue.setTextColor(member.isEmpty() ? Ui.INK3 : Ui.INK);
            });
        }

        private void showTitleError() {
            titleBlock.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
            titleBlock.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
            errorText.setVisibility(View.VISIBLE);
            // D 屏：错误态下页尾说明不显示，但保留占位（INVISIBLE），避免说明消失时下方元素跳动
            footerTip.setVisibility(View.INVISIBLE);
            titleInput.requestFocus();
            // D 屏：toast 底距按 CTA 顶 776 + 20 间隔（844-756=88）
            Overlay.toast(act, "提醒事项不能为空", Ui.dp(88));
        }

        private void clearTitleError() {
            titleBlock.setBackground(null);
            titleBlock.setPadding(0, 0, 0, 0);
            errorText.setVisibility(View.GONE);
            footerTip.setVisibility(View.VISIBLE);
        }

        private void parse(String date, String time) {
            Matcher dm = Pattern.compile("(?:(\\d{4})年)?(\\d{1,2})月(\\d{1,2})日").matcher(date == null ? "" : date);
            if (dm.find()) {
                year = dm.group(1) == null ? Data.year() : Integer.parseInt(dm.group(1));
                month = Integer.parseInt(dm.group(2));
                day = Integer.parseInt(dm.group(3));
            }
            Matcher tm = Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(time == null ? "" : time);
            if (tm.find()) {
                hour = Integer.parseInt(tm.group(1));
                minute = Integer.parseInt(tm.group(2));
            }
        }

        private EditText inputField(String value) {
            EditText e = new EditText(Ui.ctx());
            e.setText(value);
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            e.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            e.setBackground(null);
            e.setPadding(0, Ui.dp(8), 0, Ui.dp(6));
            e.setSingleLine(true);
            return e;
        }

        private void renderCustom(boolean show) {
            customBox.removeAllViews();
            if (!show) {
                return;
            }
            // 自定义档固定只读「每 1 年」：不新增选择器，打点按每年展开
            customBox.addView(Ui.kvRow("重复间隔", "每 1 年"));
        }

        private void save() {
            String text = titleInput.getText().toString().trim();
            if (text.isEmpty()) {
                showTitleError();
                return;
            }
            clearTitleError();
            String[] repeats = {"不重复", "每年", "每月", "自定义"};
            String when = when(year, month, day, hour, minute);
            String date = year + "年" + month + "月" + day + "日";
            String clock = two(hour) + ":" + two(minute);
            String tail = noteInput.getText().toString().trim();
            String note = when + " · " + repeats[segment.selected()] + " · " + (Data.on("pushFamily", true) ? "本机提醒（同一设备）" : "只提醒我") + (tail.isEmpty() ? "" : " · " + tail);
            if (editing == null) {
                Data.Reminder r = new Data.Reminder("自定义提醒 · " + text, note, when, repeats[segment.selected()], segment.selected());
                r.id = Data.nextReminderId();
                r.date = date;
                r.time = clock;
                r.tail = tail;
                r.member = member;
                Data.REMINDERS.add(0, r);
            } else {
                editing.title = "自定义提醒 · " + text;
                editing.note = note;
                editing.tail = tail;
                editing.when = when;
                editing.date = date;
                editing.time = clock;
                editing.repeat = repeats[segment.selected()];
                editing.repeatIndex = segment.selected();
                editing.member = member;
            }
            Data.log(Data.ME.name, (editing == null ? "新增" : "修改") + "提醒「" + text + "」");
            Store.save(act);
            // 新增/修改后立即重排，不用等下一次 onPause，否则刚建的提醒要退到后台才生效
            Notify.reschedule(act);
            // B5d：首装空档案首次进入不会问权限；第一条提醒保存后补问一次（只主动问一次）
            Notify.askAfterSave(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "提醒已保存 · " + date + " " + clock);
        }
    }

    public static class Notice extends Page {
        private final Runnable after;

        public Notice(HomeActivity a, Runnable after) {
            super(a, "提醒设置", null, null);
            this.after = after;
        }

        @Override
        protected void build() {
            add(Ui.section("提前提醒", null), 2);
            Segment seg = new Segment(Ui.ctx(), AHEAD, Data.num("ahead", 2));
            add(seg, 2);
            seg.onSelect(index -> {
                Data.set("ahead", index);
                Store.save(act);
                Overlay.toast(act, "默认" + AHEAD[index] + "提醒");
                if (after != null) {
                    after.run();
                }
            });

            add(Ui.section("提醒方式", null), 10);
            LinearLayout push = Ui.card();
            // 只有本机系统通知这一条真链路；原来那两个第三方渠道开关没有任何发送实现，B6 已删除
            push.addView(switchRow("本机系统通知", Data.on("pushFamily", true), on -> {
                Data.set("pushFamily", on);
                Store.save(act);
            }));
            TextView pushHint = Ui.text("提醒只在这台设备上弹系统通知（App 不联网、不跨设备）；"
                    + "关闭后提醒仍在列表里，正文不再注明「本机提醒（同一设备）」。", 11f, Ui.INK3, false);
            pushHint.setLineSpacing(Ui.dp(4), 1f);
            pushHint.setPadding(0, Ui.dp(6), 0, 0);
            push.addView(pushHint);
            add(push);

            add(Ui.section("按账单设置", null), 10);
            final LinearLayout per = Ui.card();
            per.addView(switchRow("按账单单独设置", Data.on("perBill", false), on -> {
                Data.set("perBill", on);
                Store.save(act);
                reload();
            }));
            TextView hint = Ui.text(Data.on("perBill", false) ? "已开启：每笔账单可在到期列表里点「去缴费」时单独调整。" : "开启后每笔账单可单独设提前天数与提醒范围。", 11f, Ui.INK3, false);
            hint.setLineSpacing(Ui.dp(4), 1f);
            hint.setPadding(0, Ui.dp(8), 0, 0);
            per.addView(hint);
            add(per);
        }
    }

    /** 新增账单：账单名 + 每月到期日 + 缴费方式，保存后回到提醒页并立刻参与即将到期计算。 */
    public static class BillEdit extends Page {
        private EditText nameInput;
        private TextView dateLabel;
        private int day = Data.day();

        public BillEdit(HomeActivity a) {
            super(a, "新增账单", "保存", null);
        }

        @Override
        protected void build() {
            setRightAction(this::save);

            LinearLayout card = Ui.card();
            card.addView(Ui.text("账单名称", 10.5f, Ui.INK3, false));
            nameInput = new EditText(Ui.ctx());
            nameInput.setHint("例如：物业费");
            nameInput.setHintTextColor(Ui.INK3);
            nameInput.setTextColor(Ui.INK);
            nameInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            nameInput.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            nameInput.setBackground(null);
            nameInput.setPadding(0, Ui.dp(8), 0, Ui.dp(6));
            nameInput.setSingleLine(true);
            card.addView(nameInput);
            add(card, 4);

            add(Ui.section("到期日", null), 8);
            LinearLayout due = Ui.card();
            LinearLayout dueRow = Ui.row();
            dueRow.addView(Ui.text("每月", 12.5f, Ui.INK3, false), Ui.weight(0, 1f));
            dateLabel = Ui.text(day + " 日", 13.5f, Ui.INK, true);
            dueRow.addView(dateLabel);
            dueRow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(dueRow, v -> new DatePickerDialog(act, (picker, y, m, d) -> {
                day = d;
                dateLabel.setText(day + " 日");
            }, Data.year(), Data.month() - 1, day).show());
            due.addView(dueRow);
            due.addView(Ui.divider());
            due.addView(switchRow("同时在日历上标出", Data.on("billCal", true), on -> {
                Data.set("billCal", on);
                Store.save(act);
            }));
            add(due);

            add(Ui.section("缴费方式", null), 8);
            final LinearLayout method = Ui.card();
            final TextView methodLabel = Ui.text("微信自动扣款", 13.5f, Ui.INK, true);
            LinearLayout mRow = Ui.row();
            mRow.addView(Ui.text("扣款渠道", 12.5f, Ui.INK3, false), Ui.weight(0, 1f));
            mRow.addView(methodLabel);
            mRow.addView(Ui.icon("chev", 14, Ui.INK3));
            final String[] METHODS = {"微信自动扣款", "支付宝自动扣款", "银行卡代扣", "手动缴费"};
            Ui.tap(mRow, v -> Overlay.sheet(act, "选择缴费方式", METHODS, null, index -> {
                methodLabel.setText(METHODS[index]);
            }));
            method.addView(mRow);
            add(method);

            TextView tip = Ui.text("账单会按月重复，到期前会按「提醒设置」里的提前天数提示。", 11f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(4), 1f);
            tip.setPadding(0, Ui.dp(10), 0, 0);
            add(tip);
        }

        private void save() {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                Overlay.toast(act, "账单名称不能为空");
                nameInput.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
                return;
            }
            for (Data.Bill b : Data.BILLS) {
                if (b.name.equals(name)) {
                    Overlay.toast(act, "已经有一笔叫「" + name + "」的账单了");
                    return;
                }
            }
            String due = "每月 " + day + " 日";
            Data.Bill b = new Data.Bill(name, "待缴费", due, day, "微信自动扣款");
            Data.BILLS.add(b);
            Data.log(Data.ME.name, "新增账单「" + name + "」");
            Store.save(act);
            act.pop();
            Overlay.toast(act, "已添加「" + name + "」· " + b.days());
        }
    }
}
