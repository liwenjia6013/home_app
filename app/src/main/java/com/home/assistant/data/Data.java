package com.home.assistant.data;

import com.home.assistant.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class Data {
    public static final int SCHEMA = 2;
    public static final String APP = "home.assistant";
    // family.json 读不出来时置位：界面要据此显示「数据损坏、可云端恢复」，而不是安静地给一份空档案。
    // 只置位不清零，下次成功读取或写入时由 Store 复位。
    public static volatile boolean CORRUPT = false;
    // 设计稿里「今天」是 2026 年 6 月 18 日，落到代码里就成了常量；改成读系统时间，
    // 否则日历永远停在 6 月、年龄和「距到期」也跟着走偏。
    // 不缓存 Calendar 实例：App 常驻跨过零点后，缓存值会让「今天」一直停在昨天。
    private static Calendar now() {
        return Calendar.getInstance();
    }

    public static int year() {
        return now().get(Calendar.YEAR);
    }

    public static int month() {
        return now().get(Calendar.MONTH) + 1;
    }

    public static int day() {
        return now().get(Calendar.DAY_OF_MONTH);
    }

    public static final class Member {
        public String name;
        public String role;
        public String birth;
        public String id;

        /** 生日日历口径："solar" / "lunar"；空 = 公历（老数据没这三个字段）。 */
        public String birthCal = "";
        /** 农历生日 yyyy-MM-dd（月用平月 01–12），仅 birthCal="lunar" 时有意义。 */
        public String birthLunar = "";
        /** "1" = 闰月出生；其它 = 平月。只影响展示，折算一律按平月。 */
        public String birthLeap = "";
        /** 生日提前提醒天数：-1 不提醒 / 1 / 3 / 7；老数据无此字段时读入端按全局 ahead 迁移。 */
        public int birthAheadIdx = -1;

        public String note = "";
        public final List<String> phones = new ArrayList<>();
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳（存量，首次同步前用 savedAt 兜底补）。 */
        public long updatedAtMs = 0;
        /** 云端 UUID（同步回填）；null = 尚未同步。改名后身份不变，靠它跨端匹配。 */
        public String cloudId = null;
        /** 医疗病史三态：null = 老数据没有该字段；"" = 用户显式清空；非空 = JSON（键 v/blood/allergies/
         *  conditions/medications/surgeries/family/note）。null 与 "" 在展示上都算「无内容」，
         *  但序列化语义不同——"" 必须落盘/同步，否则另一端无法区分「没这个字段」和「已清空」。 */
        public String medical = null;

        /** 病史是否无内容（null 与 "" 都算空，展示/摘要一致）。 */
        public boolean medicalEmpty() {
            return medical == null || medical.trim().isEmpty() || "{}".equals(medical.trim());
        }

        /** 病史串非空但 JSON 解析失败（损坏数据）。 */
        public boolean medicalBroken() {
            if (medical == null || medical.trim().isEmpty()) {
                return false;
            }
            try {
                new org.json.JSONObject(medical);
                return false;
            } catch (Exception e) {
                return true;
            }
        }

        /** 是否「显式清空」（区别于老数据的 null）。 */
        public boolean medicalCleared() {
            return medical != null && medical.trim().isEmpty();
        }

        /** 取病史里某个字段的原文（键不存在返回 ""）。 */
        public String medicalField(String key) {
            if (medicalEmpty()) {
                return "";
            }
            try {
                org.json.JSONObject o = new org.json.JSONObject(medical);
                return o.optString(key, "");
            } catch (Exception e) {
                return "";
            }
        }

        /** 血型归一：A/B/AB/O 原样；unknown/未知/不详/Rh− 等旧值 → "unknown"；空 → ""。 */
        public static String normalizeBlood(String raw) {
            String b = raw == null ? "" : raw.trim();
            if (b.isEmpty()) {
                return "";
            }
            if ("A".equals(b) || "B".equals(b) || "AB".equals(b) || "O".equals(b)) {
                return b;
            }
            if ("unknown".equalsIgnoreCase(b)) {
                return "unknown";
            }
            return "unknown";  // 旧值「不详」/「Rh−」/其它一律按未知处理，不崩不丢
        }

        /** 摘要用的血型文案：A/B/AB/O → "X 型"；unknown → "血型未知"；空 → "血型未填"。 */
        public static String bloodLabel(String raw) {
            String b = normalizeBlood(raw);
            if (b.isEmpty()) {
                return "血型未填";
            }
            if ("unknown".equals(b)) {
                return "血型未知";
            }
            return b + " 型";
        }

        /** 摘要：血型 + 过敏 N 项 + 长期用药 N 项；N 按换行拆非空行，无换行有内容算 1。 */
        public String medicalSummary() {
            if (medicalEmpty()) {
                return "";
            }
            String blood = normalizeBlood(medicalField("blood"));
            int allergy = countLines(medicalField("allergies"));
            int med = countLines(medicalField("medications"));
            StringBuilder sb = new StringBuilder();
            sb.append(bloodLabel(blood));  // 「O 型」/「血型未知」/「血型未填」
            if (allergy > 0) {
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append("过敏 ").append(allergy).append(" 项");
            }
            if (med > 0) {
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append("长期用药 ").append(med).append(" 项");
            }
            return sb.toString();
        }

        private static int countLines(String text) {
            if (text == null || text.trim().isEmpty()) {
                return 0;
            }
            String[] lines = text.split("\n");
            int n = 0;
            for (String line : lines) {
                if (!line.trim().isEmpty()) {
                    n++;
                }
            }
            return n;
        }

        /** 由各字段组装 medical JSON；全空返回 ""（不写空对象）。 */
        public static String buildMedical(String blood, String allergies, String conditions,
                                          String medications, String surgeries, String family, String note) {
            boolean allEmpty = blank(blood) && blank(allergies) && blank(conditions)
                    && blank(medications) && blank(surgeries) && blank(family) && blank(note);
            if (allEmpty) {
                return "";
            }
            try {
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("v", 1);
                o.put("blood", normalizeBlood(blood));  // A/B/AB/O/unknown/""
                o.put("allergies", allergies == null ? "" : allergies.trim());
                o.put("conditions", conditions == null ? "" : conditions.trim());
                o.put("medications", medications == null ? "" : medications.trim());
                o.put("surgeries", surgeries == null ? "" : surgeries.trim());
                o.put("family", family == null ? "" : family.trim());
                o.put("note", note == null ? "" : note.trim());
                return o.toString();
            } catch (Exception e) {
                return "";
            }
        }

        private static boolean blank(String s) {
            return s == null || s.trim().isEmpty();
        }

        public Member(String name, String role, String birth, String id, String... phones) {
            this.name = name;
            this.role = role;
            this.birth = birth;
            this.id = id;
            for (String p : phones) {
                this.phones.add(p);
            }
        }

        /** 农历 {月, 日, 闰(1/0)}；不是农历生日或出生农历值非法时返回 null（调用方降级当公历）。 */
        public int[] lunarParts() {
            if (!"lunar".equals(birthCal)) {
                return null;
            }
            String v = birthLunar == null ? "" : birthLunar.trim();
            if (!v.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return null;
            }
            int y = Integer.parseInt(v.substring(0, 4));
            int m = Integer.parseInt(v.substring(5, 7));
            int d = Integer.parseInt(v.substring(8, 10));
            boolean leap = "1".equals(birthLeap);
            if (!Lunar.supported(y) || m < 1 || m > 12 || d < 1 || d > 30) {
                return null;
            }
            if (Lunar.monthDays(y, m, leap) < d) {
                return null;
            }
            return new int[]{m, d, leap ? 1 : 0};
        }

        /** 是否按农历生日处理（非法农历降级当公历）。 */
        public boolean isLunarBirth() {
            return lunarParts() != null;
        }

        /** 「四月初九」/「闰四月初九」；非农历返回空串。 */
        public String lunarText() {
            int[] l = lunarParts();
            return l == null ? "" : Lunar.lunarText(l[0], l[1], l[2] == 1);
        }

        /** 出生农历年（用于干支年展示）；非农历返回 0。 */
        public int lunarBirthYear() {
            if (lunarParts() == null) {
                return 0;
            }
            return Integer.parseInt(birthLunar.substring(0, 4));
        }

        public String age() {
            // ponytail: 正则挡掉非法生日，parseInt 不再抛 NumberFormatException
            // 只按年份相减会在生日没过时多算一岁，这里按月日补正成周岁。
            if (birth == null || !birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return "";
            }
            int y = Integer.parseInt(birth.substring(0, 4));
            int m = Integer.parseInt(birth.substring(5, 7));
            int d = Integer.parseInt(birth.substring(8, 10));
            int age = year() - y;
            if (month() < m || (month() == m && day() < d)) {
                age--;
            }
            return age < 0 ? "" : age + " 岁";
        }

        public String sub() {
            String phone = phones.isEmpty() ? "" : maskPhone(phones.get(0));
            if ("子女".equals(role)) {
                // 农历生日在列表行也显示农历（第五处显示，与详情/生日卡口径一致）
                String b = isLunarBirth()
                        ? "出生 农历 " + lunarText()
                        : (birth == null || birth.isEmpty() ? "" : "出生 " + birth);
                return phone.isEmpty() ? b : (b.isEmpty() ? phone : b + " · " + phone);
            }
            if ("长辈".equals(role)) {
                return note;
            }
            return note.isEmpty() ? phone : phone + " · " + note;
        }
    }

    public static String maskPhone(String phone) {
        String d = phone.replaceAll("\\D", "");
        if (d.length() < 7 || d.contains("*")) {
            return phone;
        }
        return d.substring(0, 3) + "****" + d.substring(d.length() - 4);
    }

    public static final class Note {
        public String title;
        public String body;
        public String author;
        public String time;
        public boolean pinned;
        public String attach;
        public String attachFile = "";
        /** 多份附件（新结构）；旧数据 attach/attachFile 读入时迁成 1 份。 */
        public java.util.List<Data.Doc> attachments = new java.util.ArrayList<>();
        /** 内容块（新结构）；老笔记无块时内存里当单个 p 块，由 NoteBlocks.parse 补齐。 */
        public java.util.List<Data.NoteBlock> blocks = new java.util.ArrayList<>();
        /** 该笔记在文件里是否有 blocks（老笔记 false，编辑保存/勾选后才 true，避免打开就改写文件）。 */
        public boolean hasBlocks = false;
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳。 */
        public long updatedAtMs = 0;
        /** 云端 UUID（同步回填）；null = 尚未同步。 */
        public String cloudId = null;
        /** 本机稳定身份：创建后永不改变；标题改名/重名都不影响同步与合并匹配。 */
        public String uid = "";

        public Note(String title, String body, String author, String time, boolean pinned, String attach) {
            this.title = title;
            this.body = body;
            this.author = author;
            this.time = time;
            this.pinned = pinned;
            this.attach = attach;
        }
    }

    /** 备忘内容块：type = p / todo / table / divider / image / file / 未知（原样保留 raw）。 */
    public static final class NoteBlock {
        public String type;
        public String text;
        public java.util.List<NoteItem> items;
        public java.util.List<java.util.List<String>> rows;
        /** image/file 块引用的原文件（docs/ 相对路径）。 */
        public Data.Doc doc;
        public org.json.JSONObject raw;

        public NoteBlock(String type) {
            this.type = type;
        }
    }

    /** 待办清单里的一项。 */
    public static final class NoteItem {
        public String text;
        public boolean done;

        public NoteItem(String text, boolean done) {
            this.text = text;
            this.done = done;
        }
    }

    public static final class Bill {
        public String name;
        public String status;
        public String due;
        public int day;
        public String method;
        public boolean paid;
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳。 */
        public long updatedAtMs = 0;
        /** 云端 UUID（同步回填）；null = 尚未同步。 */
        public String cloudId = null;

        public Bill(String name, String status, String due, int day, String method) {
            this.name = name;
            this.status = status;
            this.due = due;
            this.day = day;
            this.method = method;
        }

        // 原来用「到期日 - 15」，跨月就错了；按真实日历算，只取日期不取时分秒。
        // 到期日可能大于当月天数（比如每月 31 日遇上 4 月），Calendar 会滚到下个月 1 日，
        // 导致「距到期 1 天」这种明显错误；这里钳到当月最后一天。
        public String days() {
            Calendar start = Calendar.getInstance();
            start.set(Calendar.HOUR_OF_DAY, 0);
            start.set(Calendar.MINUTE, 0);
            start.set(Calendar.SECOND, 0);
            start.set(Calendar.MILLISECOND, 0);
            int max = start.getActualMaximum(Calendar.DAY_OF_MONTH);
            Calendar due = (Calendar) start.clone();
            due.set(Calendar.DAY_OF_MONTH, Math.max(1, Math.min(day, max)));
            long diff = Math.round((due.getTimeInMillis() - start.getTimeInMillis()) / 86400000d);
            if (diff == 0) {
                return "今天到期";
            }
            return diff > 0 ? "距到期 " + diff + " 天" : "已逾期 " + (-diff) + " 天";
        }
    }

    public static final class Reminder {
        /** 稳定唯一标识：跨重启稳定、增删别的提醒都不变；通知去重键与通知 id 都用它。 */
        public int id;
        public String title;
        public String note;
        public String when;
        public String repeat;
        public String date = year() + "年" + month() + "月" + day() + "日";
        public String time = "09:00";
        public String tail = "";
        /** 关联成员名（空 = 未关联）；只加不改，老数据读不到就是空。 */
        public String member = "";
        /** 重复规则下标：0 不重复 / 1 每天 / 2 每周 / 3 自定义（配合 repeatN / repeatUnit）。 */
        public int repeatIndex;
        /** 自定义重复间隔（repeatIndex==3 时生效）：每 repeatN 个 repeatUnit。 */
        public int repeatN = 1;
        /** 重复单位：0 天 / 1 周 / 2 月 / 3 年。 */
        public int repeatUnit = 3;
        /** 提前提醒天数：-1 不提醒 / 1 / 3 / 7（列表与日历打点提前展示；通知仍按实际日期）。 */
        public int aheadIdx = -1;
        /** 云端 UUID（同步回填落盘）；null = 尚未同步 / 未关联云端。本地 id 保持自增仅本机身份。 */
        public String cloudId = null;
        /** 本机稳定身份（32 位 hex）：创建时生成一次、随 family.json 落盘，同步 clientId 用它；
         *  老数据首次读到为空时补生成并落盘（不改 id / 标题 / SCHEMA）。 */
        public String uid = "";
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳。 */
        public long updatedAtMs = 0;

        public Reminder(String title, String note, String when, String repeat, int repeatIndex) {
            this.title = title;
            this.note = note;
            this.when = when;
            this.repeat = repeat;
            this.repeatIndex = repeatIndex;
        }
    }

    /** 重复规则下标：0 不重复 / 1 每天 / 2 每周 / 3 自定义。 */
    public static final int REPEAT_ONCE = 0;
    public static final int REPEAT_DAILY = 1;
    public static final int REPEAT_WEEKLY = 2;
    public static final int REPEAT_CUSTOM = 3;
    /** 重复单位：0 天 / 1 周 / 2 月 / 3 年。 */
    public static final int UNIT_DAY = 0;
    public static final int UNIT_WEEK = 1;
    public static final int UNIT_MONTH = 2;
    public static final int UNIT_YEAR = 3;

    public static String unitName(int unit) {
        switch (unit) {
            case UNIT_DAY: return "天";
            case UNIT_WEEK: return "周";
            case UNIT_MONTH: return "月";
            default: return "年";
        }
    }

    /** 重复规则的人话文案（列表副行 / 通知正文用），与展开逻辑共用一个口径。 */
    public static String repeatText(Reminder r) {
        if (r == null) {
            return "不重复";
        }
        switch (r.repeatIndex) {
            case REPEAT_DAILY: return "每天";
            case REPEAT_WEEKLY: return "每周";
            case REPEAT_CUSTOM: return "每 " + r.repeatN + " " + unitName(r.repeatUnit);
            default: return "不重复";
        }
    }

    /** 提前提醒天数 → 文案：-1 不提前 / 1·3·7 提前 N 天。 */
    public static String aheadText(int days) {
        return days <= 0 ? "不提前" : "提前 " + days + " 天";
    }

    /** 提前提醒 4 档的展示文案与对应天数（-1 不提前=当天到点响 / 1 / 3 / 7）。 */
    public static final String[] AHEAD_LABELS = {"不提前", "提前 1 天", "提前 3 天", "提前 7 天"};
    public static final int[] AHEAD_DAYS = {-1, 1, 3, 7};

    /** 提前提醒天数 → 分段下标。 */
    public static int aheadIndex(int days) {
        for (int i = 0; i < AHEAD_DAYS.length; i++) {
            if (AHEAD_DAYS[i] == days) {
                return i;
            }
        }
        return 0;
    }

    /** 锚点 [年,月,日]：提醒的起始日期（date 形如 2026年12月8日）；无年份时年 = 0。 */
    public static int[] anchorOf(Reminder r) {
        if (r == null) {
            return null;
        }
        java.util.regex.Matcher mt = java.util.regex.Pattern
                .compile("(?:(\\d{4})年)?(\\d{1,2})月(\\d{1,2})日")
                .matcher(r.date == null ? "" : r.date);
        if (!mt.find()) {
            return null;
        }
        int y = mt.group(1) == null ? 0 : Integer.parseInt(mt.group(1));
        int m = Integer.parseInt(mt.group(2));
        int d = Integer.parseInt(mt.group(3));
        if (m < 1 || m > 12 || d < 1 || d > 31) {
            return null;
        }
        // 兜底：非法锚点日（如手改 json 的 4月31日）钳到当月最后一天，避免 LocalDate.of 抛 DateTimeException
        // （旧排期就是 clamp 语义：2月29→2/28、4月31→4/30）。无年份时用平年 2000 求当月天数，只为防崩。
        d = Math.min(d, java.time.YearMonth.of(y > 0 ? y : 2000, m).lengthOfMonth());
        return new int[]{y, m, d};
    }

    /**
     * 这条提醒在公历 (y,m,d) 这一天是否命中（重复规则展开，不含提前提醒）。
     * 天/周类 = 锚点 + k×间隔天；月 = 每月同一日（月末钳制）、k×N 步进；年 = 每年同一月日（月末钳制）。
     * 打点与通知排期共用这一套，不要别处再写一份。
     */
    public static boolean firesOn(Reminder r, int y, int m, int d) {
        if (r == null) {
            return false;
        }
        int[] a = anchorOf(r);
        if (a == null) {
            return false;
        }
        int ay = a[0], am = a[1], ad = a[2];
        int idx = r.repeatIndex;
        if (idx == REPEAT_ONCE) {
            return am == m && ad == d && (ay == 0 || ay == y);
        }
        // 每天 / 每周 / 自定义 N 天·N 周：锚点 + k×间隔天
        int step = 0;
        if (idx == REPEAT_DAILY) {
            step = 1;
        } else if (idx == REPEAT_WEEKLY) {
            step = 7;
        } else if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_DAY) {
            step = Math.max(1, r.repeatN);
        } else if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_WEEK) {
            step = Math.max(1, r.repeatN) * 7;
        }
        if (step > 0) {
            int ayy = ay == 0 ? y : ay;
            java.time.LocalDate anchor = java.time.LocalDate.of(ayy, am, ad);
            java.time.LocalDate day = java.time.LocalDate.of(y, m, d);
            long diff = java.time.temporal.ChronoUnit.DAYS.between(anchor, day);
            return diff >= 0 && diff % step == 0;
        }
        if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_MONTH) {
            int n = Math.max(1, r.repeatN);
            int ayy = ay == 0 ? y : ay;
            int dm = y * 12 + (m - 1);
            int amm = ayy * 12 + (am - 1);
            int diff = dm - amm;
            return diff >= 0 && diff % n == 0 && d == clampDay(y, m, ad);
        }
        if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_YEAR) {
            int n = Math.max(1, r.repeatN);
            int ayy = ay == 0 ? y : ay;
            int diff = y - ayy;
            return diff >= 0 && diff % n == 0 && m == am && d == clampDay(y, m, ad);
        }
        return false;
    }

    /**
     * 下一次触发时刻（毫秒），0 = 不再触发。与 {@link #firesOn} 共用同一套重复展开规则；
     * 时刻取提醒的 time（无则 09:00）。通知排期从这里拿，别处不要另写一份。
     */
    public static long nextOccurrence(Reminder r, long now) {
        // 提前提醒：通知在「出现日 − N」响（N≥1）；N=-1（不提醒）就在出现日响。列表/打点不体现。
        return nextOccurrenceAt(r, now, r.aheadIdx > 0 ? r.aheadIdx : 0);
    }

    /** 排期核心：shift 为提前天数（0=当天），返回触发时刻毫秒，0=不再触发。 */
    private static long nextOccurrenceAt(Reminder r, long now, int shift) {
        if (r == null) {
            return 0;
        }
        int[] a = anchorOf(r);
        if (a == null) {
            return 0;
        }
        int ay = a[0], am = a[1], ad = a[2];
        int hh = 9, mm = 0;
        java.util.regex.Matcher cm = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{2})")
                .matcher((r.time == null ? "" : r.time) + " " + (r.when == null ? "" : r.when));
        if (cm.find()) {
            hh = Integer.parseInt(cm.group(1));
            mm = Integer.parseInt(cm.group(2));
        }
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDateTime nowL = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime();
        java.time.LocalTime time = java.time.LocalTime.of(hh, mm);
        java.time.LocalDate anchor = java.time.LocalDate.of(ay == 0 ? nowL.getYear() : ay, am, ad);

        int idx = r.repeatIndex;
        if (idx == REPEAT_ONCE) {
            java.time.LocalDateTime at = java.time.LocalDateTime.of(anchor.minusDays(shift), time);
            return at.isAfter(nowL) ? at.atZone(zone).toInstant().toEpochMilli() : 0;
        }
        int step = 0;
        if (idx == REPEAT_DAILY) {
            step = 1;
        } else if (idx == REPEAT_WEEKLY) {
            step = 7;
        } else if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_DAY) {
            step = Math.max(1, r.repeatN);
        } else if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_WEEK) {
            step = Math.max(1, r.repeatN) * 7;
        }
        if (step > 0) {
            long since = java.time.temporal.ChronoUnit.DAYS.between(anchor, nowL.toLocalDate());
            long start = Math.max(0, (since + shift) / step - 1);
            for (long i = start; ; i++) {
                java.time.LocalDate cand = anchor.plusDays(i * step).minusDays(shift);
                if (java.time.LocalDateTime.of(cand, time).isAfter(nowL)) {
                    return java.time.LocalDateTime.of(cand, time).atZone(zone).toInstant().toEpochMilli();
                }
                if (i - start > step + 2) {
                    return 0;
                }
            }
        }
        if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_MONTH) {
            int n = Math.max(1, r.repeatN);
            java.time.YearMonth anchorYm = java.time.YearMonth.from(anchor);
            java.time.YearMonth nowYm = java.time.YearMonth.from(nowL);
            long diff = java.time.temporal.ChronoUnit.MONTHS.between(anchorYm, nowYm);
            long start = Math.max(0, diff / n - 1);
            for (long i = start; ; i++) {
                java.time.YearMonth ym = anchorYm.plusMonths(i * n);
                java.time.LocalDate cand = ym.atDay(Math.min(ad, ym.lengthOfMonth())).minusDays(shift);
                if (java.time.LocalDateTime.of(cand, time).isAfter(nowL)) {
                    return java.time.LocalDateTime.of(cand, time).atZone(zone).toInstant().toEpochMilli();
                }
                if (i - start > n + 2) {
                    return 0;
                }
            }
        }
        if (idx == REPEAT_CUSTOM && r.repeatUnit == UNIT_YEAR) {
            int n = Math.max(1, r.repeatN);
            int by = anchor.getYear();
            int nowY = nowL.getYear();
            long diff = nowY - by;
            long start = Math.max(0, diff / n - 1);
            for (long i = start; ; i++) {
                int candYear = by + (int) (i * n);
                int cd = Math.min(ad, java.time.YearMonth.of(candYear, am).lengthOfMonth());
                java.time.LocalDate cand = java.time.LocalDate.of(candYear, am, cd).minusDays(shift);
                if (java.time.LocalDateTime.of(cand, time).isAfter(nowL)) {
                    return java.time.LocalDateTime.of(cand, time).atZone(zone).toInstant().toEpochMilli();
                }
                if (i - start > n + 2) {
                    return 0;
                }
            }
        }
        return 0;
    }

    /** 从 from（含）起，这条提醒下一次命中的公历日（列表展示用，不体现提前）；不再触发返回 null。 */
    public static java.time.LocalDate nextFireDate(Reminder r, java.time.LocalDate from) {
        long fromMs = from.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - 1L;
        long t = nextOccurrenceAt(r, fromMs, 0);
        if (t <= 0) {
            return null;
        }
        return java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
    }

    /** 即将到来的周岁：下一次生日年份 − 出生年（29 岁的人显示「30 岁生日」）。无生日/非法返回 -1。 */
    public static int nextAge(Member m) {
        int[] nb = nextBirthdayOf(m);
        if (nb == null || m == null || m.birth == null || !m.birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return -1;
        }
        int by = Integer.parseInt(m.birth.substring(0, 4));
        int age = nb[0] - by;
        return age < 0 ? -1 : age;
    }

    public static final class Property {
        public String name = "";
        public String room = "";
        public String area = "";
        public String layout = "";
        public String deliver = "";
        public String certNo = "";
        public String address = "";
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳。 */
        public long updatedAtMs = 0;

        public String house() {
            String h = (name + " " + room).trim();
            return h.isEmpty() ? "还没有填写房产信息" : h;
        }

        public String brief() {
            String b = (area.isEmpty() ? "" : area + "㎡") + (layout.isEmpty() ? "" : " · " + layout);
            return b.isEmpty() || b.equals(" · ") ? "点开填写小区与户型" : b.replaceFirst("^ · ", "");
        }

        public String meta() {
            String m = area.isEmpty() ? "" : area + "㎡";
            m += layout.isEmpty() ? "" : " · " + layout;
            m += deliver.isEmpty() ? "" : " · " + deliver;
            return m.isEmpty() ? "面积 / 户型 / 交付时间待填写" : m.replaceFirst("^ · ", "");
        }
    }

    public static final class Doc {
        public String id;
        public String name;
        public String note;
        public String date;
        public long size;
        public String file;
        /** 关联的家庭成员姓名（证件专用；与 Data.MEMBERS.name 一致）。 */
        public java.util.List<String> members = new java.util.ArrayList<>();
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳。 */
        public long updatedAtMs = 0;
        /** 云端 UUID（同步回填）；null = 尚未同步。 */
        public String cloudId = null;

        public Doc(String id, String name, String note, String date, long size, String file) {
            this.id = id;
            this.name = name;
            this.note = note;
            this.date = date;
            this.size = size;
            this.file = file;
        }

        public boolean hasFile() {
            return file != null && !file.isEmpty();
        }
    }

    public static final class WelfareCard {
        public String name;
        public String link;
        public String cardNo;
        public String password;
        /** 记录级最后修改时间（ms, UTC），0 = 无时间戳。 */
        public long updatedAtMs = 0;
        /** 云端 UUID（同步回填）；null = 尚未同步。 */
        public String cloudId = null;

        public WelfareCard(String name, String link, String cardNo, String password) {
            this.name = name;
            this.link = link;
            this.cardNo = cardNo;
            this.password = password;
        }
    }

    /** 该成员关联的证件（Data.CERTS 里 members 含该姓名，只算证件不算合同），按 date 倒序。 */
    public static List<Doc> certDocsOf(String name) {
        List<Doc> out = new ArrayList<>();
        if (name == null || name.isEmpty()) {
            return out;
        }
        for (Doc d : CERTS) {
            if (d.members != null && d.members.contains(name)) {
                out.add(d);
            }
        }
        out.sort((a, b) -> {
            String da = a.date == null ? "" : a.date;
            String db = b.date == null ? "" : b.date;
            return db.compareTo(da);
        });
        return out;
    }

    /** 成员移出/删除时同步把证件关联成员里的该名字移除（避免详情里显示不存在的成员）。 */
    public static void removeMemberFromCerts(String name) {
        if (name == null || name.isEmpty()) {
            return;
        }
        for (Doc d : CERTS) {
            if (d.members == null) {
                continue;
            }
            java.util.Iterator<String> it = d.members.iterator();
            while (it.hasNext()) {
                if (name.equals(it.next())) {
                    it.remove();
                }
            }
        }
    }

    /** 成员改名时同步证件关联成员里的旧名 → 新名（否则改名后关联证件全丢）。 */
    public static void renameMemberInCerts(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.isEmpty() || oldName.equals(newName)) {
            return;
        }
        for (Doc d : CERTS) {
            if (d.members == null) {
                continue;
            }
            // 旧名替换成新名
            for (int i = 0; i < d.members.size(); i++) {
                if (oldName.equals(d.members.get(i))) {
                    d.members.set(i, newName);
                }
            }
            // 去重：新名在同一个 members 数组里只保留一次（如已有「李四姐」又要把「李四」改成「李四姐」）
            java.util.Iterator<String> it = d.members.iterator();
            boolean seen = false;
            while (it.hasNext()) {
                if (newName.equals(it.next())) {
                    if (seen) {
                        it.remove();
                    } else {
                        seen = true;
                    }
                }
            }
        }
    }

    public static final class Update {
        public String who;
        public String what;
        public String when;
        public long at;

        public Update(String who, String what, String when, long at) {
            this.who = who;
            this.what = what;
            this.when = when;
            this.at = at;
        }
    }

    public static final List<Member> MEMBERS = new ArrayList<>();
    public static final List<Note> NOTES = new ArrayList<>();
    public static final List<Bill> BILLS = new ArrayList<>();
    public static final List<Reminder> REMINDERS = new ArrayList<>();
    public static final List<Doc> CONTRACTS = new ArrayList<>();
    public static final List<Doc> CERTS = new ArrayList<>();
    public static final List<Update> UPDATES = new ArrayList<>();
    public static final List<WelfareCard> WELFARE = new ArrayList<>();

    public static final Property PROPERTY = new Property();
    public static final org.json.JSONObject SETTINGS = new org.json.JSONObject();
    public static final Member ME = new Member("我", "户主", "", "");

    public static final String BIRTH_PREFIX = "生日提醒 · ";

    /** 32 位十六进制随机 uid：提醒的跨设备稳定身份（不用 id/title，避免两端首条 id=1 误合并）。 */
    public static String newUid() {
        return com.home.assistant.data.friend.FriendIds.newUid();
    }
    /** 生日提醒 note 的系统生成格式；只有长这样才允许迁移时同步首段日期，用户改过的正文原样保留。 */
    private static final java.util.regex.Pattern BIRTH_NOTE =
            java.util.regex.Pattern.compile("^\\d{4}年\\d{1,2}月\\d{1,2}日 · 每年 · 本机提醒$");

    /** 下一个可用的提醒标识（现有最大值 + 1）。 */
    public static int nextReminderId() {
        int max = 0;
        for (Reminder r : REMINDERS) {
            max = Math.max(max, r.id);
        }
        return max + 1;
    }

    /** 惰性补齐 Note.uid：空时先取 cloudId、再取新 UUID；只在内存改，落盘由保存时统一写（不单独写文件）。 */
    public static void ensureNoteUid(Note n) {
        if (n.uid == null || n.uid.isEmpty()) {
            n.uid = (n.cloudId != null && !n.cloudId.isEmpty())
                    ? n.cloudId
                    : java.util.UUID.randomUUID().toString();
        }
    }

    /** 显示用标题：空标题（主要来自 Web 新建，含纯空白）显示「（无标题）」。 */
    public static String noteTitle(Note n) {
        String t = n.title == null ? "" : n.title;
        return t.trim().isEmpty() ? "（无标题）" : t;
    }

    /**
     * 笔记显示的更新时间：以每条自身 updatedAtMs 为准（不再拼共享的 time 文案）。
     * <60 秒「刚刚」、当天「今天 HH:mm」、同年「M月d日」、更早「yyyy年M月d日」；
     * updatedAtMs<=0 时回退老数据里的 time（不批量改写），仍空显示「—」。
     */
    public static String noteTimeText(Note n) {
        long at = n.updatedAtMs;
        if (at <= 0) {
            String t = n.time == null ? "" : n.time.trim();
            return t.isEmpty() ? "—" : t;
        }
        if (System.currentTimeMillis() - at < 60_000L) {
            return "刚刚";
        }
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        Calendar now = Calendar.getInstance();
        if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                && c.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) {
            return "今天 " + new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(at));
        }
        if (c.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
            return new SimpleDateFormat("M月d日", Locale.getDefault()).format(new Date(at));
        }
        return new SimpleDateFormat("yyyy年M月d日", Locale.getDefault()).format(new Date(at));
    }

    /** 老数据 / 老备份没有 id 的补一个，保证每条提醒都有稳定标识。 */
    public static void ensureReminderIds() {
        int next = nextReminderId();
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (Reminder r : REMINDERS) {
            // 没有 id，或 id 已被别的提醒占用（导入的备份可能撞号）→ 换个新号，保证唯一
            if (r.id <= 0 || !seen.add(r.id)) {
                r.id = next++;
                seen.add(r.id);
            }
        }
    }

    public static void dropBirthday(String name) {
        REMINDERS.removeIf(r -> r.title.equals(BIRTH_PREFIX + name));
    }

    public static void syncBirthday(Member m, String oldName) {
        String old = BIRTH_PREFIX + (oldName == null || oldName.isEmpty() ? m.name : oldName);
        Reminder found = null;
        for (Reminder r : REMINDERS) {
            if (r.title.equals(old)) {
                found = r;
                break;
            }
        }
        String birth = m.birth == null ? "" : m.birth;
        if (!birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
            if (found != null) {
                REMINDERS.remove(found);
            }
            return;
        }
        String when = birth + " 09:00";
        int bm = Integer.parseInt(birth.substring(5, 7));
        int bd = Integer.parseInt(birth.substring(8, 10));
        if (found == null) {
            found = new Reminder(BIRTH_PREFIX + m.name, "", when, "每年", 1);
            found.id = nextReminderId();
            REMINDERS.add(0, found);
        }
        found.title = BIRTH_PREFIX + m.name;
        // S39 / P2-1：老数据或「刚加成员」的生日提醒可能还没 uid，这里补齐（不改 id/标题）
        if (found.uid == null || found.uid.isEmpty()) {
            found.uid = newUid();
        }
        int[] nextDate = nextBirthdayOf(m);
        if (nextDate == null) {
            REMINDERS.remove(found);
            return;
        }
        String next = nextDate[0] + "年" + nextDate[1] + "月" + nextDate[2] + "日";
        found.note = next + " · 每年 · 本机提醒";
        found.when = when;
        // C4：date 存「下一次生日」而不是出生年；只存出生年的话，改成不重复后日期会落到 2010 年，永远不再触发
        found.date = next;
        found.time = "09:00";
        found.repeat = "每年";
        // 生日提醒 = 每年一次，用新重复模型表达成「自定义 · 每 1 年」；
        // repeatIndex 的语义本轮已改（1 = 每天），不改成 3 会被当成每天响。
        found.repeatIndex = REPEAT_CUSTOM;
        found.repeatN = 1;
        found.repeatUnit = UNIT_YEAR;
        // 生日提前提醒现在只走通知排期：把成员的 birthAheadIdx 同步到生日提醒的 aheadIdx
        found.aheadIdx = m.birthAheadIdx;
    }

    /**
     * 下一次生日的公历 {y,m,d}：农历生日按「目标农历年」折算（闰月按平月、小月三十取廿九），
     * 公历生日按现状（2 月 29 日在平年取 2 月 28）。无生日 / 非法返回 null。
     */
    public static int[] nextBirthdayOf(Member m) {
        if (m == null) {
            return null;
        }
        int[] l = m.lunarParts();
        if (l != null) {
            int[] lunarToday = Lunar.solarToLunar(year(), month(), day());
            int ly = lunarToday == null ? year() : lunarToday[0];
            int[] a = Lunar.fold(l[0], l[1], ly);
            if (a != null && !before(a[0], a[1], a[2])) {
                return a;
            }
            return Lunar.fold(l[0], l[1], ly + 1);
        }
        String birth = m.birth == null ? "" : m.birth;
        if (!birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return null;
        }
        int bm = Integer.parseInt(birth.substring(5, 7));
        int bd = Integer.parseInt(birth.substring(8, 10));
        int y = year();
        if (bm * 100 + clampDay(y, bm, bd) < month() * 100 + day()) {
            y++;
        }
        return new int[]{y, bm, clampDay(y, bm, bd)};
    }

    /** 把「今天」之前就算已过（当天算没过）。 */
    private static boolean before(int y, int m, int d) {
        int today = year() * 10000 + month() * 100 + day();
        return y * 10000 + m * 100 + d < today;
    }

    /** 目标年的该月没有这一天时取当月最后一天（2/29 平年 → 2/28）。 */
    private static int clampDay(int y, int m, int d) {
        int max = java.time.YearMonth.of(y, m).lengthOfMonth();
        return Math.min(d, max);
    }

    /** 今年生日还没过就是今年，当天也算今年；已过则明年。2 月 29 日在平年由排期侧钳到 2 月 28 日。 */
    private static String nextBirthday(int m, int d) {
        int y = year();
        if (m * 100 + d < month() * 100 + day()) {
            y++;
        }
        return y + "年" + m + "月" + d + "日";
    }

    /**
     * C4 迁移：只把 date 换成「下一次生日」。
     * time / when / repeat / repeatIndex / tail 一律保留用户的值（老实现调 syncBirthday 会全量重置）；
     * note 也保留，只有当它仍是系统生成的固定格式（「日期 · 每年 · 本机提醒」）时，才把首段日期同步成新 date。
     */
    private static void migrateBirthdayDate(Member m, Reminder r) {
        String birth = m.birth == null ? "" : m.birth;
        if (!birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return;
        }
        int bm = Integer.parseInt(birth.substring(5, 7));
        int bd = Integer.parseInt(birth.substring(8, 10));
        String next = nextBirthday(bm, bd);
        r.date = next;
        if (r.note != null && BIRTH_NOTE.matcher(r.note).matches()) {
            r.note = next + " · 每年 · 本机提醒";
        }
    }

    private static int yearOf(String date) {
        if (date == null) {
            return 0;
        }
        java.util.regex.Matcher mt = java.util.regex.Pattern.compile("^(\\d{4})[-年/]").matcher(date.trim());
        return mt.find() ? Integer.parseInt(mt.group(1)) : 0;
    }

    public static int fillBirthdays() {
        int added = 0;
        for (Member m : MEMBERS) {
            if (m.birth == null || !m.birth.matches("\\d{4}-\\d{2}-\\d{2}")) {
                continue;
            }
            boolean has = false;
            for (Reminder r : REMINDERS) {
                if (r.title.equals(BIRTH_PREFIX + m.name)) {
                    has = true;
                    break;
                }
            }
            if (!has) {
                syncBirthday(m, m.name);
                added++;
                continue;
            }
            // 迁移：老数据里 date 停在出生年，年份早于今年就重算一次；其余字段不动，避免覆盖用户改过的设置
            Reminder found = null;
            for (Reminder r : REMINDERS) {
                if (r.title.equals(BIRTH_PREFIX + m.name)) {
                    found = r;
                    break;
                }
            }
            // 生日提前提醒只走通知排期：每次加载都把成员级 birthAheadIdx 同步进生日提醒的 aheadIdx
            found.aheadIdx = m.birthAheadIdx;
            int stored = yearOf(found.date);
            if (stored <= 0 || stored < year()) {
                migrateBirthdayDate(m, found);
                added++;
            }
        }
        return added;
    }

    public static void log(String who, String what) {
        UPDATES.add(0, new Update(who, what, new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date()), System.currentTimeMillis()));
        while (UPDATES.size() > 30) {
            UPDATES.remove(UPDATES.size() - 1);
        }
    }

    public static void clearSettings() {
        java.util.List<String> keys = new java.util.ArrayList<>();
        java.util.Iterator<String> it = SETTINGS.keys();
        while (it.hasNext()) {
            keys.add(it.next());
        }
        for (String k : keys) {
            SETTINGS.remove(k);
        }
    }

    /** 清空业务数据（清空数据功能用）：列表/房产/设置/昵称回「我」。不动验证设置（app_lock）。 */
    public static void clearAll() {
        MEMBERS.clear();
        NOTES.clear();
        BILLS.clear();
        REMINDERS.clear();
        CERTS.clear();
        CONTRACTS.clear();
        UPDATES.clear();
        WELFARE.clear();
        PROPERTY.name = "";
        PROPERTY.room = "";
        PROPERTY.area = "";
        PROPERTY.layout = "";
        PROPERTY.deliver = "";
        PROPERTY.certNo = "";
        PROPERTY.address = "";
        PROPERTY.updatedAtMs = 0;
        clearSettings();
        ME.name = "我";
    }

    /** 更新时间戳（防倒退）：新值 = max(now, 旧值+1)，保证单调不减。超前（now 远小于旧值）不修正，记 P3，靠同步「云端优先」兜底。 */
    public static long nextUpdatedAt(long old) {
        long now = System.currentTimeMillis();
        return now > old ? now : old + 1;
    }

    /** settings 单键时间戳：key 级带前缀键（__updatedAtMs__<key>），同步白名单过滤、Web 不显示。 */
    public static void touchSetting(String key) {
        try {
            SETTINGS.put("__updatedAtMs__" + key, System.currentTimeMillis());
        } catch (org.json.JSONException e) {
            android.util.Log.w("Data", "touchSetting failed", e);
        }
    }

    /** 是否为 settings 内部时间戳键（同步白名单 / Web 展示要过滤掉，不当业务设置）。 */
    public static boolean isTsKey(String key) {
        return key != null && key.startsWith("__updatedAtMs__");
    }

    public static boolean on(String key, boolean fallback) {
        return SETTINGS.optBoolean(key, fallback);
    }

    public static int num(String key, int fallback) {
        return SETTINGS.optInt(key, fallback);
    }

    public static String str(String key, String fallback) {
        String v = SETTINGS.optString(key, "");
        return v.isEmpty() ? fallback : v;
    }

    public static void set(String key, Object value) {
        try {
            SETTINGS.put(key, value);
            // 设置变更写 key 级时间戳（__updatedAtMs__<key>），供同步白名单过滤；排除时间戳键自身避免递归
            if (!isTsKey(key)) {
                touchSetting(key);
            }
        } catch (org.json.JSONException e) {
            android.util.Log.w("Data", "set failed", e);
        }
    }

    public static String sizeText(long bytes) {
        if (bytes <= 0) {
            return "未附原文件";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format(Locale.CHINA, "%.1f KB", bytes / 1024f);
        }
        return String.format(Locale.CHINA, "%.1f MB", bytes / 1048576f);
    }

    public static String idGroups(String id) {
        String d = id.replaceAll("\\s", "");
        if (d.length() != 18) {
            return id;
        }
        return d.substring(0, 3) + " " + d.substring(3, 6) + " " + d.substring(6, 10) + " "
                + d.substring(10, 14) + " " + d.substring(14, 18);
    }

    /** 手机号分段展示：只去空格/连字符后恰好 11 位纯数字才 3-4-4（138 1234 5678）；含字母或非 11 位原样返回；null 返回 null。 */
    public static String phoneGroups(String phone) {
        if (phone == null) {
            return null;
        }
        String d = phone.replace(" ", "").replace("-", "");
        if (!d.matches("\\d{11}")) {
            return phone;
        }
        return d.substring(0, 3) + " " + d.substring(3, 7) + " " + d.substring(7);
    }

    private Data() {
    }
}
