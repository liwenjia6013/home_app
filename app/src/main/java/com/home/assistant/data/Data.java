package com.home.assistant.data;

import com.home.assistant.R;

import java.util.ArrayList;
import java.util.List;

public final class Data {
    public static final String ADDRESS = "杭州市西湖区文三路 199 号 3 幢 2 单元 1201 室";
    public static final String HOUSE = "文三家园 3 幢 1201 室";
    public static final String HOUSE_META = "89.6㎡ · 三室两厅 · 2019 年 6 月交付";
    public static final String CERT_NO = "浙(2019)杭州市不动产权第 0231886 号";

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
            if (birth == null || birth.length() < 4) {
                return "";
            }
            int year = Integer.parseInt(birth.substring(0, 4));
            return (YEAR - year) + " 岁";
        }

        public String sub() {
            String phone = phones.isEmpty() ? "" : maskPhone(phones.get(0));
            if ("子女".equals(role)) {
                return "出生 " + birth + (phone.isEmpty() ? "" : " · " + phone);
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
        public int repeatIndex;

        public Reminder(String title, String note, String when, String repeat, int repeatIndex) {
            this.title = title;
            this.note = note;
            this.when = when;
            this.repeat = repeat;
            this.repeatIndex = repeatIndex;
        }
    }

    public static final class Doc {
        public String name;
        public String meta;

        public Doc(String name, String meta) {
            this.name = name;
            this.meta = meta;
        }
    }

    public static final class Update {
        public String who;
        public String what;
        public String when;

        public Update(String who, String what, String when) {
            this.who = who;
            this.what = what;
            this.when = when;
        }
    }

    public static final List<Member> MEMBERS = new ArrayList<>();
    public static final List<Note> NOTES = new ArrayList<>();
    public static final List<Bill> BILLS = new ArrayList<>();
    public static final List<Reminder> REMINDERS = new ArrayList<>();
    public static final List<Doc> CONTRACTS = new ArrayList<>();
    public static final List<Doc> CERTS = new ArrayList<>();
    public static final List<Update> UPDATES = new ArrayList<>();

    public static final Member ME = new Member("李晓", "户主", "1988-02-11", "330106198802112111", "138****6688");
    public static final int MONTH = 6;
    public static final int YEAR = 2026;
    public static final int TODAY = 15;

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

        REMINDERS.add(new Reminder("自定义提醒 · 宽带年费", "2026-03-15 09:00 · 每 1 年 · 已关联宽带账号", "2026-03-15 09:00", "每 1 年", 1));
        REMINDERS.add(new Reminder("自定义提醒 · 车辆年检", "6月28日 09:00 · 提前 3 天 · 推送给全家人", "6月28日 09:00", "每年", 1));

        CONTRACTS.add(new Doc("商品房买卖合同.pdf", "签署于 2019-03-15 · 36 页"));
        CONTRACTS.add(new Doc("装修施工合同.pdf", "签署于 2019-07-02 · 含保修条款"));
        CONTRACTS.add(new Doc("车位租赁协议.pdf", "有效期至 2026-12-31 · B2-088"));

        CERTS.add(new Doc("不动产权证", "2019-06 存档"));
        CERTS.add(new Doc("契税完税证明", "2019-06 存档"));
        CERTS.add(new Doc("收房确认单", "2019-06-30 存档"));
        CERTS.add(new Doc("维修基金发票", "2019-06 存档"));

        UPDATES.add(new Update("王雨桐", "更新「装修保修要点」", "今天 08:32"));
        UPDATES.add(new Update("李晓", "上传「车位租赁协议」", "6月10日"));
        UPDATES.add(new Update("陈桂芳", "新增「周末采购清单」", "6月12日"));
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
