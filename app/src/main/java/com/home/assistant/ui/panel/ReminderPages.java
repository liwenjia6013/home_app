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
import com.home.assistant.data.SyncTombstones;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Ui;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ReminderPages {

    private ReminderPages() {
    }

    /** 「自定义提醒 · 」是内部前缀（识别/去重用），凡是展示给用户的地方一律去掉。 */
    static String plainTitle(String title) {
        String t = title == null ? "" : title;
        String prefix = "自定义提醒 · ";
        return t.startsWith(prefix) ? t.substring(prefix.length()) : t;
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
        private Segment upcomingSeg;
        private int upcomingMode = 0;
        private boolean multi;
        private final java.util.Set<Data.Reminder> sel = new java.util.HashSet<>();
        private LinearLayout selBar;
        private TextView selCount;

        public Reminders(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();
            upcomingMode = Math.max(0, Math.min(1, Data.num("upcomingMode", 0)));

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
            selBar = Ui.col();
            renderSelBar();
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
            upcomingSeg = new Segment(Ui.ctx(), new String[]{"未来 7 天", "全部"}, upcomingMode);
            head.addView(upcomingSeg, new LinearLayout.LayoutParams(Ui.dp(150), Ui.dp(40)));
            card.addView(head);
            upList = Ui.col();
            card.addView(upList);
            upcomingSeg.onSelect(idx -> {
                upcomingMode = idx;
                Data.set("upcomingMode", idx);
                Store.save(act);
                renderUpcoming();
            });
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

        /** 该日历日是否有生日相关事件（只在生日当天打点），用于日历打点。 */
        private boolean hasBirthday(int y, int m, int d) {
            for (Data.Member mem : Data.MEMBERS) {
                int[] bd = birthdayInYear(mem, y);
                if (bd != null && bd[1] == m && bd[2] == d) {
                    return true;
                }
            }
            return false;
        }

        /** 某天的所有展示行：自定义提醒（时间升序）+ 当天生日（生日排最后）。不再有「提前 N 天」单独行。 */
        private List<View> rowsForDay(int y, int m, int d) {
            List<View> rows = new ArrayList<>();
            List<Data.Reminder> rems = new ArrayList<>();
            for (Data.Reminder r : Data.REMINDERS) {
                if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                    continue;
                }
                if (Data.firesOn(r, y, m, d)) {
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
            for (Data.Member mem : Data.MEMBERS) {
                int[] bd = birthdayInYear(mem, y);
                if (bd != null && bd[1] == m && bd[2] == d) {
                    rows.add(birthdayRow(mem, birthdayLabel(mem)));
                }
            }
        }

        /** 生日行的标题：即将到来的周岁（29 岁 → 「李四 · 30 岁生日」）。 */
        private String birthdayLabel(Data.Member m) {
            int age = Data.nextAge(m);
            return m.name + (age >= 0 ? " · " + age + " 岁生日" : " 生日");
        }

        private LinearLayout reminderRow(final Data.Reminder r) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(56));
            row.setPadding(0, 0, Ui.dp(Ui.LIST_RIGHT_PAD), 0);   // 右元素（chev/勾选圈）右边距统一 12
            TextView time = Ui.text(r.time == null || r.time.isEmpty() ? "--:--" : r.time, 12f, Ui.INK, true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(Ui.dp(Ui.LIST_COL1_W), ViewGroup.LayoutParams.WRAP_CONTENT);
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
            lp.leftMargin = Ui.dp(Ui.LIST_COL_GAP);   // 首列 48 + 间距 12 → 标题起点 x=72
            row.addView(col, lp);
            if (multi) {
                row.setBackground(Ui.bg(sel.contains(r) ? 0xFFFBEBE4 : 0x00000000, 8));
                row.addView(checkCircleRem(r));
                Ui.tap(row, v -> toggleSelRem(r));
            } else {
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> act.push(new ReminderEdit(act, r, this::reload)));
                row.setOnLongClickListener(v -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    enterMultiRem(r);
                    return true;
                });
            }
            return row;
        }

        /** 提醒行 22 勾选圈。 */
        private TextView checkCircleRem(Data.Reminder r) {
            TextView c = Ui.text(sel.contains(r) ? "✓" : "", 12f, 0xFFFFFFFF, true);
            c.setGravity(Gravity.CENTER);
            c.setBackground(sel.contains(r) ? Ui.bg(Ui.BRAND, 11) : Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22));
            clp.rightMargin = Ui.dp(Ui.LIST_CHECK_VISUAL_INSET);   // 圈加右缩 5dp，使可见右缘与 chev 对齐（chev 斜线内缩约 4dp）
            c.setLayoutParams(clp);
            return c;
        }

        private void toggleSelRem(Data.Reminder r) {
            if (sel.contains(r)) {
                sel.remove(r);
            } else {
                sel.add(r);
            }
            renderDay();
            renderUpcoming();
            renderSelBar();
        }

        private void enterMultiRem(Data.Reminder r) {
            multi = true;
            sel.clear();
            sel.add(r);
            renderDay();
            renderUpcoming();
            renderSelBar();
        }

        private void exitMultiRem() {
            multi = false;
            sel.clear();
            renderDay();
            renderUpcoming();
            renderSelBar();
        }

        /** 浮条：取消 / 已选 N 项 / 全选 / 删除。 */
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
            bar.setBackground(Ui.bg(Ui.CARD, 16));
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(350), Ui.dp(56)));
            TextView cancel = Ui.text("取消", 12f, Ui.BRAND, true);
            Ui.tap(cancel, v -> exitMultiRem());
            bar.addView(cancel);
            bar.addView(new View(Ui.ctx()), new LinearLayout.LayoutParams(Ui.dp(26), 1));
            selCount = Ui.text("已选 " + sel.size() + " 项", 12f, Ui.INK, false);
            bar.addView(selCount, Ui.weight(0, 1f));
            java.util.List<Data.Reminder> visible = allVisibleReminders();
            boolean all = visible.size() > 0 && sel.containsAll(visible);
            TextView allBtn = Ui.text(all ? "全不选" : "全选", 12f, Ui.BRAND, true);
            Ui.tap(allBtn, v -> {
                if (all) {
                    sel.clear();
                } else {
                    sel.addAll(visible);
                }
                renderDay();
                renderUpcoming();
                renderSelBar();
            });
            bar.addView(allBtn);
            TextView delBtn = Ui.text("删除", 12f, sel.isEmpty() ? Ui.INK3 : Ui.DANGER, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(16);
            Ui.tap(delBtn, v -> {
                if (sel.isEmpty()) {
                    return;
                }
                Overlay.confirm(act, "删除选中的 " + sel.size() + " 条提醒？", "删除后不会再提醒，删了找不回。", "删除", true, () -> {
                    int cnt = sel.size();
                    for (Data.Reminder r : sel) {
                        Data.REMINDERS.remove(r);
                        SyncTombstones.mark(act, SyncTombstones.CAT_REMINDERS, SyncTombstones.reminderClientId(r), r.cloudId);
                    }
                    Data.log(Data.ME.name, "删除 " + cnt + " 条提醒");
                    Store.save(act);
                    Notify.reschedule(act);
                    exitMultiRem();
                    Overlay.toast(act, "已删除 " + cnt + " 条");
                });
            });
            bar.addView(delBtn, dlp);
            selBar.setGravity(Gravity.CENTER_HORIZONTAL);
            selBar.addView(bar);
            setBottomBar(selBar);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) selBar.getLayoutParams();
            if (lp != null) {
                lp.bottomMargin = Ui.dp(com.home.assistant.ui.activity.HomeActivity.NAV_HEIGHT_DP + com.home.assistant.ui.activity.HomeActivity.NAV_BOTTOM_MARGIN_DP + 12);   // Tab 页浮条在导航上方
            }
        }

        /** 全选范围跟随当前模式：今天卡（选中日）+ 未来卡（7 天窗口 / 全部）。 */
        private java.util.List<Data.Reminder> allVisibleReminders() {
            java.util.LinkedHashSet<Data.Reminder> out = new java.util.LinkedHashSet<>();
            // 今天卡：选中日
            for (Data.Reminder r : Data.REMINDERS) {
                if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                    continue;
                }
                if (Data.firesOn(r, year, month, selectedDay)) {
                    out.add(r);
                }
            }
            java.time.LocalDate today = java.time.LocalDate.of(Data.year(), Data.month(), Data.day());
            if (upcomingMode == 1) {
                // 全部：明天起每条下一次出现
                java.time.LocalDate tomorrow = today.plusDays(1);
                for (Data.Reminder r : Data.REMINDERS) {
                    if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                        continue;
                    }
                    if (Data.nextFireDate(r, tomorrow) != null) {
                        out.add(r);
                    }
                }
            } else {
                // 未来 7 天：今天 +1..+7（含第 7 天）
                for (int i = 1; i <= 7; i++) {
                    java.time.LocalDate dt = today.plusDays(i);
                    for (Data.Reminder r : Data.REMINDERS) {
                        if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                            continue;
                        }
                        if (Data.firesOn(r, dt.getYear(), dt.getMonthValue(), dt.getDayOfMonth())) {
                            out.add(r);
                        }
                    }
                }
            }
            return new java.util.ArrayList<>(out);
        }

        private LinearLayout birthdayRow(final Data.Member m, String label) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(56));
            row.setPadding(0, 0, Ui.dp(Ui.LIST_RIGHT_PAD), 0);   // 右元素右边距统一 12
            // 首列固定 48，生日标签左对齐（与提醒时间列同宽，标题起点一致）
            LinearLayout tagCol = Ui.row();
            tagCol.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(Ui.LIST_COL1_W), ViewGroup.LayoutParams.WRAP_CONTENT));
            tagCol.addView(Ui.smallPill("生日", Ui.TINT_WARM, Ui.BRAND));
            row.addView(tagCol);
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
            lp.leftMargin = Ui.dp(Ui.LIST_COL_GAP);   // 与提醒行同：标题起点 x=72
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

        @Override
        public boolean onBackPressed() {
            if (multi) {
                exitMultiRem();
                return true;
            }
            return false;
        }

        private void renderDay() {
            dayList.removeAllViews();
            List<View> rows = rowsForDay(year, month, selectedDay);
            dayTitle.setText(dateTitle(year, month, selectedDay));
            dayCount.setText(rows.isEmpty() ? "" : rows.size() + " 条");
            if (rows.isEmpty()) {
                TextView empty = Ui.text("这一天没有提醒", 12f, Ui.INK3, false);
                empty.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                empty.setPadding(Ui.dp(Ui.LIST_EMPTY_X - Ui.CARD_TIGHT), 0, 0, 0);   // 空态左对齐 x=32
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
            if (upcomingMode == 1) {
                renderUpcomingAll();
            } else {
                renderUpcomingWeek();
            }
        }

        /** 未来 7 天：永远相对今天（今天 +1..+7，含第 7 天），不随日历选中日平移。 */
        private void renderUpcomingWeek() {
            java.time.LocalDate today = java.time.LocalDate.of(Data.year(), Data.month(), Data.day());
            // 先收集 7 天里每天的行，再按「先按天截 3、再累计取 20」渲染，溢出数算得准
            List<java.time.LocalDate> days = new ArrayList<>();
            List<List<View>> dayRows = new ArrayList<>();
            int totalAll = 0;
            for (int i = 1; i <= 7; i++) {
                java.time.LocalDate dt = today.plusDays(i);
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

        /** 全部：明天起每条提醒/生日在其下一次出现日各显一行（不体现提前），不限条数、靠滚动。 */
        private void renderUpcomingAll() {
            java.time.LocalDate tomorrow = java.time.LocalDate.of(Data.year(), Data.month(), Data.day()).plusDays(1);
            // {LocalDate, Integer 排序键（提醒用时间分钟、生日用 2000 垫底）, View}
            java.util.List<java.lang.Object[]> entries = new ArrayList<>();
            for (Data.Reminder r : Data.REMINDERS) {
                if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                    continue;
                }
                java.time.LocalDate occ = Data.nextFireDate(r, tomorrow);
                if (occ == null) {
                    continue;
                }
                entries.add(new Object[]{occ, minuteOf(r.time), reminderRow(r)});
            }
            for (Data.Member mem : Data.MEMBERS) {
                int[] nb = Data.nextBirthdayOf(mem);
                if (nb == null) {
                    continue;
                }
                java.time.LocalDate bday = java.time.LocalDate.of(nb[0], nb[1], nb[2]);
                if (!bday.isBefore(tomorrow)) {
                    entries.add(new Object[]{bday, 2000, birthdayRow(mem, birthdayLabel(mem))});
                }
            }
            if (entries.isEmpty()) {
                TextView empty = Ui.text("今天之后没有提醒", 12f, Ui.INK3, false);
                empty.setGravity(Gravity.CENTER);
                upList.addView(empty, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(96)));
                return;
            }
            Collections.sort(entries, (a, b) -> {
                int c = ((java.time.LocalDate) a[0]).compareTo((java.time.LocalDate) b[0]);
                return c != 0 ? c : ((Integer) a[1]) - ((Integer) b[1]);
            });
            java.time.LocalDate cur = null;
            for (java.lang.Object[] e : entries) {
                java.time.LocalDate dt = (java.time.LocalDate) e[0];
                if (cur == null || !dt.equals(cur)) {
                    cur = dt;
                    TextView sub = Ui.text(dateTitle(dt.getYear(), dt.getMonthValue(), dt.getDayOfMonth()), 10.5f, Ui.INK3, false);
                    sub.setPadding(0, Ui.dp(12), 0, Ui.dp(6));
                    upList.addView(sub);
                } else {
                    upList.addView(Ui.divider());
                }
                upList.addView((View) e[2]);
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


        /** 某一天是否有提醒打点：自定义提醒命中 + 生日，只按当天（不体现提前）。重复展开统一走 {@link Data#firesOn}。 */
        private boolean eventOn(int day) {
            for (Data.Reminder r : Data.REMINDERS) {
                if (r.title.startsWith(Data.BIRTH_PREFIX)) {
                    continue;
                }
                if (Data.firesOn(r, year, month, day)) {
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
            return date + clock + " · " + Data.repeatText(r) + " · 本机提醒";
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
        private Segment aheadSegment;
        private EditText repeatNInput;
        private Segment unitSegment;
        private LinearLayout customRow;
        private int kbdPad = -1;
        private int kbdTopWindow = -1;
        private View focusedInput;
        private android.view.ViewTreeObserver.OnGlobalLayoutListener kbdListener;
        private View kbdRoot;
        private TextView dateLabel;
        private TextView clockLabel;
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
            setupKeyboardAvoidance();

            if (editing != null) {
                parse(editing.date, editing.time);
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

            // 卡片 3：重复规则（4 段：不重复 / 每天 / 每周 / 自定义；自定义展开「每 N 天/周/月/年」）
            LinearLayout repeat = Ui.cardTight(Ui.CARD_EDIT);
            repeat.addView(Ui.text("重复规则", 10.5f, Ui.INK3, false));
            segment = new Segment(Ui.ctx(), new String[]{"不重复", "每天", "每周", "自定义"},
                    editing == null ? 0 : editing.repeatIndex);
            LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            segLp.topMargin = Ui.dp(10);
            repeat.addView(segment, segLp);
            customBox = Ui.col();
            repeat.addView(customBox);
            add(repeat, Ui.GAP_EDIT);
            segment.onSelect(index -> renderCustom(index == 3));
            renderCustom(segment.selected() == 3);

            // 卡片 4：提前提醒（4 段：不提前 / 提前 1 天 / 提前 3 天 / 提前 7 天）
            LinearLayout ahead = Ui.cardTight(Ui.CARD_EDIT);
            ahead.addView(Ui.text("提前提醒", 10.5f, Ui.INK3, false));
            int aheadIdx = editing == null ? -1 : editing.aheadIdx;
            aheadSegment = new Segment(Ui.ctx(), Data.AHEAD_LABELS, Data.aheadIndex(aheadIdx));
            LinearLayout.LayoutParams aheadLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            aheadLp.topMargin = Ui.dp(10);
            ahead.addView(aheadSegment, aheadLp);
            TextView aheadHint = Ui.text("「不提前」＝当天到点提醒", 10.5f, Ui.INK3, false);
            aheadHint.setPadding(0, Ui.dp(6), 0, 0);
            ahead.addView(aheadHint);
            add(ahead, Ui.GAP_EDIT);

            if (editing != null) {
                TextView del = Ui.ghost("删除这条提醒");
                del.setTextColor(Ui.DANGER);
                del.setGravity(Gravity.CENTER);
                Ui.tap(del, v -> {
                    Overlay.confirm(act, "删除「" + plainTitle(editing.title) + "」？", "删掉后不会再提醒。", "删除", true, () -> {
                        Data.REMINDERS.remove(editing);
                        SyncTombstones.mark(act, SyncTombstones.CAT_REMINDERS, SyncTombstones.reminderClientId(editing), editing.cloudId);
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

        private void showTitleError() {
            titleBlock.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
            titleBlock.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
            errorText.setVisibility(View.VISIBLE);
            titleInput.requestFocus();
            // D 屏：toast 底距按 CTA 顶 776 + 20 间隔（844-756=88）
            Overlay.toast(act, "提醒事项不能为空", Ui.dp(88));
        }

        private void clearTitleError() {
            titleBlock.setBackground(null);
            titleBlock.setPadding(0, 0, 0, 0);
            errorText.setVisibility(View.GONE);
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
            int n = editing == null ? 1 : editing.repeatN;
            int unit = editing == null ? Data.UNIT_YEAR : editing.repeatUnit;
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(10), 0, 0);
            row.addView(Ui.text("每", 12.5f, Ui.INK, false));
            repeatNInput = new EditText(Ui.ctx());
            repeatNInput.setText(String.valueOf(n));
            repeatNInput.setTextColor(Ui.INK);
            repeatNInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            repeatNInput.setGravity(Gravity.CENTER);
            repeatNInput.setBackground(Ui.bg(Ui.CHIP, 8));
            repeatNInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            repeatNInput.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    focusedInput = v;
                    scrollIntoView(v);
                }
            });
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(40));
            nlp.leftMargin = Ui.dp(8);
            row.addView(repeatNInput, nlp);
            unitSegment = new Segment(Ui.ctx(), new String[]{"天", "周", "月", "年"}, unit);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, Ui.dp(40), 1f);
            ulp.leftMargin = Ui.dp(8);
            row.addView(unitSegment, ulp);
            customRow = row;
            customBox.addView(row);
        }

        /** 键盘弹出时把聚焦输入框滚到键盘上沿之上（clearance 覆盖吸底 CTA）；键盘未就绪时退回可视区上方 120dp。 */
        private void scrollIntoView(final View v) {
            if (v == null) {
                return;
            }
            scroll.post(() -> {
                int[] vLoc = new int[2];
                v.getLocationInWindow(vLoc);
                if (kbdTopWindow <= 0) {
                    int[] sLoc = new int[2];
                    scroll.getLocationInWindow(sLoc);
                    int target = scroll.getScrollY() + (vLoc[1] - sLoc[1]) - Ui.dp(120);
                    scroll.smoothScrollTo(0, Math.max(0, target));
                    return;
                }
                // 以键盘上沿为基准：滚到「键盘上沿 − 吸底CTA(48+20) − 12dp」之上，既离键盘≥12dp 又不被 CTA 压住
                int bottom = vLoc[1] + v.getHeight();
                int clearTop = kbdTopWindow - Ui.dp(CTA_HEIGHT + CTA_BOTTOM + 12);
                int delta = bottom - clearTop;
                if (delta > 0) {
                    scroll.smoothScrollTo(0, Math.max(0, scroll.getScrollY() + delta));
                }
            });
        }

        /** 键盘高度变化时给 ScrollView 加底部 padding（键盘高 + 24），收起还原；键盘稳定后二次滚动补偿 adjustResize 前的第一次滚不准。 */
        private void setupKeyboardAvoidance() {
            kbdRoot = act.findViewById(android.R.id.content);
            if (kbdRoot == null) {
                return;
            }
            kbdListener = () -> {
                android.graphics.Rect r = new android.graphics.Rect();
                kbdRoot.getWindowVisibleDisplayFrame(r);
                int full = act.getResources().getDisplayMetrics().heightPixels;
                int kbdH = full - r.bottom;
                if (kbdH > full / 4) {
                    kbdTopWindow = r.bottom;
                    if (kbdPad != kbdH) {
                        kbdPad = kbdH;
                        scroll.setPadding(0, 0, 0, kbdH + Ui.dp(24));
                    }
                    final View f = focusedInput;
                    if (f != null) {
                        scroll.post(() -> scrollIntoView(f));
                    }
                } else {
                    kbdTopWindow = -1;
                    if (kbdPad != -1) {
                        kbdPad = -1;
                        scroll.setPadding(0, 0, 0, 0);
                    }
                }
            };
            kbdRoot.getViewTreeObserver().addOnGlobalLayoutListener(kbdListener);
        }

        /** 页面离开时注销键盘监听，避免闭包攥着整棵视图树泄漏。 */
        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (kbdRoot != null && kbdListener != null) {
                kbdRoot.getViewTreeObserver().removeOnGlobalLayoutListener(kbdListener);
                kbdListener = null;
                kbdRoot = null;
            }
        }

        private void save() {
            String text = titleInput.getText().toString().trim();
            if (text.isEmpty()) {
                showTitleError();
                return;
            }
            clearTitleError();
            int repeatIndex = segment.selected();
            int repeatN = 1;
            int repeatUnit = Data.UNIT_YEAR;
            if (repeatIndex == Data.REPEAT_CUSTOM) {
                int n = 1;
                if (repeatNInput != null) {
                    try {
                        n = Integer.parseInt(repeatNInput.getText().toString().trim());
                    } catch (NumberFormatException ignore) {
                    }
                }
                if (n < 1 || n > 99) {
                    n = 1;
                    Overlay.toast(act, "重复间隔按 1 处理");
                }
                repeatN = n;
                repeatUnit = unitSegment == null ? Data.UNIT_YEAR : unitSegment.selected();
            }
            int aheadIdx = aheadSegment == null ? -1 : Data.AHEAD_DAYS[aheadSegment.selected()];
            String when = when(year, month, day, hour, minute);
            String date = year + "年" + month + "月" + day + "日";
            String clock = two(hour) + ":" + two(minute);
            String tail = noteInput.getText().toString().trim();

            Data.Reminder target;
            if (editing == null) {
                target = new Data.Reminder("自定义提醒 · " + text, "", when, "", repeatIndex);
                target.id = Data.nextReminderId();
                target.uid = Data.newUid();
                target.tail = tail;
                Data.REMINDERS.add(0, target);
            } else {
                target = editing;
                target.title = "自定义提醒 · " + text;
                target.tail = tail;
                target.when = when;
            }
            target.date = date;
            target.time = clock;
            target.repeatIndex = repeatIndex;
            target.repeatN = repeatN;
            target.repeatUnit = repeatUnit;
            target.aheadIdx = aheadIdx;
            target.repeat = Data.repeatText(target);
            target.note = when + " · " + target.repeat + " · 本机提醒（同一设备）" + (tail.isEmpty() ? "" : " · " + tail);
            target.updatedAtMs = Data.nextUpdatedAt(target.updatedAtMs);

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
}
