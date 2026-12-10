package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.AppLock;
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
            TextView t = Ui.title("设置", 24f);
            t.setPadding(0, Ui.dp(16), 0, 0);
            head.addView(t, Ui.weight(0, 1f));
            add(head, 16);

            LinearLayout profile = Ui.card();
            LinearLayout row = Ui.row();
            row.addView(Ui.familyAvatar(54));
            LinearLayout col = Ui.col();
            col.addView(Ui.title(Data.ME.name, 16f));
            TextView meta = Ui.text("家庭创建者", 11f, Ui.INK3, false);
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
            statsRow.addView(stat(String.valueOf(Store.storedFiles(act).size()), "存档文件"));
            statsRow.addView(stat(String.valueOf(Data.MEMBERS.size()), "家庭成员"));
            stats.addView(statsRow);
            add(stats, 12);

            LinearLayout menu = Ui.card();
            menu.addView(menuRow("lock", "账号与安全", securitySub(), v -> {
                act.push(new Security(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("cloud", "数据与备份", dataBackupSub(), v -> {
                act.push(new Backup(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("cloud", "同步设置", syncSub(), v -> {
                act.push(new SyncPages.SyncSettings(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("clock", "最近更新", Data.UPDATES.isEmpty() ? "还没有改动记录" : Data.UPDATES.size() + " 条改动", v -> {
                act.push(new Updating(act));
            }));
            menu.addView(Ui.divider());
            menu.addView(menuRow("bell", "提醒通知", Notify.statusText(act), v -> {
                if (Notify.ask(act)) {
                    Overlay.toast(act, "通知已开启，提醒会到点弹出");
                }
            }));
            add(menu, 12);

            TextView version = Ui.text("家庭小管家 v" + appVersion(act), 10.5f, Ui.INK3, false);
            version.setGravity(Gravity.CENTER);
            add(version, 16);

            TextView tip = Ui.text("数据全部存在本机；换机用「数据与备份」搬过去", 10.5f, Ui.INK3, false);
            tip.setGravity(Gravity.CENTER);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 10);
        }

        /** 账号与安全副行：当前验证方式。 */
        private String securitySub() {
            switch (AppLock.mode(act)) {
                case AppLock.MODE_PIN: return "6 位密码";
                case AppLock.MODE_KEYGUARD: return "锁屏验证";
                default: return "未开启验证";
            }
        }

        /** 「数据与备份」副行三态：有备份 / 有位置没备份 / 没位置。 */
        private String dataBackupSub() {
            String last = Store.lastCloud(act);
            if (Store.cloudFolder(act) == null) {
                return "还没备份过 · 点这里设置";
            }
            return last.startsWith("上次备份") ? last : "云端位置已设置 · 还没备份";
        }

        /** 同步设置副行：已登录显示账号 + 上次同步，未登录显示引导。 */
        private String syncSub() {
            String user = com.home.assistant.data.SyncPrefs.username(act);
            if (user.isEmpty()) {
                return "还没登录 · 点这里配置";
            }
            long last = com.home.assistant.data.SyncPrefs.lastSyncAt(act);
            return last == 0 ? user + " · 还没同步" : user + " · 上次同步 " + new java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA).format(new java.util.Date(last));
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
            LinearLayout nickRow = Ui.row();
            nickRow.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            nickRow.addView(Ui.text("昵称", 12.5f, Ui.INK3, false));
            nickRow.addView(Ui.spacer());
            TextView nickValue = Ui.text(Data.ME.name, 13f, Ui.INK, false);
            nickValue.setGravity(Gravity.END);
            nickRow.addView(nickValue);
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(Ui.dp(15), Ui.dp(15));
            chevLp.leftMargin = Ui.dp(6);
            nickRow.addView(Ui.icon("chev", 15, Ui.INK3), chevLp);
            Ui.tap(nickRow, v -> act.push(new EditNickname(act, this::reload)));
            card.addView(nickRow);
            add(card);
        }
    }

    /** 修改昵称页：12 字上限、禁空白、禁与成员同名。 */
    public static class EditNickname extends Page {
        private final Runnable after;
        private EditText input;

        public EditNickname(HomeActivity a, Runnable after) {
            super(a, "修改昵称", "保存", null);
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(this::save);
            LinearLayout card = Ui.card();
            input = new EditText(Ui.ctx());
            input.setText(Data.ME.name);
            input.setTextColor(Ui.INK);
            input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f);
            input.setBackground(null);
            input.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            input.setSingleLine(true);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(12)});
            card.addView(input);
            add(card, 4);
            TextView hint = Ui.text("昵称只显示在这台设备上，不会上传", 10.5f, Ui.INK3, false);
            add(hint, 8);
            input.requestFocus();
        }

        private void save() {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                Overlay.toast(act, "昵称不能为空");
                return;
            }
            for (Data.Member m : Data.MEMBERS) {
                if (m.name.equals(name)) {
                    Overlay.toast(act, "已有同名家庭成员，换一个");
                    return;
                }
            }
            Data.ME.name = name;
            Data.ME.updatedAtMs = Data.nextUpdatedAt(Data.ME.updatedAtMs);
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "昵称已更新");
        }
    }

    public static class Security extends Page {
        public Security(HomeActivity a) {
            super(a, "账号与安全", null, null);
        }

        @Override
        protected void build() {
            add(Ui.section("验证方式", null), 2);
            LinearLayout card = Ui.card();
            Segment seg = new Segment(Ui.ctx(), new String[]{"关闭", "锁屏验证", "6 位密码"}, AppLock.mode(act));
            card.addView(seg);
            if (AppLock.mode(act) == AppLock.MODE_PIN) {
                TextView change = Ui.text("修改密码", 13f, Ui.BRAND, true);
                change.setPadding(0, Ui.dp(12), 0, 0);
                Ui.tap(change, v -> act.push(new ChangePin(act)));
                card.addView(change);
            }
            add(card, 2);
            seg.onSelect(index -> onModeSelected(index));

            LinearLayout note = Ui.card(Ui.TINT_SAND, 16, 14);
            TextView t = Ui.text(descFor(AppLock.mode(act)), 11.5f, Ui.INK2, false);
            t.setLineSpacing(Ui.dp(4), 1f);
            note.addView(t);
            add(note, 14);

            TextView hint = Ui.text("离开 App 超过 5 分钟再回来，需要重新验证", 10.5f, Ui.INK3, false);
            hint.setPadding(0, Ui.dp(8), 0, 0);
            add(hint, 8);
        }

        private String descFor(int mode) {
            switch (mode) {
                case AppLock.MODE_PIN:
                    return "打开 App 时输入 6 位密码；密码只存在本机，忘记可用手机锁屏重置";
                case AppLock.MODE_KEYGUARD: {
                    android.app.KeyguardManager km = (android.app.KeyguardManager) act.getSystemService(android.content.Context.KEYGUARD_SERVICE);
                    return km != null && km.isKeyguardSecure()
                            ? "打开 App 时用系统验证（指纹、人脸或锁屏密码，由系统弹出）"
                            : "本机没有设置锁屏密码，暂时无法用锁屏验证，可改用 6 位密码";
                }
                default:
                    return "已关闭验证，打开 App 不再验证";
            }
        }

        private void onModeSelected(int index) {
            if (index == AppLock.MODE_OFF) {
                AppLock.setMode(act, AppLock.MODE_OFF);
                Store.save(act);
                reload();
                return;
            }
            if (index == AppLock.MODE_KEYGUARD) {
                android.app.KeyguardManager km = (android.app.KeyguardManager) act.getSystemService(android.content.Context.KEYGUARD_SERVICE);
                if (km == null || !km.isKeyguardSecure()) {
                    Overlay.toast(act, "本机还没有设置锁屏密码，请先在系统设置里设置");
                    reload();
                    return;
                }
                AppLock.setMode(act, AppLock.MODE_KEYGUARD);
                Store.save(act);
                reload();
                return;
            }
            act.push(new LockPages.SetPin(act, this::reload));
        }
    }

    /** 修改密码：先验当前 6 位，通过后进「设置 6 位密码」页。 */
    public static class ChangePin extends Page {
        private EditText input;

        public ChangePin(HomeActivity a) {
            super(a, "修改密码", "验证", null);
        }

        @Override
        protected void build() {
            setRightAction(this::verify);
            LinearLayout card = Ui.card();
            TextView l = Ui.text("输入当前 6 位密码", 10.5f, Ui.INK3, false);
            card.addView(l);
            input = new EditText(Ui.ctx());
            input.setTextColor(Ui.INK);
            input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f);
            input.setBackground(null);
            input.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            input.setSingleLine(true);
            input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
            card.addView(input);
            add(card, 4);
            input.requestFocus();
        }

        private void verify() {
            String pin = input.getText().toString();
            if (pin.length() != 6) {
                Overlay.toast(act, "请输入 6 位数字");
                return;
            }
            if (!AppLock.verify(act, pin)) {
                Overlay.toast(act, "密码错误");
                return;
            }
            act.push(new LockPages.SetPin(act, null));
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
            /* 1. 导出与导入 */
            add(Ui.section("导出与导入", null), 2);
            LinearLayout io = Ui.card();
            io.addView(actionRow("download", "导出备份", "ZIP · 档案数据 + 原文件", () -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(ZIP).putExtra(Intent.EXTRA_TITLE, "family-backup-" + stamp() + ".zip");
                act.startActivityForResult(i, REQ_EXPORT);
            }));
            io.addView(Ui.divider());
            io.addView(actionRow("upload", "导入备份", "按身份合并，本机独有的保留", () -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{ZIP, "application/json"});
                act.startActivityForResult(i, REQ_IMPORT);
            }));
            add(io, 0);

            /* 2. 云端备份：位置 + 自动备份 + 立即备份 */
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
            cloud.addView(Ui.divider());
            cloud.addView(backupNowRow());
            add(cloud, 0);

            /* 3. 从云端恢复 */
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
                Overlay.confirm(act, "用云端备份覆盖本机？", "本机档案会被云端那份替换，原文件一起还原。建议先导出备份。", "恢复", true, () -> {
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

            /* 4. 清空数据（danger） */
            add(Ui.section("清空数据", null), 6);
            LinearLayout clear = Ui.card();
            LinearLayout crow = Ui.row();
            crow.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            crow.addView(Ui.iconTile("trash", 34, Ui.TINT_SAND, Ui.DANGER));
            LinearLayout ccol = Ui.col();
            ccol.addView(Ui.text("清空数据", 13.5f, Ui.DANGER, false));
            TextView cs = Ui.text("删除本机全部数据，无法恢复", 10.5f, Ui.INK3, false);
            cs.setPadding(0, Ui.dp(3), 0, 0);
            ccol.addView(cs);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = Ui.dp(12);
            crow.addView(ccol, clp);
            crow.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(crow, v -> {
                Overlay.confirm(act, "清空本机全部数据？",
                        "档案、合同、证件、成员、提醒、备忘、账单、头像和最近更新都会删除，无法恢复。建议先导出备份。",
                        "清空", true, () -> {
                            Store.clearAll(act);
                            Overlay.toast(act, "已清空本机数据");
                            reload();
                        });
            });
            clear.addView(crow);
            add(clear, 0);

            /* 5. 页尾说明 */
            TextView tip = Ui.text("数据全部存在本机；换机用「数据与备份」搬过去，清空前建议先导出备份", 10.5f, Ui.INK3, false);
            tip.setGravity(Gravity.CENTER);
            tip.setLineSpacing(Ui.dp(3), 1f);
            add(tip, 16);
        }

        /** 云端段里的「立即备份」行：副行上次备份时间，右侧 pill。 */
        private View backupNowRow() {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(11), 0, Ui.dp(11));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("立即备份", 13f, Ui.INK, false));
            TextView sub = Ui.text(Store.lastCloud(act), 10.5f, Ui.INK3, false);
            sub.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(sub);
            row.addView(col, Ui.weight(0, 1f));
            final TextView btn = Ui.pill("立即备份", true);
            btn.setGravity(Gravity.CENTER);
            Ui.tap(btn, v -> {
                if (Store.cloudFolder(act) == null) {
                    pickFolder();
                    return;
                }
                btn.setText("备份中…");
                btn.setEnabled(false);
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
                        Overlay.toast(act, text);
                        reload();
                    });
                }).start();
            });
            row.addView(btn);
            return row;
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
            Overlay.confirm(act, "合并导入这份备份？", "档案按 id、提醒按 id + 标题、笔记按身份（云端 id / 本地 id，老备份按标题）、成员和账单按名字合并；本机独有的内容保留。", "合并导入", false, () -> {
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
}
