package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.Intent;
import android.text.TextUtils;
import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.R;
import com.home.assistant.data.Data;
import com.home.assistant.data.FileBox;
import com.home.assistant.data.Store;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class ArchivePages {
    private static final int REQ_UPLOAD = 4101;
    private static final int REQ_EXPORT = 4102;
    private static final int REQ_IMPORT = 4103;
    private static final int REQ_CLOUD = 4104;
    private static final int REQ_SAVE_DOC = 4105;
    private static final String ZIP = "application/zip";

    private ArchivePages() {
    }

    private static String reason(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(new Date());
    }

    public static class Home extends Page {
        public Home(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();

            // 页头只保留标题 + 头像（副行「N 份合同 · M 份证件 · K 条备忘」已删，信息由入口卡承担）
            LinearLayout head = Ui.row();
            head.addView(Ui.title("家庭档案", 24f), Ui.weight(0, 1f));
            View avatar = Ui.familyAvatar(46);
            avatar.setOnClickListener(v -> {
                act.showTab(3);
                act.push(new SettingPages.Profile(act));
            });
            head.addView(avatar);
            add(head, 0, Ui.dp(64));

            // 数据读不出来时先示警，不能让用户以为档案真的空了（不自动覆盖损坏文件）
            if (Data.CORRUPT) {
                add(warnCard("本机数据无法读取，可从云端备份恢复", "去云端备份",
                        () -> act.push(new SettingPages.Backup(act))), 14);
            }

            // 合同文件 / 证件资料 不再是入口，合成一张「房产档案」大卡（进去还是原来那一页）
            add(archiveEntryCard(), 12, Ui.dp(92));
            add(memoCard(), 12, Ui.dp(72));

            add(updatesCard(), 16);
            add(addressCard(), 16);
            add(Ui.section("数据与备份", Store.lastSaved().isEmpty() ? "还没保存过" : "上次 " + Store.lastSaved()), 6);
            add(backupCard(), 0);
            String saveErr = Store.saveError();
            if (!saveErr.isEmpty()) {
                add(warnCard(saveErr, "导出备份", () -> {
                    Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(ZIP).putExtra(Intent.EXTRA_TITLE, "family-backup-" + stamp() + ".zip");
                    act.startActivityForResult(i, REQ_EXPORT);
                }), 10);
            }
        }

        // 一行警示：保存没成功、数据读不出来时用；action 为空则只显示文字
        private View warnCard(String text, String action, Runnable tap) {
            LinearLayout c = Ui.card(Ui.CARD, 14, 14);
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Ui.iconTile("bell", 30, Ui.TINT_SAND, Ui.DANGER));
            LinearLayout col = Ui.col();
            col.setPadding(Ui.dp(12), 0, 0, 0);
            col.addView(Ui.text(text, 12f, Ui.DANGER, false));
            row.addView(col, Ui.weight(0, 1f));
            TextView go = Ui.text(action + " ›", 11.5f, Ui.INK2, true);
            go.setPadding(Ui.dp(8), 0, 0, 0);
            row.addView(go);
            if (tap != null) {
                Ui.tap(c, v -> tap.run());
            }
            c.addView(row);
            return c;
        }

        private View gridCard(String icon, int tintBg, String title, String sub, View.OnClickListener l) {
            LinearLayout c = Ui.card(Ui.CARD, 16, 16);
            c.addView(Ui.iconTile(icon, 36, tintBg, Ui.INK));
            TextView t = Ui.title(title, 15f);
            t.setPadding(0, Ui.dp(14), 0, 0);
            c.addView(t);
            TextView s = Ui.text(sub, 11f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(5), 0, 0);
            c.addView(s);
            Ui.tap(c, l);
            return c;
        }

        /** 房产档案入口卡：一张卡说清里面有什么（房产信息 + 合同/证件计数）。 */
        private LinearLayout archiveEntryCard() {
            LinearLayout card = Ui.card(Ui.CARD, 16, 16);
            LinearLayout row = Ui.row();
            row.addView(Ui.iconTile("folder", 44, Ui.TINT_WARM, Ui.INK));
            LinearLayout col = Ui.col();
            col.addView(Ui.title("房产档案", 15.5f));
            TextView brief = Ui.text(Data.PROPERTY.brief(), 11.5f, Ui.INK2, false);
            brief.setSingleLine(true);
            brief.setEllipsize(TextUtils.TruncateAt.END);
            brief.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(brief);
            TextView count = Ui.text(archiveCountText(), 11f, Ui.INK3, false);
            count.setPadding(0, Ui.dp(2), 0, 0);
            col.addView(count);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 15, Ui.INK3));
            card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            Ui.tap(card, v -> act.push(new Property(act)));
            return card;
        }

        /**
         * 合同与证件的计数行：只列有数据的项，两项都为 0 时给引导文案。
         * 口径：不显示「0 份」这种负信息（文档 5.1 / 口径记录 #1）。
         */
        private String archiveCountText() {
            int contracts = Data.CONTRACTS.size();
            int certs = Data.CERTS.size();
            StringBuilder sb = new StringBuilder();
            if (contracts > 0) {
                sb.append(contracts).append(" 份合同");
            }
            if (certs > 0) {
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append(certs).append(" 份证件");
            }
            return sb.length() == 0 ? "还没有资料，点这里添加" : sb.toString();
        }

        private LinearLayout memoCard() {
            LinearLayout card = Ui.card(Ui.CARD, 16, 16);
            LinearLayout row = Ui.row();
            row.addView(Ui.iconTile("pin", 36, Ui.TINT_CLAY, Ui.INK));
            LinearLayout col = Ui.col();
            col.addView(Ui.title("家庭备忘", 15f));
            TextView sub = Ui.text(Data.NOTES.size() + " 条 · " + Data.pinnedCount() + " 条置顶", 11f, Ui.INK3, false);
            sub.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(sub);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 15, Ui.INK3));
            card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            Ui.tap(card, v -> act.push(new NotePages.Notes(act)));
            return card;
        }

        private LinearLayout updatesCard() {
            LinearLayout updates = Ui.titledCard("最近更新", Data.UPDATES.size() + " 条改动");
            if (Data.UPDATES.isEmpty()) {
                updates.addView(Ui.text("还没有改动记录", 12f, Ui.INK3, false));
                return updates;
            }
            int show = Math.min(5, Data.UPDATES.size());
            for (int i = 0; i < show; i++) {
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
                Ui.tap(row, v -> {
                    open(u);
                });
                updates.addView(row);
                if (i < show - 1) {
                    updates.addView(Ui.divider());
                }
            }
            return updates;
        }

        private void open(Data.Update u) {
            for (Data.Doc d : Store.allDocs()) {
                if (u.what.contains(d.name)) {
                    act.push(new DocDetail(act, d, Data.CONTRACTS.contains(d) ? Data.CONTRACTS : Data.CERTS, this::reload));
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

        private LinearLayout addressCard() {
            LinearLayout addr = Ui.card();
            LinearLayout arow = Ui.row();
            arow.addView(Ui.iconTile("home", 36, Ui.TINT_WARM, Ui.BRAND));
            LinearLayout acol = Ui.col();
            boolean hasAddr = !Data.PROPERTY.address.isEmpty();
            acol.addView(Ui.text("家庭住址", 10.5f, Ui.INK3, false));
            TextView av = Ui.text(hasAddr ? Data.PROPERTY.address : "还没填写，点「房产档案」补充", 13f, hasAddr ? Ui.INK : Ui.INK3, false);
            av.setLineSpacing(Ui.dp(4), 1f);
            av.setPadding(0, Ui.dp(5), 0, 0);
            acol.addView(av);
            TextView note = Ui.text(hasAddr ? "产权地址 · 与购房合同一致" : "填好后可一键复制给家人", 10.5f, Ui.INK3, false);
            note.setPadding(0, Ui.dp(6), 0, 0);
            acol.addView(note);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            arow.addView(acol, lp);
            arow.addView(Ui.icon("copy", 17, Ui.INK3));
            addr.addView(arow);
            final View addrCard = addr;
            Ui.tap(addr, v -> {
                if (!hasAddr) {
                    Overlay.toast(act, "还没有填写住址");
                    return;
                }
                Overlay.copy(act, Data.PROPERTY.address, "已复制家庭住址");
                addrCard.animate().scaleX(1.02f).scaleY(1.02f).setDuration(120).withEndAction(() -> {
                    addrCard.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(Motion.SPRING).start();
                }).start();
            });
            return addr;
        }

        private LinearLayout backupCard() {
            LinearLayout card = Ui.card();
            card.addView(actionRow("download", "导出备份", "ZIP · 档案数据 + 原文件", () -> {
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(ZIP).putExtra(Intent.EXTRA_TITLE, "family-backup-" + stamp() + ".zip");
                act.startActivityForResult(i, REQ_EXPORT);
            }));
            card.addView(Ui.divider());
            card.addView(actionRow("upload", "导入备份", "按 id / 标题合并，同名以后导入的为准", () -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{ZIP, "application/json"});
                act.startActivityForResult(i, REQ_IMPORT);
            }));
            card.addView(Ui.divider());
            card.addView(actionRow("cloud", "云端备份位置", Store.cloudName(act), () -> {
                act.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_CLOUD);
            }));
            if (Store.cloudFolder(act) != null) {
                card.addView(Ui.divider());
                card.addView(autoRow());
                card.addView(Ui.divider());
                card.addView(actionRow("cloud", "立即备份到云端", Store.lastCloud(act), () -> {
                    Overlay.toast(act, "正在备份到云端…");
                    new Thread(() -> {
                        String msg;
                        try {
                            Store.backupCloud(act);
                            msg = "已备份到「" + Store.cloudName(act) + "」";
                        } catch (Exception e) {
                            msg = "备份失败：" + reason(e);
                        }
                        finish(msg);
                    }).start();
                }));
                card.addView(Ui.divider());
                card.addView(actionRow("back", "从云端恢复", "覆盖本机，用云端那份", () -> {
                    Overlay.confirm(act, "用云端备份覆盖本机？", "本机档案会被云端那份替换，原文件一起还原。", "恢复", true, () -> {
                        new Thread(() -> {
                            String msg;
                            try {
                                Store.restoreCloud(act);
                                msg = "已从云端恢复";
                            } catch (Exception e) {
                                msg = "恢复失败：" + reason(e);
                            }
                            finish(msg);
                        }).start();
                    });
                }));
            }
            return card;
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
            Ui.tap(row, v -> {
                tap.run();
            });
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
                Store.setAuto(act, on);
                Overlay.toast(act, on ? "已开启自动备份 · 保存后自动上传" : "已关闭自动备份");
                row.postDelayed(this::reload, 900);
            });
            row.addView(toggle);
            return row;
        }

        private void finish(String msg) {
            act.runOnUiThread(() -> {
                Overlay.toast(act, msg);
                reload();
            });
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_EXPORT && requestCode != REQ_IMPORT && requestCode != REQ_CLOUD) {
                return false;
            }
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return true;
            }
            Uri uri = data.getData();
            if (requestCode == REQ_EXPORT) {
                exportTo(uri);
            } else if (requestCode == REQ_CLOUD) {
                Store.setCloudFolder(act, uri);
                Overlay.toast(act, "云端备份位置已设为「" + Store.cloudName(act) + "」");
                reload();
            } else {
                Overlay.confirm(act, "合并导入这份备份？", "按 id 合并档案、按标题合并笔记和提醒，本机独有的内容保留。", "合并导入", false, () -> {
                    new Thread(() -> {
                        String msg;
                        try (InputStream in = act.getContentResolver().openInputStream(uri)) {
                            if (in == null) {
                                throw new IllegalStateException("读不到这个文件");
                            }
                            int n = Store.importZip(act, in, true);
                            msg = "已导入，现在共 " + n + " 份档案";
                        } catch (Exception e) {
                            msg = "导入失败：" + reason(e);
                        }
                        finish(msg);
                    }).start();
                });
            }
            return true;
        }

        private void exportTo(Uri target) {
            try {
                File zip = Store.exportZip(act);
                try (InputStream in = new FileInputStream(zip);
                     OutputStream out = act.getContentResolver().openOutputStream(target)) {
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
                Overlay.toast(act, "导出失败：" + reason(e));
            }
        }
    }

    public static class Property extends Page {
        private boolean pendingCert;

        public Property(HomeActivity a) {
            super(a, "房产档案", "上传文件", null);
        }

        @Override
        protected void build() {
            setRightAction(this::uploadSheet);

            TextView sub = Ui.text(propertySubText(), 11f, Ui.INK3, false);
            add(sub, 2);

            // 合并入口后三段靠标题 + 顺序区分：房产信息 / 合同文件 / 证件资料，同一套段标题
            LinearLayout house = Ui.titledCard("房产信息", null);
            LinearLayout r = Ui.row();
            r.addView(Ui.rounded(R.drawable.property, 84, 60, 12));
            LinearLayout col = Ui.col();
            col.addView(Ui.title(Data.PROPERTY.house(), 15.5f));
            TextView meta = Ui.text(Data.PROPERTY.meta(), 11.5f, Ui.INK2, false);
            meta.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(meta);
            TextView no = Ui.text(Data.PROPERTY.certNo.isEmpty() ? "权证号待填写" : Data.PROPERTY.certNo, 10.5f, Ui.INK3, false);
            no.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(no);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            r.addView(col, lp);
            r.addView(Ui.icon("chev", 15, Ui.INK3));
            house.addView(r);
            Ui.tap(house, v -> {
                act.push(new PropertyInfo(act, this::reload));
            });
            add(house, 12);

            LinearLayout contractGroup = Ui.titledCard("合同文件", Data.CONTRACTS.size() + " 份");
            for (int i = 0; i < Data.CONTRACTS.size(); i++) {
                final Data.Doc d = Data.CONTRACTS.get(i);
                LinearLayout row = docRow(d, FileBox.isImage(d.name) ? "image" : "file");
                Ui.tap(row, v -> {
                    act.push(new DocDetail(act, d, Data.CONTRACTS, this::reload));
                });
                contractGroup.addView(row);
                if (i < Data.CONTRACTS.size() - 1) {
                    contractGroup.addView(Ui.divider());
                }
            }
            if (Data.CONTRACTS.isEmpty()) {
                contractGroup.addView(Ui.text("还没有合同，点右上角上传", 12f, Ui.INK3, false));
            }
            add(contractGroup, 16);

            LinearLayout certGroup = Ui.titledCard("证件资料", Data.CERTS.size() + " 份");
            certGroup.addView(certGrid());
            add(certGroup, 12);
        }

        /** 页头副行：小区名 + 有数据的计数项；合同与证件都为 0 时给引导文案，不显示「0 份」。 */
        private String propertySubText() {
            int contracts = Data.CONTRACTS.size();
            int certs = Data.CERTS.size();
            StringBuilder sb = new StringBuilder();
            if (!Data.PROPERTY.name.isEmpty()) {
                sb.append(Data.PROPERTY.name);
            }
            if (contracts > 0) {
                appendPart(sb, contracts + " 份合同");
            }
            if (certs > 0) {
                appendPart(sb, certs + " 份证件");
            }
            if (contracts == 0 && certs == 0) {
                appendPart(sb, "还没有资料，点这里添加");
            }
            return sb.toString();
        }

        private void appendPart(StringBuilder sb, String part) {
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(part);
        }

        private LinearLayout docRow(final Data.Doc d, String icon) {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.addView(Ui.iconTile(icon, 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            col.addView(Ui.text(d.name, 13.5f, Ui.INK, true));
            TextView meta = Ui.text(d.note, 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            return row;
        }

        private LinearLayout certGrid() {
            LinearLayout wrap = Ui.col();
            if (Data.CERTS.isEmpty()) {
                wrap.addView(Ui.text("还没有证件，点右上角上传", 12f, Ui.INK3, false));
                return wrap;
            }
            for (int i = 0; i < Data.CERTS.size(); i += 2) {
                final Data.Doc a = Data.CERTS.get(i);
                LinearLayout c1 = certCard(a);
                LinearLayout c2 = i + 1 < Data.CERTS.size() ? certCard(Data.CERTS.get(i + 1)) : null;
                LinearLayout pair = Ui.pair(c1, c2);
                if (i > 0) {
                    pair.setPadding(0, Ui.dp(12), 0, 0);
                }
                wrap.addView(pair);
            }
            return wrap;
        }

        private LinearLayout certCard(final Data.Doc d) {
            LinearLayout c = Ui.card(Ui.CARD, 16, 16);
            c.addView(Ui.iconTile("shield", 32, Ui.TINT_WARM, Ui.BRAND));
            TextView t = Ui.text(d.name, 13f, Ui.INK, true);
            t.setPadding(0, Ui.dp(12), 0, 0);
            c.addView(t);
            TextView s = Ui.text(d.hasFile() ? Data.sizeText(d.size) + " · " + d.date : d.note, 10.5f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(4), 0, 0);
            c.addView(s);
            Ui.tap(c, v -> {
                act.push(new DocDetail(act, d, Data.CERTS, this::reload));
            });
            return c;
        }

        private void uploadSheet() {
            Overlay.sheet(act, "添加档案 · 单份不超过 20 MB",
                    new String[]{"合同 · 从文件选择", "合同 · 从相册选择", "证件 · 从文件选择", "证件 · 从相册选择"},
                    new String[]{"file", "image", "shield", "camera"},
                    index -> {
                        pendingCert = index >= 2;
                        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType(index % 2 == 1 ? "image/*" : "*/*");
                        act.startActivityForResult(i, REQ_UPLOAD);
                    });
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_UPLOAD) {
                return false;
            }
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return true;
            }
            try {
                Data.Doc d = FileBox.add(act, data.getData(), pendingCert);
                (pendingCert ? Data.CERTS : Data.CONTRACTS).add(0, d);
                Data.log(Data.ME.name, "上传「" + d.name + "」");
                Store.save(act);
                reload();
                Overlay.toast(act, "已存入" + (pendingCert ? "证件资料" : "合同文件") + " · " + Data.sizeText(d.size));
            } catch (Exception e) {
                Overlay.toast(act, "上传失败：" + reason(e));
            }
            return true;
        }
    }

    public static class DocDetail extends Page {
        private final Data.Doc doc;
        private final List<Data.Doc> group;
        private final Runnable after;
        // 等用户选完另存位置再回写的档案
        private Data.Doc pending;

        public DocDetail(HomeActivity a, Data.Doc doc, List<Data.Doc> group, Runnable after) {
            super(a, doc.name, null, null);
            this.doc = doc;
            this.group = group;
            this.after = after;
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_SAVE_DOC) {
                return false;
            }
            final Data.Doc target = pending;
            pending = null;
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || target == null) {
                // 用户自己取消了，不算失败
                return true;
            }
            final Uri uri = data.getData();
            new Thread(() -> {
                String msg;
                try {
                    FileBox.exportTo(act, target, uri);
                    msg = "已另存为 · " + target.name;
                } catch (Exception e) {
                    msg = "另存失败：" + reason(e);
                }
                String text = msg;
                act.runOnUiThread(() -> Overlay.toast(act, text));
            }).start();
            return true;
        }

        @Override
        protected void build() {
            File f = FileBox.file(act, doc);
            Bitmap bmp = FileBox.image(act, doc, 900);

            FrameLayout preview = new FrameLayout(Ui.ctx());
            preview.setBackground(Ui.bg(Ui.TINT_SAND, 18));
            preview.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(230)));
            if (bmp != null) {
                ImageView iv = new ImageView(Ui.ctx());
                iv.setImageBitmap(bmp);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                preview.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            } else {
                IconView icon = Ui.icon(FileBox.isImage(doc.name) ? "image" : "file", 54, Ui.INK3);
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(Ui.dp(54), Ui.dp(54), Gravity.CENTER);
                dlp.bottomMargin = Ui.dp(14);
                preview.addView(icon, dlp);
            }
            String hintText = bmp != null && FileBox.isPdf(doc.name) ? "PDF 首页预览 · " + Data.sizeText(doc.size)
                    : bmp != null ? "原文件已存 · " + Data.sizeText(doc.size)
                    : f != null && f.isFile() ? "原文件已存 · 这个格式暂不支持预览"
                    : "还没有原文件 · 重新上传后可下载和分享";
            TextView hint = Ui.text(hintText, 11f, Ui.INK3, false);
            FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            hlp.bottomMargin = Ui.dp(18);
            preview.addView(hint, hlp);
            add(preview, 4);

            add(Ui.section("档案信息", null), 8);
            LinearLayout info = Ui.card();
            info.addView(Ui.kvRow("文件名称", doc.name));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("文件大小", Data.sizeText(doc.size)));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("类型", FileBox.isImage(doc.name) ? "图片" : "文档"));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("存档日期", doc.date));
            info.addView(Ui.divider());
            info.addView(Ui.kvRow("原文件", f != null && f.isFile() ? "已保存在本机" : "未附"));
            add(info);

            add(Ui.section("到期提醒", null), 8);
            LinearLayout remind = Ui.card();
            LinearLayout row = Ui.row();
            LinearLayout col = Ui.col();
            col.addView(Ui.text("证件到期提醒", 13.5f, Ui.INK, true));
            TextView sub = Ui.text("开启后，到期前 30 天在本机提醒你", 10.5f, Ui.INK3, false);
            sub.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(sub);
            row.addView(col, Ui.weight(0, 1f));
            Toggle toggle = new Toggle(Ui.ctx(), doc.remind);
            toggle.setOnChange(on -> {
                doc.remind = on;
                Store.save(act);
            });
            row.addView(toggle);
            remind.addView(row);
            add(remind);

            LinearLayout actions = Ui.row();
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
            lp1.rightMargin = Ui.dp(10);
            TextView down = Ui.ghost("下载");
            down.setGravity(Gravity.CENTER);
            actions.addView(down, lp1);
            TextView share = Ui.ghost("分享");
            share.setGravity(Gravity.CENTER);
            actions.addView(share, new LinearLayout.LayoutParams(0, Ui.dp(42), 1f));
            Ui.tap(down, v -> {
                if (FileBox.file(act, doc) == null) {
                    Overlay.toast(act, "这份档案没有原文件，重新上传后才能导出");
                    return;
                }
                // 「下载」不再是写死的下载目录，而是让用户自己选位置（所有系统版本都能用）
                pending = doc;
                Intent pick = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(FileBox.mime(doc.name))
                        .putExtra(Intent.EXTRA_TITLE, doc.name);
                act.startActivityForResult(pick, REQ_SAVE_DOC);
            });
            Ui.tap(share, v -> {
                try {
                    Uri uri = FileBox.shareUri(act, doc);
                    Intent send = new Intent(Intent.ACTION_SEND).setType(FileBox.mime(doc.name))
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(Intent.createChooser(send, "分享档案"));
                } catch (Exception e) {
                    Overlay.toast(act, reason(e));
                }
            });
            add(actions, 18);

            if (group == null) {
                return;
            }
            TextView del = Ui.ghost("删除这份档案");
            del.setTextColor(Ui.DANGER);
            del.setGravity(Gravity.CENTER);
            Ui.tap(del, v -> {
                Overlay.confirm(act, "删除「" + doc.name + "」？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                    group.remove(doc);
                    FileBox.delete(act, doc);
                    Data.log(Data.ME.name, "删除「" + doc.name + "」");
                    Store.save(act);
                    if (after != null) {
                        after.run();
                    }
                    act.pop();
                    Overlay.toast(act, "已删除");
                });
            });
            add(del, 12);
        }
    }

    public static class PropertyInfo extends Page {
        private final Runnable after;
        private EditText name;
        private EditText room;
        private EditText area;
        private EditText layout;

        public PropertyInfo(HomeActivity a, Runnable after) {
            super(a, "房产信息", "保存", null);
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(this::save);
            TextView head = Ui.text("房号与权证号修改后需重新上传凭证，审核通过才生效。", 11f, Ui.INK3, false);
            head.setLineSpacing(Ui.dp(3), 1f);
            add(head, 4);

            LinearLayout card = Ui.card();
            name = new EditText(Ui.ctx());
            room = new EditText(Ui.ctx());
            area = new EditText(Ui.ctx());
            layout = new EditText(Ui.ctx());
            card.addView(Ui.fieldRow("小区名称", Data.PROPERTY.name, "必填", name));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("房号", Data.PROPERTY.room, "", room));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("建筑面积", Data.PROPERTY.area, "89.6", area));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("户型", Data.PROPERTY.layout, "三室两厅", layout));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("交付时间", Data.PROPERTY.deliver));
            card.addView(Ui.divider());
            card.addView(Ui.kvRow("权证号", Data.PROPERTY.certNo));
            add(card, 14);

            TextView save = Ui.pill("保存修改", true);
            save.setGravity(Gravity.CENTER);
            Ui.tap(save, v -> {
                save();
            });
            add(save, 16);
        }

        private void save() {
            String house = name.getText().toString().trim();
            if (house.isEmpty()) {
                Overlay.toast(act, "小区名称不能为空");
                name.setBackground(Ui.strokeBg(0x00000000, 8, Ui.DANGER, 1));
                name.animate().translationX(Ui.dp(6)).setDuration(60).withEndAction(() -> {
                    name.animate().translationX(0f).setDuration(160).setInterpolator(Motion.EASE).start();
                }).start();
                return;
            }
            Data.PROPERTY.name = house;
            Data.PROPERTY.room = room.getText().toString().trim();
            Data.PROPERTY.area = area.getText().toString().replace("㎡", "").trim();
            Data.PROPERTY.layout = layout.getText().toString().trim();
            Data.log(Data.ME.name, "更新房产信息");
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "房产信息已保存");
        }
    }
}
