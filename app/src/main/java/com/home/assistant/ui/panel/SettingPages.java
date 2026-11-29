package com.home.assistant.ui.panel;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.Data;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

public final class SettingPages {
    private SettingPages() {
    }

    public static class Setup extends Page {
        public Setup(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();
            LinearLayout head = Ui.row();
            LinearLayout left = Ui.col();
            left.addView(Ui.text("个人与系统", 11f, Ui.INK3, false));
            TextView t = Ui.title("设置", 24f);
            t.setPadding(0, Ui.dp(6), 0, 0);
            left.addView(t);
            head.addView(left, Ui.weight(0, 1f));
            add(head, 12);

            LinearLayout profile = Ui.card();
            LinearLayout row = Ui.row();
            row.addView(Ui.circle(R.drawable.family, 54));
            LinearLayout col = Ui.col();
            col.addView(Ui.title(Data.ME.name, 16f));
            TextView meta = Ui.text("138****6688 · 家庭创建者", 11f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 15, Ui.INK3));
            profile.addView(row);
            Ui.tap(profile, v -> {
                act.push(new Profile(act));
            });
            add(profile, 4);

            LinearLayout stats = Ui.card();
            LinearLayout statsRow = Ui.row();
            statsRow.addView(stat("36", "缴费记录"));
            statsRow.addView(stat("7", "存档文件"));
            statsRow.addView(stat("4", "家庭成员"));
            stats.addView(statsRow);
            add(stats, 12);

            LinearLayout menu = Ui.card();
            menu.addView(menuRow("lock", "账号与安全", "已开启指纹锁", v -> {
                act.push(new Security(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("cloud", "云端备份", "今天 08:00", v -> {
                act.push(new Backup(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("shield", "隐私与权限", null, v -> {
                act.push(new Privacy(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("info", "关于家庭小管家", "v2.4.1", v -> {
                act.push(new About(act));
            }));
            add(menu, 12);

            TextView logout = Ui.ghost("退出登录");
            logout.setTextColor(Ui.DANGER);
            logout.setGravity(Gravity.CENTER);
            Ui.tap(logout, v -> {
                Overlay.confirm(act, "退出登录？", "退出后本地缓存将清空，家庭其他成员不受影响，下次进入需重新验证指纹。", "退出登录", true, () -> {
                    act.popToTab();
                    act.showTab(0);
                    Overlay.toast(act, "已退出登录 · 演示版无登录页");
                });
            });
            add(logout, 18);
        }

        private View stat(String num, String label) {
            LinearLayout col = Ui.col();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView n = Ui.title(num, 18f);
            n.setGravity(Gravity.CENTER);
            col.addView(n);
            TextView l = Ui.text(label, 10.5f, Ui.INK3, false);
            l.setGravity(Gravity.CENTER);
            l.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(l);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            col.setLayoutParams(lp);
            return col;
        }

        private View menuRow(String icon, String title, String value, View.OnClickListener l) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.addView(Ui.iconTile(icon, 34, Ui.TINT_SAND, Ui.INK2));
            TextView t = Ui.text(title, 13.5f, Ui.INK, false);
            t.setPadding(Ui.dp(12), 0, 0, 0);
            row.addView(t, Ui.weight(0, 1f));
            if (value != null) {
                TextView v = Ui.text(value, 11f, Ui.INK3, false);
                v.setPadding(0, 0, Ui.dp(6), 0);
                row.addView(v);
            }
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(row, l);
            return row;
        }
    }

    public static class Profile extends Page {
        public Profile(HomeActivity a) {
            super(a, "个人资料", null, null);
        }

        @Override
        protected void build() {
            LinearLayout head = Ui.col();
            head.setGravity(Gravity.CENTER_HORIZONTAL);
            head.setPadding(0, Ui.dp(14), 0, 0);
            View avatar = Ui.circle(R.drawable.family, 84);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(84));
            alp.gravity = Gravity.CENTER_HORIZONTAL;
            avatar.setLayoutParams(alp);
            head.addView(avatar);
            TextView change = Ui.text("更换头像", 11.5f, Ui.BRAND, true);
            change.setGravity(Gravity.CENTER);
            change.setPadding(0, Ui.dp(10), 0, 0);
            head.addView(change);
            Ui.tap(change, v -> {
                Overlay.toast(act, "打开系统相册");
            });
            add(head, 4);

            add(Ui.section("账号资料", null), 12);
            LinearLayout card = Ui.card();
            card.addView(Ui.kvRow("昵称", Data.ME.name));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("手机号", "138****6688"));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("家庭角色", "户主（创建者）"));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("加入时间", "2023 年 5 月"));
            add(card);
        }
    }

    public static class Security extends Page {
        public Security(HomeActivity a) {
            super(a, "账号与安全", null, null);
        }

        @Override
        protected void build() {
            LinearLayout card = Ui.card();
            card.addView(Ui.kvRow("绑定手机", "138****6688"));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("登录密码", "已设置"));
            card.addView(Ui.divider());
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            row.addView(Ui.text("指纹锁", 12.5f, Ui.INK3, false), Ui.weight(0, 1f));
            row.addView(new Toggle(Ui.ctx(), true));
            card.addView(row);
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("登录设备", "iPhone · 2 台"));
            add(card, 2);

            LinearLayout note = Ui.card(Ui.TINT_SAND, 16, 14);
            TextView t = Ui.text("指纹锁已开启，打开 App 或切换账号时需验证", 11.5f, Ui.INK2, false);
            t.setLineSpacing(Ui.dp(4), 1f);
            note.addView(t);
            TextView t2 = Ui.text("发现陌生设备可远程下线，密码建议每半年更换一次", 10.5f, Ui.INK3, false);
            t2.setLineSpacing(Ui.dp(3), 1f);
            t2.setPadding(0, Ui.dp(6), 0, 0);
            note.addView(t2);
            add(note, 14);
        }
    }

    public static class Backup extends Page {
        public Backup(HomeActivity a) {
            super(a, "云端备份", null, null);
        }

        @Override
        protected void build() {
            LinearLayout status = Ui.card(Ui.TINT_SAGE, 16, 16);
            LinearLayout row = Ui.row();
            row.addView(Ui.iconTile("cloud", 36, Ui.CARD, Ui.OK));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("上次备份：今天 08:00", 14f, Ui.INK, true));
            TextView m = Ui.text("12.4 MB · 含 7 份文件、12 条笔记", 11f, Ui.INK2, false);
            m.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            status.addView(row);
            add(status, 2);

            final TextView backup = Ui.pill("立即备份", true);
            backup.setGravity(Gravity.CENTER);
            Ui.tap(backup, v -> {
                backup.setText("备份中…");
                backup.setEnabled(false);
                backup.postDelayed(() -> {
                    backup.setText("✓ 已备份");
                    backup.setEnabled(true);
                    Overlay.toast(act, "备份完成 · 12.4 MB");
                }, 600L);
            });
            add(backup, 14);

            add(Ui.section("自动备份", null), 10);
            LinearLayout auto = Ui.card();
            LinearLayout autoRow = Ui.row();
            LinearLayout autoCol = Ui.col();
            autoCol.addView(Ui.text("每天 03:00 自动备份", 13f, Ui.INK, false));
            TextView s = Ui.text("仅在 Wi-Fi 下自动备份", 10.5f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(4), 0, 0);
            autoCol.addView(s);
            autoRow.addView(autoCol, Ui.weight(0, 1f));
            autoRow.addView(new Toggle(Ui.ctx(), true));
            auto.addView(autoRow);
            add(auto);

            add(Ui.section("备份内容", null), 8);
            LinearLayout detail = Ui.card();
            detail.addView(Ui.kvRow("备份范围", "档案 · 笔记 · 账单"));
            detail.addView(Ui.divider());
            detail.addView(Ui.kvRow("存储占用", "128 MB / 2 GB"));
            add(detail);
        }
    }

    public static class Privacy extends Page {
        public Privacy(HomeActivity a) {
            super(a, "隐私与权限", null, null);
        }

        @Override
        protected void build() {
            TextView label = Ui.text("谁能看到家庭档案", 12f, Ui.INK3, false);
            label.setPadding(0, Ui.dp(4), 0, Ui.dp(8));
            add(label);
            Segment seg = new Segment(Ui.ctx(), new String[]{"全部家庭成员", "仅户主可见"}, 0);
            add(seg, 2);
            final TextView desc = Ui.text("成员可查看并编辑档案、账单", 11f, Ui.INK3, false);
            desc.setPadding(0, Ui.dp(10), 0, 0);
            add(desc);
            seg.onSelect(index -> {
                desc.setText(index == 0 ? "成员可查看并编辑档案、账单" : "成员只能看到被共享的内容");
            });

            add(Ui.section("安全", null), 18);
            LinearLayout enc = Ui.card();
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.TOP);
            row.addView(Ui.iconTile("lock", 34, Ui.TINT_SAGE, Ui.OK));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("端到端加密", 13f, Ui.INK, true));
            TextView t = Ui.text("证件、医保等敏感文件加密存储，密钥只在家人设备", 10.5f, Ui.INK3, false);
            t.setLineSpacing(Ui.dp(3), 1f);
            t.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(t);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            enc.addView(row);
            add(enc);

            LinearLayout opts = Ui.card();
            opts.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(4));
            LinearLayout loc = Ui.row();
            loc.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            loc.addView(Ui.text("记录时使用位置", 13f, Ui.INK, false), Ui.weight(0, 1f));
            loc.addView(new Toggle(Ui.ctx(), false));
            opts.addView(loc);
            opts.addView(Ui.divider());
            LinearLayout export = Ui.row();
            export.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            LinearLayout ecol = Ui.col();
            ecol.addView(Ui.text("导出我的数据", 13f, Ui.INK, false));
            TextView fm = Ui.text("PDF / 压缩包", 10.5f, Ui.INK3, false);
            fm.setPadding(0, Ui.dp(4), 0, 0);
            ecol.addView(fm);
            export.addView(ecol, Ui.weight(0, 1f));
            export.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(export, v -> {
                Overlay.toast(act, "导出前需再次验证指纹");
            });
            opts.addView(export);
            add(opts, 12);

            TextView tip = Ui.text("导出数据或退出家庭前需再次验证指纹；退出后档案将转交给户主", 10.5f, Ui.INK3, false);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 14);
        }
    }

    public static class About extends Page {
        public About(HomeActivity a) {
            super(a, "关于家庭小管家", null, null);
        }

        @Override
        protected void build() {
            LinearLayout head = Ui.col();
            head.setGravity(Gravity.CENTER_HORIZONTAL);
            head.setPadding(0, Ui.dp(18), 0, Ui.dp(6));
            View app = Ui.rounded(R.drawable.family, 72, 72, 18);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(72));
            alp.gravity = Gravity.CENTER_HORIZONTAL;
            app.setLayoutParams(alp);
            head.addView(app);
            TextView name = Ui.title("家庭小管家", 18f);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, Ui.dp(12), 0, 0);
            head.addView(name);
            TextView ver = Ui.text("v2.4.1 · 已是最新版本", 11f, Ui.INK3, false);
            ver.setGravity(Gravity.CENTER);
            ver.setPadding(0, Ui.dp(6), 0, 0);
            head.addView(ver);
            add(head, 4);

            LinearLayout update = Ui.card();
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            row.addView(Ui.text("检查更新", 13.5f, Ui.INK, false), Ui.weight(0, 1f));
            row.addView(Ui.smallPill("最新", Ui.TINT_SAGE, Ui.OK));
            update.addView(row);
            add(update, 16);

            LinearLayout links = Ui.card();
            String[] items = {"用户协议", "隐私政策", "意见反馈"};
            for (int i = 0; i < items.length; i++) {
                final String label = items[i];
                LinearLayout r = Ui.row();
                r.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
                r.addView(Ui.text(label, 13f, Ui.INK, false), Ui.weight(0, 1f));
                r.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(r, v -> {
                    Overlay.toast(act, "打开「" + label + "」");
                });
                links.addView(r);
                if (i < items.length - 1) {
                    links.addView(Ui.divider());
                }
            }
            links.addView(Ui.divider());
            LinearLayout mail = Ui.row();
            mail.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("客服邮箱", 13f, Ui.INK, false));
            TextView addr = Ui.text("help@jiachanguanjia.cn", 10.5f, Ui.INK3, false);
            addr.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(addr);
            mail.addView(col, Ui.weight(0, 1f));
            TextView copy = Ui.smallPill("复制", Ui.TINT_WARM, Ui.BRAND);
            Ui.tap(copy, v -> {
                Overlay.copy(act, "help@jiachanguanjia.cn", "邮箱已复制");
            });
            mail.addView(copy);
            links.addView(mail);
            add(links, 12);

            TextView copyright = Ui.text("2025 家庭小管家 · 浙ICP备 2023011886 号", 10f, Ui.INK3, false);
            copyright.setGravity(Gravity.CENTER);
            add(copyright, 22);
        }
    }
}
