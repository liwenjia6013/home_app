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

import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ReminderPages {
    static final String[] AHEAD = {"当天", "提前 1 天", "提前 3 天", "提前 7 天"};

    private ReminderPages() {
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

            LinearLayout head = Ui.row();
            LinearLayout left = Ui.col();
            left.addView(Ui.title("家庭提醒", 24f));
            TextView sub = Ui.text(unpaid() + " 笔待缴 · " + Data.REMINDERS.size() + " 个提醒", 11f, Ui.INK3, false);
            sub.setPadding(0, Ui.dp(6), 0, 0);
            left.addView(sub);
            head.addView(left, Ui.weight(0, 1f));

            TextView add = Ui.headerAction("＋ 新增提醒");
            Ui.tap(add, v -> {
                act.push(new ReminderEdit(act, null, this::reload));
            });
            head.addView(add);

            FrameLayout bell = new FrameLayout(Ui.ctx());
            bell.setContentDescription("提醒设置");
            bell.setBackground(Ui.bg(Ui.CARD, 18));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40));
            blp.leftMargin = Ui.dp(8);
            bell.setLayoutParams(blp);
            IconView bellIcon = Ui.icon("bell", 19, Ui.INK);
            bell.addView(bellIcon, new FrameLayout.LayoutParams(Ui.dp(19), Ui.dp(19), Gravity.CENTER));
            View dot = new View(Ui.ctx());
            dot.setBackground(Ui.bg(Ui.BRAND, 4));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(7), Ui.dp(7), Gravity.TOP | Gravity.END);
            dlp.topMargin = Ui.dp(10);
            dlp.rightMargin = Ui.dp(11);
            bell.addView(dot, dlp);
            Ui.tap(bell, v -> {
                act.push(new Notice(act, this::reload));
            });
            head.addView(bell);
            add(head, 12);

            // 通知被关闭时把后果和重新开启的入口直接摆在提醒页顶部，不靠用户自己在设置里找
            if (!Notify.allowed(act)) {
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
                Ui.tap(warn, v -> {
                    Notify.ask(act);
                });
                add(warn, 10);
            }

            LinearLayout customs = Ui.titledCard("提醒", Data.REMINDERS.size() + " 个 · 点日历看当天");
            if (Data.REMINDERS.isEmpty()) {
                customs.addView(Ui.text("还没有提醒，点右上角新增；给成员填了生日会自动生成一条", 12f, Ui.INK3, false));
            }
            for (int i = 0; i < Data.REMINDERS.size(); i++) {
                final Data.Reminder r = Data.REMINDERS.get(i);
                LinearLayout row = Ui.row();
                row.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
                row.addView(Ui.iconTile("clock", 34, Ui.TINT_WARM, Ui.BRAND));
                LinearLayout col = Ui.col();
                col.addView(Ui.text(r.title, 13f, Ui.INK, true));
                TextView meta = Ui.text(r.note, 10.5f, Ui.INK3, false);
                meta.setPadding(0, Ui.dp(4), 0, 0);
                col.addView(meta);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(12);
                row.addView(col, lp);
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> {
                    act.push(new ReminderEdit(act, r, this::reload));
                });
                customs.addView(row);
                reminderRows.put(r, row);
                if (i < Data.REMINDERS.size() - 1) {
                    customs.addView(Ui.divider());
                }
            }
            add(customs, 12);

            LinearLayout cal = Ui.card();
            LinearLayout calHead = Ui.row();
            monthLabel = Ui.text(year + "年" + month + "月", 14f, Ui.INK, true);
            calHead.addView(monthLabel, Ui.weight(0, 1f));
            IconView prev = Ui.icon("back", 16, Ui.INK2);
            IconView next = Ui.icon("chev", 16, Ui.INK2);
            prev.setContentDescription("上一月");
            next.setContentDescription("下一月");
            calHead.addView(prev, sizeLp(16, 12));
            calHead.addView(next, sizeLp(16, 8));
            cal.addView(calHead);
            Ui.tap(prev, v -> {
                flipMonth(-1);
            });
            Ui.tap(next, v -> {
                flipMonth(1);
            });

            LinearLayout week = Ui.row();
            week.setPadding(0, Ui.dp(12), 0, Ui.dp(4));
            String[] names = {"日", "一", "二", "三", "四", "五", "六"};
            for (String n : names) {
                TextView w = Ui.text(n, 10.5f, Ui.INK3, false);
                w.setGravity(Gravity.CENTER);
                week.addView(w, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            cal.addView(week);

            grid = Ui.col();
            cal.addView(grid);
            renderCalendar();
            add(cal, 16);

            LinearLayout bills = Ui.card();
            LinearLayout billsHead = Ui.row();
            billsHead.setPadding(0, 0, 0, Ui.dp(6));
            billsHead.addView(Ui.text("即将到期", 13f, Ui.INK2, true));
            billsHead.addView(Ui.spacer());
            billsHead.addView(Ui.text("共 " + Data.BILLS.size() + " 笔", 11f, Ui.INK3, false));
            // 演示数据清掉后账单没有任何新增入口，待缴区会成为一块只能看不能用的死区。
            TextView addBill = Ui.text("＋ 新增", 11f, Ui.BRAND, true);
            addBill.setPadding(Ui.dp(10), Ui.dp(2), 0, Ui.dp(2));
            addBill.setContentDescription("新增账单");
            Ui.tap(addBill, v -> act.push(new BillEdit(act)));
            billsHead.addView(addBill);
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
            add(bills);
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

        private LinearLayout.LayoutParams sizeLp(int sizeDp, int rightMargin) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(sizeDp), Ui.dp(sizeDp));
            lp.rightMargin = Ui.dp(rightMargin);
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
            Calendar cal = Calendar.getInstance();
            cal.set(year, month - 1, 1);
            int firstDow = cal.get(Calendar.DAY_OF_WEEK) - 1;
            int days = cal.getActualMaximum(Calendar.DAY_OF_MONTH);

            LinearLayout weekRow = null;
            for (int i = 0; i < firstDow + days; i++) {
                if (i % 7 == 0) {
                    weekRow = Ui.row();
                    grid.addView(weekRow);
                }
                final int day = i - firstDow + 1;
                FrameLayout cell = new FrameLayout(Ui.ctx());
                if (day <= 0) {
                    weekRow.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
                    continue;
                }
                boolean isSelected = day == selectedDay;
                boolean isToday = year == Data.year() && month == Data.month() && day == Data.day();
                boolean hasBill = eventOn(day);
                if (isSelected) {
                    View circle = new View(Ui.ctx());
                    circle.setBackground(Ui.bg(Ui.BRAND, 20));
                    FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.dp(32), Ui.dp(32), Gravity.CENTER);
                    cell.addView(circle, clp);

                    circle.setScaleX(1.15f);
                    circle.setScaleY(1.15f);
                    circle.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(Motion.SPRING).start();
                } else if (isToday) {
                    // 选中态是实心橙圈；今天是空心描边，两者可以同时出现在同一个月里。
                    View ring = new View(Ui.ctx());
                    ring.setBackground(Ui.strokeBg(0x00000000, 20, Ui.BRAND, 1));
                    cell.addView(ring, new FrameLayout.LayoutParams(Ui.dp(32), Ui.dp(32), Gravity.CENTER));
                }
                TextView num = Ui.text(String.valueOf(day), 12.5f, isSelected ? 0xFFFFFFFF : Ui.INK, isSelected);
                num.setGravity(Gravity.CENTER);
                cell.addView(num, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
                if (hasBill) {
                    View dot = new View(Ui.ctx());
                    dot.setBackground(Ui.bg(isSelected ? 0xFFFFFFFF : Ui.BRAND, 2));
                    FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(4), Ui.dp(4), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                    dlp.bottomMargin = Ui.dp(6);
                    cell.addView(dot, dlp);
                }
                cell.setContentDescription(day + "日"
                        + (isToday ? " · 今天" : "")
                        + (hasBill ? " · 有提醒" : ""));
                final int dayIndex = day;
                cell.setOnClickListener(v -> {
                    selectDay(dayIndex);
                });
                weekRow.addView(cell, new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
            }
            int total = firstDow + days;
            for (int i = total; weekRow != null && i % 7 != 0; i++) {
                weekRow.addView(new FrameLayout(Ui.ctx()), new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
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

        private boolean reminderOn(Data.Reminder r, int day) {
            if (datePart(r.date, 3) != day) {
                return false;
            }
            if (r.repeatIndex == 2) {
                return true;
            }
            if (datePart(r.date, 2) != month) {
                return false;
            }
            return r.repeatIndex != 0 || datePart(r.date, 1) == 0 || datePart(r.date, 1) == year;
        }

        private boolean eventOn(int day) {
            if (billOn(day)) {
                return true;
            }
            for (Data.Reminder r : Data.REMINDERS) {
                if (reminderOn(r, day)) {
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
                boolean on = reminderOn(e.getKey(), day);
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

        private LinearLayout billRow(final Data.Bill b) {
            LinearLayout row = Ui.row();
            row.setPadding(Ui.dp(6), Ui.dp(10), Ui.dp(6), Ui.dp(10));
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
        private final Data.Reminder editing;
        private final Runnable after;
        private EditText titleInput;
        private EditText noteInput;
        private LinearLayout customBox;
        private Segment segment;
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

            if (editing != null) {
                parse(editing.date, editing.time);
            }

            LinearLayout card = Ui.card();
            TextView label = Ui.text("提醒事项", 10.5f, Ui.INK3, false);
            card.addView(label);
            titleInput = inputField(editing == null ? "" : editing.title.replace("自定义提醒 · ", ""));
            titleInput.setHint("例如：续宽带年费");
            titleInput.setHintTextColor(Ui.INK3);
            card.addView(titleInput);
            card.addView(Ui.divider());
            TextView noteLabel = Ui.text("备注", 10.5f, Ui.INK3, false);
            noteLabel.setPadding(0, Ui.dp(12), 0, 0);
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

            add(Ui.section("提醒时间", null), 8);
            LinearLayout time = Ui.card();
            LinearLayout timeRow = Ui.row();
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
            clockRow.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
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
            add(time);

            add(Ui.section("重复规则", null), 8);
            segment = new Segment(Ui.ctx(), new String[]{"不重复", "每年", "每月", "自定义"}, editing == null ? 1 : editing.repeatIndex);
            add(segment, 2);
            customBox = Ui.col();
            add(customBox, 10);
            segment.onSelect(index -> {
                renderCustom(index == 3);
            });
            renderCustom(segment.selected() == 3);

            add(Ui.section("提醒设置", null), 8);
            LinearLayout switches = Ui.card();
            switches.addView(switchRow("提醒里注明「本机提醒（同一设备）」", Data.on("pushFamily", true), on -> {
                Data.set("pushFamily", on);
                Store.save(act);
            }));
            add(switches);

            TextView tip = Ui.text("提醒时间按本机时间生效，提前天数在「提醒设置」里统一调整。", 10.5f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 12);

            if (editing != null) {
                TextView del = Ui.ghost("删除这条提醒");
                del.setTextColor(Ui.DANGER);
                del.setGravity(Gravity.CENTER);
                Ui.tap(del, v -> {
                    Overlay.confirm(act, "删除「" + editing.title + "」？", "删掉后不会再提醒。", "删除", true, () -> {
                        Data.REMINDERS.remove(editing);
                        Data.log(Data.ME.name, "删除提醒「" + editing.title.replace("自定义提醒 · ", "") + "」");
                        Store.save(act);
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
            LinearLayout card = Ui.card();
            card.addView(Ui.kvRow("重复间隔", "每 1 年"));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("结束条件", "长期有效"));
            customBox.addView(card);
        }

        private void save() {
            String text = titleInput.getText().toString().trim();
            if (text.isEmpty()) {
                Overlay.toast(act, "提醒事项不能为空");
                titleInput.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
                return;
            }
            String[] repeats = {"不重复", "每年", "每月", "自定义"};
            String when = when(year, month, day, hour, minute);
            String date = year + "年" + month + "月" + day + "日";
            String clock = two(hour) + ":" + two(minute);
            String tail = noteInput.getText().toString().trim();
            String note = when + " · " + repeats[segment.selected()] + " · " + (Data.on("pushFamily", true) ? "本机提醒（同一设备）" : "只提醒我") + (tail.isEmpty() ? "" : " · " + tail);
            if (editing == null) {
                Data.Reminder r = new Data.Reminder("自定义提醒 · " + text, note, when, repeats[segment.selected()], segment.selected());
                r.date = date;
                r.time = clock;
                r.tail = tail;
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
