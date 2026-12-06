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
import com.home.assistant.data.Lunar;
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
import java.util.List;
import java.util.Locale;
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
        private TextView dayTitle;
        private TextView dayCount;
        private LinearLayout dayList;
        private LinearLayout upList;

        public Reminders(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();

            buildHead();

            // 页头到第一张卡留 4，之后列表卡间距统一 10（--space-gap-list）
            float gap = 4;
            if (!Notify.allowed(act)) {
                add(notifyCard(), gap);
                gap = Ui.GAP_LIST;
            }
            add(calendarCard(), gap);

            // 日历下方两块：当日提醒（随选中日）→ 未来提醒（7 天窗口）
            add(dayCard(), Ui.GAP_LIST);
            add(upcomingCard(), Ui.GAP_LIST);
            renderDay();
            renderUpcoming();
        }

        /** 「提前 N 天」的 N（按 AHEAD 下标映射成天数：当天/1/3/7）。 */
        private static int aheadDays() {
            int idx = Data.num("ahead", 2);
            switch (idx) {
                case 1: return 1;
                case 2: return 3;
                case 3: return 7;
                default: return 0;
            }
        }

        private LinearLayout dayCard() {
            LinearLayout card = Ui.cardTight(Ui.CARD_TIGHT);
            LinearLayout head = Ui.row();
            head.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40)));
            dayTitle = Ui.text("今天", 13f, Ui.INK2, true);
            head.addView(dayTitle);
            head.addView(Ui.spacer());
            dayCount = Ui.text("", 11f, Ui.INK3, false);
            head.addView(dayCount);
            card.addView(head);
            dayList = Ui.col();
            card.addView(dayList);
            return card;
        }

        private LinearLayout upcomingCard() {
            LinearLayout card = Ui.cardTight(Ui.CARD_TIGHT);
            LinearLayout head = Ui.row();
            head.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40)));
            head.addView(Ui.text("未来提醒", 13f, Ui.INK2, true));
            head.addView(Ui.spacer());
            head.addView(Ui.text("7 天", 11f, Ui.INK3, false));
            card.addView(head);
            upList = Ui.col();
            card.addView(upList);
            return card;
        }

        /** 某天的标题：今天 → 「今天」；其它 → 「12 月 8 日 · 周二」。 */
        private String dateTitle(int y, int m, int d) {
            if (y == Data.year() && m == Data.month() && d == Data.day()) {
                return "今天";
            }
            Calendar c = Calendar.getInstance();
            c.set(y, m - 1, d);
            String[] weeks = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
            return m + " 月 " + d + " 日 · " + weeks[c.get(Calendar.DAY_OF_WEEK) - 1];
        }

        /** 该成员在 year 年的生日公历 [y,m,d]（农历折算 / 公历月末钳制）；无生日返回 null。 */
        private int[] birthdayInYear(Data.Member m, int y) {
            int[] l = m.lunarParts();
            if (l != null) {
                // fold 第 3 参数是农历年：农历 11/12 月生日公历会落到次年 1/2 月，
                // 只按太阳年 y 去 fold 会错到再下一年。试 lunarY-1 和 lunarY，取太阳年 == y 那次。
                int[] a = Lunar.fold(l[0], l[1], y - 1);
                if (a != null && a[0] == y) {
                    return a;
                }
                int[] b = Lunar.fold(l[0], l[1], y);
                if (b != null && b[0] == y) {
                    return b;
                }
                return null;
            }
            if (m.birth == null || !m.birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return null;
            }
            int bm = Integer.parseInt(m.birth.substring(5, 7));
            int bd = Integer.parseInt(m.birth.substring(8, 10));
            int max = java.time.YearMonth.of(y, bm).lengthOfMonth();
            return new int[]{y, bm, Math.min(bd, max)};
        }

        /** 该日历日是否有生日相关事件（当天生日 + 提前 N 天那条），用于打点。 */
        private boolean hasBirthday(int y, int m, int d) {
            int ahead = aheadDays();
            for (Data.Member mem : Data.MEMBERS) {
                int[] bd = birthdayInYear(mem, y);
                if (bd != null && bd[1] == m && bd[2] == d) {
                    return true;
                }
                if (ahead > 0) {
                    for (int by : new int[]{y, y + 1}) {
                        int[] b = birthdayInYear(mem, by);
                        if (b == null) {
                            continue;
                        }
                        java.time.LocalDate bday = java.time.LocalDate.of(b[0], b[1], b[2]);
                        java.time.LocalDate ad = bday.minusDays(ahead);
                        if (ad.getYear() == y && ad.getMonthValue() == m && ad.getDayOfMonth() == d) {
                            return true;
                        }
                    }
                }
            }
            return false;
        }

        /** 某天的所有展示行：自定义提醒（时间升序）+ 当天生日 + 提前提醒。 */
        private List<View> rowsForDay(int y, int m, int d) {
            List<View> rows = new ArrayList<>();
            List<Data.Reminder> rems = new ArrayList<>();
            for (Data.Reminder r : Data.REMINDERS) {
                if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                    continue;
                }
                if (reminderOn(r, y, m, d)) {
                    rems.add(r);
                }
            }
            Collections.sort(rems, (a, b) -> minuteOf(a.time) - minuteOf(b.time));
            for (Data.Reminder r : rems) {
                rows.add(reminderRow(r));
            }
            addBirthdayRows(y, m, d, rows);
            return rows;
        }

        private void addBirthdayRows(int y, int m, int d, List<View> rows) {
            int ahead = aheadDays();
            for (Data.Member mem : Data.MEMBERS) {
                int[] bd = birthdayInYear(mem, y);
                if (bd != null && bd[1] == m && bd[2] == d) {
                    rows.add(birthdayRow(mem, mem.name + " · " + mem.age()));
                    continue; // 当天只显示生日，不再重复显示「提前 N 天」
                }
                if (ahead > 0) {
                    for (int by : new int[]{y, y + 1}) {
                        int[] b = birthdayInYear(mem, by);
                        if (b == null) {
                            continue;
                        }
                        java.time.LocalDate bday = java.time.LocalDate.of(b[0], b[1], b[2]);
                        java.time.LocalDate ad = bday.minusDays(ahead);
                        if (ad.getYear() == y && ad.getMonthValue() == m && ad.getDayOfMonth() == d) {
                            rows.add(birthdayRow(mem, mem.name + " 生日（" + AHEAD[Data.num("ahead", 2)] + "）"));
                            break;
                        }
                    }
                }
            }
        }

        private LinearLayout reminderRow(final Data.Reminder r) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(56));
            TextView time = Ui.text(r.time == null || r.time.isEmpty() ? "--:--" : r.time, 12f, Ui.INK, true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(Ui.dp(48), ViewGroup.LayoutParams.WRAP_CONTENT);
            row.addView(time, tlp);
            LinearLayout col = Ui.col();
            TextView t = Ui.text(reminderTitle(r), 13f, Ui.INK, true);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(t);
            TextView meta = Ui.text(reminderMeta(r), 10.5f, Ui.INK3, false);
            meta.setSingleLine(true);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            meta.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(row, v -> act.push(new ReminderEdit(act, r, this::reload)));
            return row;
        }

        private LinearLayout birthdayRow(final Data.Member m, String label) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(56));
            row.addView(Ui.smallPill("生日", Ui.TINT_WARM, Ui.BRAND));
            LinearLayout col = Ui.col();
            TextView t = Ui.text(label, 13f, Ui.INK, true);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(t);
            TextView meta = Ui.text(birthdayMeta(m), 10.5f, Ui.INK3, false);
            meta.setSingleLine(true);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            meta.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(8);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(row, v -> act.push(new MemberPages.MemberDetail(act, m)));
            return row;
        }

        private String birthdayMeta(Data.Member m) {
            if (m.isLunarBirth()) {
                return "农历 " + m.lunarText();
            }
            if (m.birth == null || m.birth.length() < 10) {
                return "";
            }
            int bm = Integer.parseInt(m.birth.substring(5, 7));
            int bd = Integer.parseInt(m.birth.substring(8, 10));
            return "公历 " + bm + "月" + bd + "日";
        }

        private void renderDay() {
            dayList.removeAllViews();
            List<View> rows = rowsForDay(year, month, selectedDay);
            dayTitle.setText(dateTitle(year, month, selectedDay));
            dayCount.setText(rows.isEmpty() ? "" : rows.size() + " 条");
            if (rows.isEmpty()) {
                TextView empty = Ui.text("这一天没有提醒", 12f, Ui.INK3, false);
                empty.setGravity(Gravity.CENTER);
                dayList.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(96)));
                return;
            }
            for (int i = 0; i < rows.size(); i++) {
                dayList.addView(rows.get(i));
                if (i < rows.size() - 1) {
                    dayList.addView(Ui.divider());
                }
            }
        }

        private void renderUpcoming() {
            upList.removeAllViews();
            java.time.LocalDate sel = java.time.LocalDate.of(year, month, selectedDay);
            // 先收集 7 天里每天的行，再按「先按天截 3、再累计取 20」渲染，溢出数算得准
            List<java.time.LocalDate> days = new ArrayList<>();
            List<List<View>> dayRows = new ArrayList<>();
            int totalAll = 0;
            for (int i = 1; i <= 7; i++) {
                java.time.LocalDate dt = sel.plusDays(i);
                List<View> rows = rowsForDay(dt.getYear(), dt.getMonthValue(), dt.getDayOfMonth());
                if (rows.isEmpty()) {
                    continue;
                }
                days.add(dt);
                dayRows.add(rows);
                totalAll += rows.size();
            }
            if (totalAll == 0) {
                TextView empty = Ui.text("接下来 7 天没有提醒", 12f, Ui.INK3, false);
                empty.setGravity(Gravity.CENTER);
                upList.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(96)));
                return;
            }
            int shown = 0;
            int perDayHidden = 0;
            for (int gi = 0; gi < days.size(); gi++) {
                final java.time.LocalDate dt = days.get(gi);
                List<View> rows = dayRows.get(gi);
                TextView sub = Ui.text(dateTitle(dt.getYear(), dt.getMonthValue(), dt.getDayOfMonth()), 10.5f, Ui.INK3, false);
                sub.setPadding(0, Ui.dp(12), 0, Ui.dp(6));
                upList.addView(sub);
                int perDay = Math.min(3, rows.size());
                int dayShown = 0;
                for (int k = 0; k < perDay; k++) {
                    if (shown >= 20) {
                        break;
                    }
                    // 分割线只在「上一行已加、这一行真要加」时补，避免 20 上限截断留下悬空分割线
                    if (dayShown > 0) {
                        upList.addView(Ui.divider());
                    }
                    upList.addView(rows.get(k));
                    shown++;
                    dayShown++;
                }
                // 该日超过 3 条且还没触 20 上限：显示「还有 X 条」（X 计入 perDayHidden，避免与整卡溢出重复计）
                if (shown < 20 && rows.size() > 3) {
                    int more = rows.size() - 3;
                    perDayHidden += more;
                    TextView moreView = Ui.text("还有 " + more + " 条", 11f, Ui.BRAND, true);
                    moreView.setPadding(0, Ui.dp(6), 0, 0);
                    Ui.tap(moreView, v -> goTo(dt));
                    upList.addView(moreView);
                }
                if (shown >= 20) {
                    break;
                }
            }
            // N = 总条数 − 已显示 − 各日「还有 X 条」之和（避免重复计）
            int hidden = totalAll - shown - perDayHidden;
            if (hidden > 0) {
                TextView more = Ui.text("还有 " + hidden + " 条未显示", 11f, Ui.INK3, false);
                more.setPadding(0, Ui.dp(8), 0, 0);
                upList.addView(more);
            }
        }

        /** 把选中日切到某天（跨月一起跳），重渲染月历与两个组件。 */
        private void goTo(java.time.LocalDate dt) {
            year = dt.getYear();
            month = dt.getMonthValue();
            selectedDay = dt.getDayOfMonth();
            monthLabel.setText(year + "年" + month + "月");
            renderCalendar();
            renderDay();
            renderUpcoming();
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
            renderDay();
            renderUpcoming();
            scroll.scrollTo(0, 0);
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
                        renderDay();
                        renderUpcoming();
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
            for (Data.Reminder r : Data.REMINDERS) {
                if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                    continue;
                }
                if (reminderOn(r, year, month, day)) {
                    return true;
                }
            }
            return hasBirthday(year, month, day);
        }

        private void selectDay(int day) {
            selectedDay = day;
            renderCalendar();
            renderDay();
            renderUpcoming();
        }



        private static int minuteOf(String time) {
            java.util.regex.Matcher mt = Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(time == null ? "" : time);
            if (!mt.find()) {
                return 0;
            }
            return Integer.parseInt(mt.group(1)) * 60 + Integer.parseInt(mt.group(2));
        }


        private String reminderTitle(Data.Reminder r) {
            return plainTitle(r.title);
        }

        private String reminderMeta(Data.Reminder r) {
            String date = datePart(r.date, 2) + "月" + datePart(r.date, 3) + "日";
            String clock = r.time == null || r.time.isEmpty() ? "" : " " + r.time;
            return date + clock + " · " + r.repeat + " · 本机提醒";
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


}
