package com.home.assistant.data;

import java.time.LocalDate;

/**
 * 农历：1900–2100 内置表 + 公历/农历双向换算，纯 Java 自写，无第三方依赖。
 *
 * <p>表格式（每年 1 个 int）：bit0–3 = 闰月月号（0 表示无闰月）；bit16 = 闰月是否 30 天；
 * bit(16-m) = m 月是否 30 天（1 = 30 天，0 = 29 天）。基准：1900-01-31 是农历 1900 年正月初一。
 */
public final class Lunar {
    public static final int MIN_YEAR = 1900;
    public static final int MAX_YEAR = 2100;

    private static final int[] LUNAR_INFO = {
            0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0,
            0x09ad0, 0x055d2, 0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540,
            0x0d6a0, 0x0ada2, 0x095b0, 0x14977, 0x04970, 0x0a4b0, 0x0b4b5, 0x06a50,
            0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970, 0x06566, 0x0d4a0,
            0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
            0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2,
            0x0a950, 0x0b557, 0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573,
            0x052b0, 0x0a9a8, 0x0e950, 0x06aa0, 0x0aea6, 0x0ab50, 0x04b60, 0x0aae4,
            0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0, 0x096d0, 0x04dd5,
            0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
            0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46,
            0x0ab60, 0x09570, 0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58,
            0x05ac0, 0x0ab60, 0x096d5, 0x092e0, 0x0c960, 0x0d954, 0x0d4a0, 0x0da50,
            0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5, 0x0a950, 0x0b4a0,
            0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
            0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260,
            0x0ea65, 0x0d530, 0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0,
            0x1d0b6, 0x0d250, 0x0d520, 0x0dd45, 0x0b5a0, 0x056d0, 0x055b2, 0x049b0,
            0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0, 0x14b63, 0x09370,
            0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06aa0, 0x1a6c4, 0x0aae0,
            0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0,
            0x0a6d0, 0x055d4, 0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50,
            0x055a0, 0x0aba4, 0x0a5b0, 0x052b0, 0x0b273, 0x06930, 0x07337, 0x06aa0,
            0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160, 0x0e968, 0x0d520,
            0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252,
            0x0d530,
    };

    private static final String[] MONTH_NAMES = {
            "", "正月", "二月", "三月", "四月", "五月", "六月",
            "七月", "八月", "九月", "十月", "冬月", "腊月"};
    private static final String[] DAY_NAMES = {
            "", "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"};
    private static final String[] GAN = {"甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸"};
    private static final String[] ZHI = {"子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥"};

    private Lunar() {
    }

    /** 农历表覆盖的公历年范围（也是农历年范围）。 */
    public static boolean supported(int year) {
        return year >= MIN_YEAR && year <= MAX_YEAR;
    }

    /** 某农历年的闰月号；无闰月返回 0。 */
    public static int leapMonth(int year) {
        if (!supported(year)) {
            return 0;
        }
        return LUNAR_INFO[year - MIN_YEAR] & 0xf;
    }

    /** 某农历月天数：29 或 30。闰月不合法时按 0 返回，调用方应先判断 leapMonth。 */
    public static int monthDays(int year, int month, boolean leap) {
        if (!supported(year) || month < 1 || month > 12) {
            return 0;
        }
        int info = LUNAR_INFO[year - MIN_YEAR];
        if (!leap) {
            return ((info >> (16 - month)) & 1) == 0 ? 29 : 30;
        }
        if (leapMonth(year) != month) {
            return 0;
        }
        return (info & 0x10000) == 0 ? 29 : 30;
    }

    /** 某农历年的总天数（354/355/383/384）。 */
    public static int yearDays(int year) {
        int sum = 0;
        for (int m = 1; m <= 12; m++) {
            sum += monthDays(year, m, false);
        }
        int leap = leapMonth(year);
        if (leap > 0) {
            sum += monthDays(year, leap, true);
        }
        return sum;
    }

    /** 农历 → 公历，返回 {年, 月, 日}；越界或非法组合返回 null。 */
    public static int[] lunarToSolar(int ly, int lm, int ld, boolean leap) {
        if (!supported(ly) || lm < 1 || lm > 12 || ld < 1 || ld > 30) {
            return null;
        }
        if (leap && leapMonth(ly) != lm) {
            return null;
        }
        if (ld > monthDays(ly, lm, leap)) {
            return null;
        }
        int offset = 0;
        for (int y = MIN_YEAR; y < ly; y++) {
            offset += yearDays(y);
        }
        int leapOfYear = leapMonth(ly);
        for (int m = 1; m <= 12; m++) {
            if (m == lm) {
                if (leap) {
                    offset += monthDays(ly, m, false);
                }
                break;
            }
            offset += monthDays(ly, m, false);
            if (leapOfYear == m) {
                offset += monthDays(ly, m, true);
            }
        }
        offset += ld - 1;
        LocalDate d = LocalDate.of(1900, 1, 31).plusDays(offset);
        return new int[]{d.getYear(), d.getMonthValue(), d.getDayOfMonth()};
    }

    /** 公历 → 农历，返回 {农历年, 月, 日, 是否闰月(1/0)}；超出 1900–2100 返回 null。 */
    public static int[] solarToLunar(int y, int m, int d) {
        LocalDate target;
        try {
            target = LocalDate.of(y, m, d);
        } catch (Exception e) {
            return null;
        }
        long offset = target.toEpochDay() - LocalDate.of(1900, 1, 31).toEpochDay();
        if (offset < 0) {
            return null;
        }
        int ly = MIN_YEAR;
        while (ly <= MAX_YEAR) {
            int yd = yearDays(ly);
            if (offset < yd) {
                break;
            }
            offset -= yd;
            ly++;
        }
        if (ly > MAX_YEAR) {
            return null;
        }
        int leap = leapMonth(ly);
        for (int mm = 1; mm <= 12; mm++) {
            int days = monthDays(ly, mm, false);
            if (offset < days) {
                return new int[]{ly, mm, (int) offset + 1, 0};
            }
            offset -= days;
            if (leap == mm) {
                int ldays = monthDays(ly, mm, true);
                if (offset < ldays) {
                    return new int[]{ly, mm, (int) offset + 1, 1};
                }
                offset -= ldays;
            }
        }
        return null;
    }

    /**
     * 把「农历 X 月 Y 日」折算到目标农历年对应的公历日期。
     * 闰月一律按平月；目标年该月没有 Y 日（小月无三十）时取该月最后一天。
     */
    public static int[] fold(int lm, int ld, int targetYear) {
        if (!supported(targetYear) || lm < 1 || lm > 12 || ld < 1) {
            return null;
        }
        int maxDay = monthDays(targetYear, lm, false);
        if (maxDay == 0) {
            return null;
        }
        int day = Math.min(ld, maxDay);
        return lunarToSolar(targetYear, lm, day, false);
    }

    public static String monthName(int m) {
        return m >= 1 && m <= 12 ? MONTH_NAMES[m] : "";
    }

    public static String dayName(int d) {
        return d >= 1 && d <= 30 ? DAY_NAMES[d] : "";
    }

    /** 「四月初九」/「闰四月初九」。 */
    public static String lunarText(int m, int d, boolean leap) {
        return (leap ? "闰" : "") + monthName(m) + dayName(d);
    }

    /** 干支年，如 2025 → 乙巳。 */
    public static String ganzhi(int lunarYear) {
        int y = lunarYear - 4;
        return GAN[Math.floorMod(y, 10)] + ZHI[Math.floorMod(y, 12)];
    }
}
