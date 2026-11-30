package com.home.assistant.data;

import com.home.assistant.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class Data {
    public static final int SCHEMA = 2;
    public static final String APP = "home.assistant";
    public static final int MONTH = 6;
    public static final int YEAR = 2026;
    public static final int TODAY = 15;

    public static final class Member {
        public String name;
        public String role;
        public String birth;
        public String id;

        public String note = "";
        public final List<String> phones = new ArrayList<>();

        public Member(String name, String role, String birth, String id, String... phones) {
            this.name = name;
            this.role = role;
            this.birth = birth;
            this.id = id;
            for (String p : phones) {
                this.phones.add(p);
            }
        }

        public String age() {
            // ponytail: 正则挡掉非法生日，parseInt 不再抛 NumberFormatException
            if (birth == null || !birth.matches("\\d{4}.*")) {
                return "";
            }
            return (YEAR - Integer.parseInt(birth.substring(0, 4))) + " 岁";
        }

        public String sub() {
            String phone = phones.isEmpty() ? "" : maskPhone(phones.get(0));
            if ("子女".equals(role)) {
                String b = birth == null || birth.isEmpty() ? "" : "出生 " + birth;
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

    public static int avatarOf(String name) {
        if ("李晓".equals(name)) {
            return R.drawable.av_li;
        }
        if ("王雨桐".equals(name)) {
            return R.drawable.av_wang;
        }
        if ("李沐阳".equals(name)) {
            return R.drawable.av_boy;
        }
        if ("陈桂芳".equals(name)) {
            return R.drawable.av_chen;
        }
        return 0;
    }

    public static final class Note {
        public String title;
        public String body;
        public String author;
        public String time;
        public boolean pinned;
        public String attach;
        public String attachFile = "";

        public Note(String title, String body, String author, String time, boolean pinned, String attach) {
            this.title = title;
            this.body = body;
            this.author = author;
            this.time = time;
            this.pinned = pinned;
            this.attach = attach;
        }
    }

    public static final class Bill {
        public String name;
        public String status;
        public String due;
        public int day;
        public String method;
        public boolean paid;

        public Bill(String name, String status, String due, int day, String method) {
            this.name = name;
            this.status = status;
            this.due = due;
            this.day = day;
            this.method = method;
        }

        public String days() {
            return "距到期 " + (day - TODAY) + " 天";
        }
    }

    public static final class Reminder {
        public String title;
        public String note;
        public String when;
        public String repeat;
        public String linked = "宽带与电视账号";
        public String date = "2026年3月15日";
        public String time = "09:00";
        public String tail = "";
        public int repeatIndex;

        public Reminder(String title, String note, String when, String repeat, int repeatIndex) {
            this.title = title;
            this.note = note;
            this.when = when;
            this.repeat = repeat;
            this.repeatIndex = repeatIndex;
        }
    }

    public static final class Property {
        public String name = "";
        public String room = "";
        public String area = "";
        public String layout = "";
        public String deliver = "";
        public String certNo = "";
        public String address = "";

        public String house() {
            return (name + " " + room).trim();
        }

        public String brief() {
            return area + "㎡ · " + layout;
        }

        public String meta() {
            return area + "㎡ · " + layout + " · " + deliver;
        }
    }

    public static final class Doc {
        public String id;
        public String name;
        public String note;
        public String date;
        public long size;
        public String file;
        public boolean remind;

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

    public static final Property PROPERTY = new Property();
    public static final org.json.JSONObject SETTINGS = new org.json.JSONObject();
    public static final Member ME = new Member("李晓", "户主", "1988-02-11", "330106198802112111", "138****6688");

    static {
        ME.note = "主缴费账户";
        MEMBERS.add(ME);
        Member wang = new Member("王雨桐", "配偶", "1990-08-23", "330106199008234222", "159****2210");
        wang.note = "共同管理";
        MEMBERS.add(wang);
        MEMBERS.add(new Member("李沐阳", "子女", "2017-04-12", "330106201704121234", "132 6800 0091", "135 8844 0092"));
        Member chen = new Member("陈桂芳", "长辈", "1958-11-06", "330106195811060333", "137****4471");
        chen.note = "紧急联系人 · 医保信息已存档";
        MEMBERS.add(chen);

        PROPERTY.name = "文三家园";
        PROPERTY.room = "3 幢 2 单元 1201";
        PROPERTY.area = "89.6";
        PROPERTY.layout = "三室两厅";
        PROPERTY.deliver = "2019 年 6 月交付";
        PROPERTY.certNo = "浙(2019)杭州市不动产权第 0231886 号";
        PROPERTY.address = "杭州市西湖区文三路 199 号 3 幢 2 单元 1201 室";

        NOTES.add(new Note("装修保修要点",
                "防水保修 5 年，墙面 2 年；师傅电话要留存，付款前拍好施工照片。\n维修基金发票放在档案里，报修时需要提供产权证复印件，最好提前复印 2 份备着。",
                "王雨桐", "编辑于今天 08:32", true, "保修卡.pdf"));
        NOTES.add(new Note("周末采购清单",
                "净水器滤芯 ×2、柠檬、洗衣凝珠；妈妈带的降压药快吃完了记得补。",
                "陈桂芳", "编辑于 6月12日", false, "采购清单.numbers"));
        NOTES.add(new Note("燃气开户材料清单",
                "带产权证、户主身份证复印件即可办理，复印件最好带 2 份，营业厅周末也开。",
                "李晓", "编辑于 6月10日", false, null));
        NOTES.add(new Note("宽带与电视账号",
                "宽带账号 057188****21，机顶盒 SN 末尾 0093，客服 10010。",
                "李晓", "编辑于 6月02日", true, null));
        NOTES.add(new Note("物业费缴纳记录",
                "2025 全年物业费 2.4 元/㎡，年缴有 5% 优惠，收据放在证件资料里。",
                "李晓", "编辑于 5月28日", false, null));
        NOTES.add(new Note("儿童医保报销流程",
                "住院先自费，出院带发票、清单、病历到区医保中心办理，30 个工作日到账。",
                "王雨桐", "编辑于 5月20日", false, "报销流程.png"));
        NOTES.add(new Note("车位租赁到期提醒",
                "B2-088，2026-12-31 到期，提前一个月联系物业续租。",
                "李晓", "编辑于 5月12日", false, null));
        NOTES.add(new Note("家电保修清单",
                "空调 6 年、冰箱 3 年、洗衣机 3 年，发票都在手机相册备份。",
                "陈桂芳", "编辑于 4月30日", false, null));
        NOTES.add(new Note("长辈体检安排",
                "每年 10 月，社区医院免费项目：血压、血糖、心电图，记得空腹。",
                "王雨桐", "编辑于 4月18日", false, null));
        NOTES.add(new Note("阳台防水返工",
                "2024 年返工一次，工人电话 137****9920，保修到 2029 年。",
                "李晓", "编辑于 3月26日", false, null));
        NOTES.add(new Note("家庭应急联系人",
                "物业 0571-8888****、燃气抢修 96777、电力 95598。",
                "李晓", "编辑于 3月02日", false, null));
        NOTES.add(new Note("每年体检提醒",
                "全家 10 月一起做体检，前一周别熬夜，报告统一放「证件资料」。",
                "王雨桐", "编辑于 2月20日", false, null));

        BILLS.add(new Bill("居民电费", "出账中", "6月18日", 18, "支付宝自动代扣"));
        BILLS.add(new Bill("居民水费", "已出账", "6月25日", 25, "微信生活缴费"));
        BILLS.add(new Bill("管道燃气", "已出账", "6月28日", 28, "营业厅柜台"));

        Data.Reminder broad = new Reminder("自定义提醒 · 宽带年费", "2026-03-15 09:00 · 每 1 年 · 已关联宽带账号", "2026-03-15 09:00", "每 1 年", 1);
        Data.Reminder car = new Reminder("自定义提醒 · 车辆年检", "6月28日 09:00 · 提前 3 天 · 推送给全家人", "6月28日 09:00", "每年", 1);
        car.date = "6月28日";
        REMINDERS.add(broad);
        REMINDERS.add(car);

        CONTRACTS.add(new Doc("d1", "商品房买卖合同.pdf", "签署于 2019-03-15 · 36 页", "2019-03-15", 0, null));
        CONTRACTS.add(new Doc("d2", "装修施工合同.pdf", "签署于 2019-07-02 · 含保修条款", "2019-07-02", 0, null));
        CONTRACTS.add(new Doc("d3", "车位租赁协议.pdf", "有效期至 2026-12-31 · B2-088", "2024-01-01", 0, null));

        CERTS.add(new Doc("d4", "不动产权证", "2019-06 存档", "2019-06-30", 0, null));
        CERTS.add(new Doc("d5", "契税完税证明", "2019-06 存档", "2019-06-30", 0, null));
        CERTS.add(new Doc("d6", "收房确认单", "2019-06-30 存档", "2019-06-30", 0, null));
        CERTS.add(new Doc("d7", "维修基金发票", "2019-06 存档", "2019-06-30", 0, null));
        for (Doc d : CERTS) {
            d.remind = true;
        }

        UPDATES.add(new Update("王雨桐", "更新「装修保修要点」", "今天 08:32", 0));
        UPDATES.add(new Update("陈桂芳", "新增「周末采购清单」", "6月12日", 0));
        UPDATES.add(new Update("李晓", "上传「车位租赁协议」", "6月10日", 0));

        fillBirthdays();
    }

    public static final String BIRTH_PREFIX = "生日提醒 · ";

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
        if (found == null) {
            found = new Reminder(BIRTH_PREFIX + m.name, "", when, "每年", 1);
            REMINDERS.add(0, found);
        }
        found.title = BIRTH_PREFIX + m.name;
        found.note = when + " · 每年 · 推送给全家人";
        found.when = when;
        found.date = birth.substring(0, 4) + "年" + Integer.parseInt(birth.substring(5, 7))
                + "月" + Integer.parseInt(birth.substring(8, 10)) + "日";
        found.time = "09:00";
        found.repeat = "每年";
        found.repeatIndex = 1;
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

    public static int pinnedCount() {
        int n = 0;
        for (Note x : NOTES) {
            if (x.pinned) {
                n++;
            }
        }
        return n;
    }

    public static String idGroups(String id) {
        String d = id.replaceAll("\\s", "");
        if (d.length() != 18) {
            return id;
        }
        return d.substring(0, 3) + " " + d.substring(3, 6) + " " + d.substring(6, 10) + " "
                + d.substring(10, 14) + " " + d.substring(14, 18);
    }

    private Data() {
    }
}
