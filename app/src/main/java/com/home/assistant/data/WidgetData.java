package com.home.assistant.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/** 小组件只读取数：只解析 family.json 的 reminders，复用 firesOn/nextFireDate，不写全局 Data、不改文件。 */
public final class WidgetData {
    public static final class Row {
        public final String title;
        public final String time; // HH:mm
        public final int y, m, d;

        Row(String title, String time, int y, int m, int d) {
            this.title = title;
            this.time = time;
            this.y = y;
            this.m = m;
            this.d = d;
        }
    }

    private WidgetData() {
    }

    private static List<Data.Reminder> reminders(Context c) {
        List<Data.Reminder> out = new ArrayList<>();
        try {
            File f = new File(c.getFilesDir(), "family.json");
            if (!f.isFile()) {
                return out;
            }
            byte[] b = new byte[(int) f.length()];
            int n;
            try (FileInputStream in = new FileInputStream(f)) {
                n = in.read(b);
            }
            if (n <= 0) {
                return out;
            }
            JSONObject root = new JSONObject(new String(b, 0, n, "UTF-8"));
            JSONArray arr = root.optJSONArray("reminders");
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                String title = o.optString("title", "").trim();
                if (title.isEmpty()) {
                    continue;
                }
                // 与 Store.apply 同一套老 repeatIndex 迁移：无 repeatN/repeatUnit 就是旧语义，映射到新 4 档
                int repeatIndex, repeatN, repeatUnit;
                if (o.has("repeatN") || o.has("repeatUnit")) {
                    repeatIndex = o.optInt("repeatIndex", 0);
                    repeatN = o.optInt("repeatN", 1);
                    repeatUnit = o.optInt("repeatUnit", 3);
                } else {
                    int old = o.optInt("repeatIndex", 0);
                    switch (old) {
                        case 1: repeatIndex = Data.REPEAT_CUSTOM; repeatN = 1; repeatUnit = Data.UNIT_YEAR; break;   // 每年
                        case 2: repeatIndex = Data.REPEAT_CUSTOM; repeatN = 1; repeatUnit = Data.UNIT_MONTH; break;  // 每月
                        case 3: repeatIndex = Data.REPEAT_CUSTOM; repeatN = 1; repeatUnit = Data.UNIT_YEAR; break;   // 自定义每 1 年
                        default: repeatIndex = Data.REPEAT_ONCE; repeatN = 1; repeatUnit = Data.UNIT_YEAR; break;    // 不重复
                    }
                }
                Data.Reminder r = new Data.Reminder(title, o.optString("note", ""), o.optString("when", ""),
                        o.optString("repeat", ""), repeatIndex);
                r.id = o.optInt("id", 0);
                r.date = o.optString("date", "");
                r.time = o.optString("time", "");
                r.tail = o.optString("tail", "");
                r.repeatN = repeatN;
                r.repeatUnit = repeatUnit;
                r.aheadIdx = o.optInt("aheadIdx", -1);
                out.add(r);
            }
        } catch (Exception e) {
            // 文件缺失/损坏/解析失败 → 空列表，小组件显示空态
        }
        return out;
    }

    /** 今天（当天）命中的提醒，按时间升序。 */
    public static List<Row> today(Context c) {
        List<Row> out = new ArrayList<>();
        int y = Data.year(), m = Data.month(), d = Data.day();
        for (Data.Reminder r : reminders(c)) {
            if (Data.firesOn(r, y, m, d)) {
                out.add(row(r, y, m, d));
            }
        }
        sort(out);
        return out;
    }

    /** 未来 7 天（明天起含第 7 天）每条提醒下一次出现，按日期+时间升序。 */
    public static List<Row> future7(Context c) {
        List<Row> out = new ArrayList<>();
        java.time.LocalDate start = java.time.LocalDate.of(Data.year(), Data.month(), Data.day()).plusDays(1);
        java.time.LocalDate end = java.time.LocalDate.of(Data.year(), Data.month(), Data.day()).plusDays(7);
        for (Data.Reminder r : reminders(c)) {
            java.time.LocalDate nd = Data.nextFireDate(r, start);
            if (nd == null || nd.isAfter(end)) {
                continue;
            }
            out.add(row(r, nd.getYear(), nd.getMonthValue(), nd.getDayOfMonth()));
        }
        sort(out);
        return out;
    }

    private static Row row(Data.Reminder r, int y, int m, int d) {
        String t = r.title == null ? "" : r.title;
        String title;
        if (t.startsWith(Data.BIRTH_PREFIX)) {
            title = t.substring(Data.BIRTH_PREFIX.length()) + " 生日";
        } else if (t.startsWith("自定义提醒 · ")) {
            title = t.substring("自定义提醒 · ".length());
        } else {
            title = t;
        }
        return new Row(title, timeOf(r), y, m, d);
    }

    private static String timeOf(Data.Reminder r) {
        String t = r.time == null ? "" : r.time.trim();
        return t.matches("\\d{1,2}:\\d{2}") ? t : "09:00";
    }

    private static void sort(List<Row> rows) {
        rows.sort((a, b) -> {
            int c = Integer.compare(a.y * 10000 + a.m * 100 + a.d, b.y * 10000 + b.m * 100 + b.d);
            if (c != 0) {
                return c;
            }
            int t = a.time.compareTo(b.time);
            if (t != 0) {
                return t;
            }
            // 日期+时间都相同时按标题升序（文档 4.2）
            return a.title.compareTo(b.title);
        });
    }
}
