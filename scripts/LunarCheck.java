import com.home.assistant.data.Lunar;

import java.io.BufferedReader;
import java.io.FileReader;
import java.time.LocalDate;

/**
 * 农历核心自检：把内置表与 scripts/lunar-reference.csv（香港天文台基准）逐年逐月比对，
 * 再做 1900-01-31 ~ 2100-12-31 的全量公历↔农历往返一致性检查。差异数必须为 0。
 */
public final class LunarCheck {
    public static void main(String[] args) throws Exception {
        String csv = args.length > 0 ? args[0] : "scripts/lunar-reference.csv";
        int diffs = 0;
        int years = 0;
        int months = 0;
        try (BufferedReader r = new BufferedReader(new FileReader(csv))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("lunar_year")) {
                    continue;
                }
                String[] f = line.split(",", 4);
                int y = Integer.parseInt(f[0]);
                String spring = f[1];
                int leap = Integer.parseInt(f[2]);
                years++;
                int[] s = Lunar.lunarToSolar(y, 1, 1, false);
                String gotSpring = s == null ? "null" : String.format("%04d-%02d-%02d", s[0], s[1], s[2]);
                if (!gotSpring.equals(spring)) {
                    System.out.println("DIFF 春节 " + y + " 期望 " + spring + " 实得 " + gotSpring);
                    diffs++;
                }
                if (Lunar.leapMonth(y) != leap) {
                    System.out.println("DIFF 闰月 " + y + " 期望 " + leap + " 实得 " + Lunar.leapMonth(y));
                    diffs++;
                }
                for (String seg : f[3].split(",")) {
                    String[] kv = seg.split(":");
                    boolean isLeap = kv[0].startsWith("L");
                    int m = Integer.parseInt(isLeap ? kv[0].substring(1) : kv[0]);
                    int len = Integer.parseInt(kv[1]);
                    months++;
                    int got = Lunar.monthDays(y, m, isLeap);
                    if (got != len) {
                        System.out.println("DIFF 月长 " + y + "-" + (isLeap ? "L" : "") + m + " 期望 " + len + " 实得 " + got);
                        diffs++;
                    }
                }
            }
        }
        // 全量往返一致性：每一天都应能互逆
        int days = 0;
        LocalDate d = LocalDate.of(1900, 1, 31);
        LocalDate end = LocalDate.of(2100, 12, 31);
        while (!d.isAfter(end)) {
            int[] l = Lunar.solarToLunar(d.getYear(), d.getMonthValue(), d.getDayOfMonth());
            if (l == null) {
                System.out.println("DIFF 无法换算 " + d);
                diffs++;
            } else {
                int[] back = Lunar.lunarToSolar(l[0], l[1], l[2], l[3] == 1);
                if (back == null || back[0] != d.getYear() || back[1] != d.getMonthValue() || back[2] != d.getDayOfMonth()) {
                    System.out.println("DIFF 往返 " + d + " → 农历 " + l[0] + "-" + l[1] + "-" + l[2] + "(闰" + l[3] + ") 回不来");
                    diffs++;
                }
            }
            days++;
            d = d.plusDays(1);
        }
        System.out.println("比对年份 " + years + " 个、月份 " + months + " 个、逐日往返 " + days + " 天");
        System.out.println("差异数 = " + diffs);
        if (diffs != 0) {
            System.exit(1);
        }
    }
}
