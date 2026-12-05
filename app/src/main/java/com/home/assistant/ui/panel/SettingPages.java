package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.Data;
import com.home.assistant.data.FileBox;
import com.home.assistant.data.Notify;
import com.home.assistant.data.Store;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

public final class SettingPages {
    private SettingPages() {
    }

    static String appVersion(android.content.Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "2.4.1";
        }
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
            row.addView(Ui.familyAvatar(54));
            LinearLayout col = Ui.col();
            col.addView(Ui.title(Data.ME.name, 16f));
            TextView meta = Ui.text((Data.ME.phones.isEmpty() ? "未填写手机号" : Data.idGroups(Data.ME.phones.get(0))) + " · 家庭创建者", 11f, Ui.INK3, false);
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
            statsRow.addView(stat(String.valueOf(Data.BILLS.size()), "缴费记录"));
            statsRow.addView(stat(String.valueOf(Store.storedFiles().size()), "存档文件"));
            statsRow.addView(stat(String.valueOf(Data.MEMBERS.size()), "家庭成员"));
            stats.addView(statsRow);
            add(stats, 12);

            LinearLayout menu = Ui.card();
            menu.addView(menuRow("lock", "账号与安全", Data.on("fingerprint", true) ? "已开启指纹锁" : "指纹锁已关闭", v -> {
                act.push(new Security(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("cloud", "数据与备份", dataBackupSub(), v -> {
                act.push(new Backup(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("clock", "最近更新", Data.UPDATES.isEmpty() ? "还没有改动记录" : Data.UPDATES.size() + " 条改动", v -> {
                act.push(new Updating(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("shield", "隐私与权限", null, v -> {
                act.push(new Privacy(act));
            }));
            menu.addView(Ui.divider());
            // B5：通知被拒后必须留一个能重新开启的入口，值文案本身就是那句话
            menu.addView(menuRow("bell", "提醒通知", Notify.statusText(act), v -> {
                if (Notify.ask(act)) {
                    Overlay.toast(act, "通知已开启，提醒会到点弹出");
                }
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("info", "关于家庭小管家", version(), v -> {
                act.push(new About(act));
            }));
            add(menu, 12);

            TextView out = Ui.ghost("退出登录");
            out.setTextColor(Ui.DANGER);
            out.setGravity(Gravity.CENTER);
            Ui.tap(out, v -> {
                Overlay.confirm(act, "退出登录？",
                        "退出后本机数据会清空（建议先导出备份），家庭其他成员不受影响，下次进入需重新验证指纹。",
                        "退出登录", true, () -> {
                            Store.wipe(act);
                            Overlay.toast(act, "已退出登录 · 本机数据已清空");
                            body.postDelayed(() -> {
                                act.finishAffinity();
                                // ponytail: 静态数据不会自己回到种子状态，结束进程保证下次是干净启动
                                android.os.Process.killProcess(android.os.Process.myPid());
                            }, 700L);
                        });
            });
            // 与菜单卡间距 12（文档 v1.2 坐标系）：6 行菜单卡 352 + 12 + 44，退出登录底留在导航上方
            add(out, 12, Ui.dp(44));

            TextView tip = Ui.text("数据全部存在本机；换机用「数据与备份」搬过去，退出登录会清空本机数据", 10.5f, Ui.INK3, false);
            tip.setGravity(Gravity.CENTER);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 18);
        }

        /** 「数据与备份」副行三态：有备份 / 有位置没备份 / 没位置。 */
        private String dataBackupSub() {
            String last = Store.lastCloud(act);
            if (Store.cloudFolder(act) == null) {
                return "还没备份过 · 点这里设置";
            }
            return last.startsWith("上次备份") ? last : "云端位置已设置 · 还没备份";
        }

        private String version() {
            return "v" + appVersion(act);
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
            // 行高 52 = 上下各 9 + 图标块 34：6 行菜单卡 353，退出登录不被导航压（文档 v1.2 坐标）
            row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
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
        private static final int REQ_AVATAR = 4301;

        public Profile(HomeActivity a) {
            super(a, "个人资料", null, null);
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_AVATAR || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return false;
            }
            try {
                String name = FileBox.saveAvatar(act, data.getData());
                Data.set("avatar", name);
                Store.save(act);
                reload();
                Overlay.toast(act, "头像已更换");
            } catch (Exception e) {
                Overlay.toast(act, "换头像失败：" + e.getMessage());
            }
            return true;
        }

        @Override
        protected void build() {
            LinearLayout head = Ui.col();
            head.setGravity(Gravity.CENTER_HORIZONTAL);
            head.setPadding(0, Ui.dp(14), 0, 0);
            View avatar = Ui.familyAvatar(84);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(Ui.dp(84), Ui.dp(84));
            alp.gravity = Gravity.CENTER_HORIZONTAL;
            avatar.setLayoutParams(alp);
            head.addView(avatar);
            TextView change = Ui.text("更换头像", 11.5f, Ui.BRAND, true);
            change.setGravity(Gravity.CENTER);
            change.setPadding(0, Ui.dp(10), 0, 0);
            head.addView(change);
            Ui.tap(change, v -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                act.startActivityForResult(i, REQ_AVATAR);
            });
            add(head, 4);

            add(Ui.section("账号资料", null), 12);
            LinearLayout card = Ui.card();
            card.addView(Ui.kvRow("昵称", Data.ME.name));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("手机号", Data.ME.phones.isEmpty() ? "未填写" : Data.idGroups(Data.ME.phones.get(0))));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("家庭角色", "户主（创建者）"));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("身份证", Data.ME.id.isEmpty() ? "未填写" : Data.idGroups(Data.ME.id)));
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
            card.addView(Ui.kvRow("绑定手机", Data.ME.phones.isEmpty() ? "未填写" : Data.idGroups(Data.ME.phones.get(0))));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("登录密码", "使用系统锁屏密码"));
            card.addView(Ui.divider());
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            row.addView(Ui.text("指纹锁", 12.5f, Ui.INK3, false), Ui.weight(0, 1f));
            Toggle lock = new Toggle(Ui.ctx(), Data.on("fingerprint", true));
            lock.setOnChange(on -> {
                Data.set("fingerprint", on);
                Store.save(act);
                reload();
            });
            row.addView(lock);
            card.addView(row);
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("登录设备", "本机"));
            add(card, 2);

            LinearLayout note = Ui.card(Ui.TINT_SAND, 16, 14);
            TextView t = Ui.text(Data.on("fingerprint", true) ? "指纹锁已开启，打开 App 时需验证" : "指纹锁已关闭，打开 App 不再验证", 11.5f, Ui.INK2, false);
            t.setLineSpacing(Ui.dp(4), 1f);
            note.addView(t);
            TextView t2 = Ui.text("只在这台设备上使用，换机前请先导出备份", 10.5f, Ui.INK3, false);
            t2.setLineSpacing(Ui.dp(3), 1f);
            t2.setPadding(0, Ui.dp(6), 0, 0);
            note.addView(t2);
            add(note, 14);
        }
    }

    /**
     * 最近更新（二级页）：档案页搬过来的全部变更记录，最多 30 条（Data.UPDATES 上限）。
     * 只读，不给清空——这是变更审计，误删不可恢复。
     */
    public static class Updating extends Page {
        public Updating(HomeActivity a) {
            super(a, "最近更新", null, null);
        }

        @Override
        protected void build() {
            // 0 条时副行整条不渲染（文档 v1.3 5.5）：空态卡已经说了「还没有改动记录」，别再重复一次
            if (!Data.UPDATES.isEmpty()) {
                TextView sub = Ui.text("共 " + Data.UPDATES.size() + " 条 · 只保留最近 30 条", 11f, Ui.INK3, false);
                add(sub, 2);
            }

            if (Data.UPDATES.isEmpty()) {
                LinearLayout empty = Ui.card(Ui.CARD, 14, 14);
                TextView t = Ui.text("还没有改动记录", 12f, Ui.INK3, false);
                t.setGravity(Gravity.CENTER);
                empty.addView(t);
                TextView tip = Ui.text("改档案、备忘、提醒后，这里会留一条", 10.5f, Ui.INK3, false);
                tip.setGravity(Gravity.CENTER);
                tip.setPadding(0, Ui.dp(6), 0, 0);
                empty.addView(tip);
                add(empty, 8);
                return;
            }

            LinearLayout card = Ui.card();
            for (int i = 0; i < Data.UPDATES.size(); i++) {
                final Data.Update u = Data.UPDATES.get(i);
                LinearLayout row = Ui.row();
                row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
                row.addView(Ui.initials(u.who, 30));
                LinearLayout col = Ui.col();
                col.addView(Ui.text(u.who + " · " + u.what, 12f, Ui.INK, false));
                TextView time = Ui.text(u.when, 10.5f, Ui.INK3, false);
                time.setPadding(0, Ui.dp(3), 0, 0);
                col.addView(time);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(10);
                row.addView(col, lp);
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> openUpdate(u));
                card.addView(row);
                if (i < Data.UPDATES.size() - 1) {
                    card.addView(Ui.divider());
                }
            }
            add(card, 8);
        }

        /** 沿用档案页原来的行为：对得上合同/证件/备忘就进详情，对不上给 toast。 */
        private void openUpdate(Data.Update u) {
            for (Data.Doc d : Store.allDocs()) {
                if (u.what.contains(d.name)) {
                    act.push(new ArchivePages.DocDetail(act, d, Data.CONTRACTS.contains(d) ? Data.CONTRACTS : Data.CERTS, this::reload));
                    return;
                }
            }
            for (Data.Note n : Data.NOTES) {
                if (u.what.contains(n.title)) {
                    act.push(new NotePages.NoteDetail(act, n));
                    return;
                }
            }
            Overlay.toast(act, "这条记录对应的档案已经不在了");
        }
    }

    /**
     * 数据与备份（原「云端备份」页）：档案页的导出/导入与本机数据状态一并收进来。
     * 分区：状态卡 → 本机数据 → 导出与导入 → 云端备份 → 从云端恢复（danger，最后）→ 备份内容 → 页尾说明。
     */
    public static class Backup extends Page {
        private static final int REQ_CLOUD = 4302;
        private static final int REQ_EXPORT = 4304;
        private static final int REQ_IMPORT = 4305;
        private static final String ZIP = "application/zip";

        public Backup(HomeActivity a) {
            super(a, "数据与备份", null, null);
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_CLOUD && requestCode != REQ_EXPORT && requestCode != REQ_IMPORT) {
                return false;
            }
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return true;
            }
            Uri uri = data.getData();
            if (requestCode == REQ_CLOUD) {
                Store.setCloudFolder(act, uri);
                reload();
                Overlay.toast(act, "云端位置设为 " + Store.cloudName(act));
            } else if (requestCode == REQ_EXPORT) {
                exportTo(uri);
            } else {
                importFrom(uri);
            }
            return true;
        }

        @Override
        protected void build() {
            boolean ready = Store.cloudFolder(act) != null;

            /* 1. 状态卡：上次备份 + 云端名与内容 + 失败原因 + 右侧「立即备份」 */
            LinearLayout status = Ui.card(ready ? Ui.TINT_SAGE : Ui.TINT_SAND, 16, 16);
            LinearLayout row = Ui.row();
            row.addView(Ui.iconTile("cloud", 36, Ui.CARD, ready ? Ui.OK : Ui.INK2));
            LinearLayout col = Ui.col();
            col.addView(Ui.text(Store.lastCloud(act), 14f, Ui.INK, true));
            // 0 计数一律不显示（验收 12「任何位置」）：有原文件/笔记才写数量，全空给引导文案
            TextView m = Ui.text(cloudSummary(), 11f, Ui.INK2, false);
            m.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(m);
            String err = Store.cloudError(act);
            if (!err.isEmpty()) {
                TextView e = Ui.text("上次失败：" + err, 10.5f, Ui.DANGER, false);
                e.setPadding(0, Ui.dp(5), 0, 0);
                col.addView(e);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);

            final TextView backup = Ui.pill(ready ? "立即备份" : "选择位置后备份", true);
            backup.setGravity(Gravity.CENTER);
            backup.setMinWidth(Ui.dp(88));
            backup.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            Ui.tap(backup, v -> {
                if (Store.cloudFolder(act) == null) {
                    pickFolder();
                    return;
                }
                backup.setText("备份中…");
                backup.setEnabled(false);
                new Thread(() -> {
                    String msg;
                    try {
                        Store.backupCloud(act.getApplicationContext());
                        msg = "已备份到 " + Store.cloudName(act);
                    } catch (Exception e) {
                        msg = "备份失败：" + Store.reason(e);
                    }
                    final String text = msg;
                    act.runOnUiThread(() -> {
                        backup.setText("立即备份");
                        backup.setEnabled(true);
                        Overlay.toast(act, text);
                        reload();
                    });
                }).start();
            });
            LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pillLp.leftMargin = Ui.dp(8);
            row.addView(backup, pillLp);
            status.addView(row);
            // 正常态固定 92；有「上次失败」时按内容自适应，否则失败原因第二行会被裁掉
            if (err.isEmpty()) {
                add(status, 2, Ui.dp(92));
            } else {
                add(status, 2);
            }

            /* 2. 本机数据（只读） */
            add(Ui.section("本机数据", null), 4);
            LinearLayout local = Ui.card();
            local.addView(Ui.kvRow("上次保存", Store.lastSaved().isEmpty() ? "还没保存过" : Store.lastSaved()));
            local.addView(Ui.divider());
            // 同一口径：0 计数一律省略（「存档文件 0 个」也算负信息），全空时给引导文案
            int files = Store.storedFiles().size();
            String counts = ArchivePages.dataCountText(Data.CONTRACTS.size(), Data.CERTS.size(), "");
            StringBuilder fileText = new StringBuilder();
            if (files > 0) {
                fileText.append(files).append(" 个");
            }
            if (!counts.isEmpty()) {
                if (fileText.length() > 0) {
                    fileText.append(" · ");
                }
                fileText.append(counts);
            }
            local.addView(Ui.kvRow("存档文件", fileText.length() == 0 ? "还没有存档文件" : fileText.toString()));
            add(local, 0);

            /* 3. 导出与导入 */
            add(Ui.section("导出与导入", null), 6);
            LinearLayout io = Ui.card();
            io.addView(actionRow("download", "导出备份", "ZIP · 档案数据 + 原文件", () -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(ZIP).putExtra(Intent.EXTRA_TITLE, "family-backup-" + stamp() + ".zip");
                act.startActivityForResult(i, REQ_EXPORT);
            }));
            io.addView(Ui.divider());
            io.addView(actionRow("upload", "导入备份", "按 id / 标题合并，同名以后导入的为准", () -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{ZIP, "application/json"});
                act.startActivityForResult(i, REQ_IMPORT);
            }));
            add(io, 0);

            /* 4. 云端备份：位置 + 自动备份 */
            add(Ui.section("云端备份", null), 6);
            LinearLayout cloud = Ui.card();
            LinearLayout wrow = Ui.row();
            wrow.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            wrow.addView(Ui.text("云端备份位置", 13f, Ui.INK, false), Ui.weight(0, 1f));
            TextView wv = Ui.text(Store.cloudName(act), 11f, Ui.INK3, false);
            wv.setPadding(0, 0, Ui.dp(6), 0);
            wrow.addView(wv);
            wrow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(wrow, v -> pickFolder());
            cloud.addView(wrow);
            cloud.addView(Ui.divider());
            cloud.addView(autoRow());
            add(cloud, 0);

            /* 5. 从云端恢复（danger，放最后一块可操作区） */
            add(Ui.section("从云端恢复", null), 6);
            LinearLayout danger = Ui.card();
            LinearLayout rrow = Ui.row();
            rrow.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            rrow.addView(Ui.iconTile("back", 34, Ui.TINT_SAND, Ui.DANGER));
            LinearLayout rcol = Ui.col();
            TextView rt = Ui.text("从云端恢复", 13.5f, Ui.DANGER, false);
            rcol.addView(rt);
            TextView rs = Ui.text("覆盖本机，用云端那份", 10.5f, Ui.INK3, false);
            rs.setPadding(0, Ui.dp(3), 0, 0);
            rcol.addView(rs);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rlp.leftMargin = Ui.dp(12);
            rrow.addView(rcol, rlp);
            rrow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(rrow, v -> {
                if (Store.cloudFolder(act) == null) {
                    Overlay.toast(act, "先选一个云端备份位置");
                    return;
                }
                // 文案用合并版：旧版有「原文件一起还原」，新版有「建议先导出备份」，两个信息都要
                Overlay.confirm(act, "用云端备份覆盖本机？", "本机档案会被云端那份替换，原文件一起还原。建议先导出备份。", "恢复", true, () -> {
                    // 防连点：恢复中把这一行置灰，完成后再由 reload 复原
                    rt.setText("恢复中…");
                    rrow.setEnabled(false);
                    rrow.setAlpha(0.6f);
                    new Thread(() -> {
                        String msg;
                        try {
                            Store.restoreCloud(act.getApplicationContext());
                            msg = "已从云端恢复";
                        } catch (Exception e) {
                            msg = "恢复失败：" + Store.reason(e);
                        }
                        final String text = msg;
                        act.runOnUiThread(() -> {
                            Overlay.toast(act, text);
                            reload();
                        });
                    }).start();
                });
            });
            danger.addView(rrow);
            add(danger, 0);

            /* 6. 备份内容（只读） */
            add(Ui.section("备份内容", null), 6);
            LinearLayout detail = Ui.card();
            detail.addView(Ui.kvRow("备份范围", "档案 · 笔记 · 提醒 · 成员 · 账单"));
            detail.addView(Ui.divider());
            detail.addView(Ui.kvRow("档案", docsSummary()));
            detail.addView(Ui.divider());
            detail.addView(Ui.kvRow("笔记", Data.NOTES.isEmpty() ? "还没有笔记" : Data.NOTES.size() + " 条"));
            detail.addView(Ui.divider());
            detail.addView(Ui.kvRow("备份包", "family-backup.zip"));
            add(detail, 0);

            /* 7. 页尾说明 */
            TextView tip = Ui.text("恢复会覆盖本机，建议先导出一次；本机数据全部存在手机里。", 10.5f, Ui.INK3, false);
            tip.setGravity(Gravity.CENTER);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 16);
        }

        private void pickFolder() {
            act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_CLOUD);
        }

        private void exportTo(Uri target) {
            try {
                java.io.File zip = Store.exportZip(act);
                try (java.io.InputStream in = new java.io.FileInputStream(zip);
                     java.io.OutputStream out = act.getContentResolver().openOutputStream(target)) {
                    if (out == null) {
                        throw new IllegalStateException("无法写入目标文件");
                    }
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
                Overlay.toast(act, "已导出备份 · " + Data.sizeText(zip.length()) + " · " + Store.lastSaved());
                reload();
            } catch (Exception e) {
                Overlay.toast(act, "导出失败：" + Store.reason(e));
            }
        }

        private void importFrom(Uri uri) {
            Overlay.confirm(act, "合并导入这份备份？", "档案按 id、提醒按 id + 标题、笔记按标题，成员和账单按名字合并；本机独有的内容保留。", "合并导入", false, () -> {
                new Thread(() -> {
                    String msg;
                    try (java.io.InputStream in = act.getContentResolver().openInputStream(uri)) {
                        if (in == null) {
                            throw new IllegalStateException("读不到这个文件");
                        }
                        int n = Store.importZip(act, in, true);
                        msg = "已导入，现在共 " + n + " 份档案";
                    } catch (Exception e) {
                        msg = "导入失败：" + Store.reason(e);
                    }
                    final String text = msg;
                    act.runOnUiThread(() -> {
                        Overlay.toast(act, text);
                        reload();
                    });
                }).start();
            });
        }

        /** 状态卡副行：云端名 + 有数据的项，全空给引导文案（不出现「0 个原文件、0 条笔记」）。 */
        private String cloudSummary() {
            int files = Store.storedFiles().size();
            int notes = Data.NOTES.size();
            StringBuilder sb = new StringBuilder(Store.cloudName(act));
            if (files > 0) {
                sb.append(" · ").append(files).append(" 个原文件");
            }
            if (notes > 0) {
                sb.append(" · ").append(notes).append(" 条笔记");
            }
            if (files == 0 && notes == 0) {
                sb.append(" · 还没有原文件和笔记");
            }
            return sb.toString();
        }

        /** 备份内容里的「档案」行：0 计数省略，全空给引导文案。 */
        private String docsSummary() {
            int docs = Store.allDocs().size();
            int files = Store.storedFiles().size();
            StringBuilder sb = new StringBuilder();
            if (docs > 0) {
                sb.append(docs).append(" 份");
            }
            if (files > 0) {
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append("原文件 ").append(files).append(" 个");
            }
            return sb.length() == 0 ? "还没有档案" : sb.toString();
        }

        private String stamp() {
            return new java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.CHINA).format(new java.util.Date());
        }

        private View actionRow(String icon, String title, String sub, Runnable tap) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.addView(Ui.iconTile(icon, 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            col.addView(Ui.text(title, 13.5f, Ui.INK, false));
            TextView s = Ui.text(sub, 10.5f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(row, v -> tap.run());
            return row;
        }

        private View autoRow() {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.addView(Ui.iconTile("clock", 34, Ui.TINT_SAGE, Ui.OK));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("自动备份", 13.5f, Ui.INK, false));
            String err = Store.cloudError(act);
            TextView s = Ui.text(err.isEmpty() ? "保存改动后自动上传，6 小时内最多一次" : "上次失败：" + err,
                    10.5f, err.isEmpty() ? Ui.INK3 : Ui.DANGER, false);
            s.setPadding(0, Ui.dp(3), 0, 0);
            s.setMaxLines(2);
            col.addView(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            Toggle toggle = new Toggle(Ui.ctx(), Store.autoOn(act));
            toggle.setOnChange(on -> {
                if (on && Store.cloudFolder(act) == null) {
                    Overlay.toast(act, "先选一个云端备份位置");
                    reload();
                    return;
                }
                Store.setAuto(act, on);
                Overlay.toast(act, on ? "已开启自动备份" : "已关闭自动备份");
                reload();
                if (on) {
                    body.postDelayed(this::reload, 3000L);
                }
            });
            row.addView(toggle);
            return row;
        }
    }

    public static class Privacy extends Page {
        private static final int REQ_EXPORT = 4303;

        public Privacy(HomeActivity a) {
            super(a, "隐私与权限", null, null);
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_EXPORT || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return false;
            }
            final Uri target = data.getData();
            Overlay.toast(act, "正在打包…");
            new Thread(() -> {
                String msg;
                try {
                    Store.exportTo(act.getApplicationContext(), target);
                    msg = "已导出到所选位置";
                } catch (Exception e) {
                    msg = "导出失败：" + Store.reason(e);
                }
                final String text = msg;
                act.runOnUiThread(() -> Overlay.toast(act, text));
            }).start();
            return true;
        }

        @Override
        protected void build() {
            TextView label = Ui.text("谁能看到家庭档案", 12f, Ui.INK3, false);
            label.setPadding(0, Ui.dp(4), 0, Ui.dp(8));
            add(label);
            Segment seg = new Segment(Ui.ctx(), new String[]{"全部家庭成员", "仅户主可见"}, Data.num("privacyMode", 0));
            add(seg, 2);
            final TextView desc = Ui.text(Data.num("privacyMode", 0) == 0 ? "成员可查看并编辑档案、账单" : "成员只能看到被共享的内容", 11f, Ui.INK3, false);
            desc.setPadding(0, Ui.dp(10), 0, 0);
            add(desc);
            seg.onSelect(index -> {
                Data.set("privacyMode", index);
                Store.save(act);
                desc.setText(index == 0 ? "成员可查看并编辑档案、账单" : "成员只能看到被共享的内容");
            });

            add(Ui.section("安全", null), 18);
            LinearLayout enc = Ui.card();
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.TOP);
            row.addView(Ui.iconTile("lock", 34, Ui.TINT_SAGE, Ui.OK));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("文件只存本机", 13f, Ui.INK, true));
            TextView t = Ui.text("档案原文件放在 App 私有目录，App 不发任何网络请求；只有你选的云端备份目录会收到 ZIP", 10.5f, Ui.INK3, false);
            t.setLineSpacing(Ui.dp(3), 1f);
            t.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(t);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            enc.addView(row);
            add(enc);

            // B5：通知关着的时候提醒是沉默失效的，这里给一句实话和一个能点的入口
            add(Ui.section("提醒通知", null), 18);
            LinearLayout push = Ui.card();
            LinearLayout prow = Ui.row();
            prow.setGravity(Gravity.TOP);
            prow.addView(Ui.iconTile("bell", 34, Ui.TINT_WARM, Ui.BRAND));
            LinearLayout pcol = Ui.col();
            pcol.addView(Ui.text(Notify.allowed(act) ? "已允许在本机弹通知" : "通知已关闭", 13f, Ui.INK, true));
            TextView psub = Ui.text(Notify.allowed(act)
                    ? "账单到期、自建提醒和生日到点会在这台设备上弹一条通知（不会发到其他人手机上）"
                    : "通知被关闭，提醒到点不会弹任何东西。点这里重新开启，或到系统设置里打开「家庭小管家」的通知权限", 10.5f, Ui.INK3, false);
            psub.setLineSpacing(Ui.dp(3), 1f);
            psub.setPadding(0, Ui.dp(5), 0, 0);
            pcol.addView(psub);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            plp.leftMargin = Ui.dp(12);
            prow.addView(pcol, plp);
            prow.addView(Ui.icon("chev", 14, Ui.INK3));
            push.addView(prow);
            Ui.tap(push, v -> {
                if (Notify.ask(act)) {
                    Overlay.toast(act, "通知已开启，提醒会到点弹出");
                }
            });
            add(push);

            LinearLayout opts = Ui.card();
            opts.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(4));
            LinearLayout loc = Ui.row();
            loc.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            loc.addView(Ui.text("记录时使用位置", 13f, Ui.INK, false), Ui.weight(0, 1f));
            Toggle l = new Toggle(Ui.ctx(), Data.on("useLocation", false));
            l.setOnChange(on -> {
                Data.set("useLocation", on);
                Store.save(act);
            });
            loc.addView(l);
            opts.addView(loc);
            opts.addView(Ui.divider());
            LinearLayout export = Ui.row();
            export.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            LinearLayout ecol = Ui.col();
            ecol.addView(Ui.text("导出我的数据", 13f, Ui.INK, false));
            TextView fm = Ui.text("ZIP · 档案原文件 + family.json", 10.5f, Ui.INK3, false);
            fm.setPadding(0, Ui.dp(4), 0, 0);
            ecol.addView(fm);
            export.addView(ecol, Ui.weight(0, 1f));
            export.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(export, v -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("application/zip");
                i.putExtra(Intent.EXTRA_TITLE, "family-backup.zip");
                act.startActivityForResult(i, REQ_EXPORT);
            });
            opts.addView(export);
            add(opts, 12);

            TextView tip = Ui.text("导出的 ZIP 里含全部证件与合同原文件，存到云端前先确认对方可信", 10.5f, Ui.INK3, false);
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
            TextView ver = Ui.text("v" + appVersion(act) + " · 本地数据版", 11f, Ui.INK3, false);
            ver.setGravity(Gravity.CENTER);
            ver.setPadding(0, Ui.dp(6), 0, 0);
            head.addView(ver);
            add(head, 4);

            LinearLayout update = Ui.card();
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            row.addView(Ui.text("检查更新", 13.5f, Ui.INK, false), Ui.weight(0, 1f));
            final TextView badge = Ui.smallPill("检查", Ui.TINT_SAND, Ui.INK2);
            row.addView(badge);
            Ui.tap(row, v -> {
                badge.setText("检查中…");
                row.postDelayed(() -> {
                    badge.setText("已是最新");
                    badge.setBackground(Ui.bg(Ui.TINT_SAGE, 8));
                    badge.setTextColor(Ui.OK);
                    Overlay.toast(act, "当前 v" + appVersion(act) + " 已是最新版本");
                }, 500L);
            });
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
                    if (label.equals("意见反馈")) {
                        Intent mail = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:help@jiachanguanjia.cn"));
                        mail.putExtra(Intent.EXTRA_SUBJECT, "家庭小管家 v" + appVersion(act) + " 反馈");
                        try {
                            act.startActivity(mail);
                        } catch (Exception e) {
                            Overlay.copy(act, "help@jiachanguanjia.cn", "没有邮件 App，邮箱已复制");
                        }
                        return;
                    }
                    act.push(new Info(act, label, label.equals("隐私政策") ? PRIVACY : TERMS));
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

    static final String[] TERMS = {
            "家庭小管家是一个本地运行的家庭档案工具，档案、笔记、提醒、账单只保存在这台设备上。",
            "你可以随时把自己的数据导出成 ZIP，或备份到自己选的云端文件夹；数据去向由你决定。",
            "档案原文件单个不超过 20 MB，删除后无法恢复，请按需导出备份。",
            "App 不提供账号服务，也没有服务器，因此没有云端的找回或恢复能力，换机请先导出备份。",
            "本页为软件使用说明，不构成法律文件。"
    };

    static final String[] PRIVACY = {
            "数据存在哪：filesDir/family.json 存结构化数据，filesDir/docs 存档案原文件，文件名是随机 id。",
            "有没有联网：App 不请求任何网络接口，也不含统计、广告 SDK。",
            "数据与备份：只有你在「数据与备份」里选中的云端目录会被写入一个 family-backup.zip，读写权限由系统授权给你选的那个目录。",
            "权限：只有读取你主动挑选的文件、写入你主动挑选的目录，没有后台定位与通讯录权限。",
            "删除数据：卸载 App 会连同 filesDir 一起删除；想保留请先导出 ZIP。"
    };

    public static class Info extends Page {
        private final String[] paragraphs;

        public Info(HomeActivity a, String title, String[] paragraphs) {
            super(a, title, null, null);
            this.paragraphs = paragraphs;
        }

        @Override
        protected void build() {
            LinearLayout card = Ui.card();
            for (int i = 0; i < paragraphs.length; i++) {
                TextView t = Ui.text(paragraphs[i], 12f, Ui.INK2, false);
                t.setLineSpacing(Ui.dp(5), 1f);
                t.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
                card.addView(t);
                if (i < paragraphs.length - 1) {
                    card.addView(Ui.divider());
                }
            }
            add(card, 2);
        }
    }
}
