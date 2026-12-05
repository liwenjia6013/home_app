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
import java.util.Date;
import java.util.List;

public final class ArchivePages {
    private static final int REQ_UPLOAD = 4101;
    private static final int REQ_SAVE_DOC = 4105;

    private ArchivePages() {
    }

    private static String reason(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    /**
     * 合同 + 证件的计数文案（数据与备份页本机数据行、档案页段标题口径共用）：
     * 只列有数据的项，任何位置都不出现「0 份」；两项都为 0 时返回 zeroFallback。
     */
    static String dataCountText(int contracts, int certs, String zeroFallback) {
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
        if (sb.length() == 0) {
            return zeroFallback == null ? "" : zeroFallback;
        }
        return sb.toString();
    }

    /** 段标题右侧计数：0 时返回 null，标题行不显示计数（不出现「0 份」）。 */
    private static String sectionCount(int count, String unit) {
        return count > 0 ? count + " " + unit : null;
    }

    public static class Home extends Page {
        public Home(HomeActivity a) {
            super(a);
        }

        /** 上传时选的是合同还是证件（弹层后两项=证件），与原来的 Property 页一致。 */
        private boolean pendingCert;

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
                List<Data.Doc> group = pendingCert ? Data.CERTS : Data.CONTRACTS;
                group.add(0, d);
                Data.log(Data.ME.name, "上传「" + d.name + "」");
                // save() 是 boolean、失败不抛：满盘时必须回滚，不能提示「已存入」却没落盘
                if (!Store.save(act)) {
                    group.remove(d);
                    FileBox.delete(act, d);
                    reload();
                    Overlay.toast(act, "保存失败，文件没有存下，请检查存储空间");
                    return true;
                }
                reload();
                Overlay.toast(act, "已存入" + (pendingCert ? "证件资料" : "合同文件") + " · " + Data.sizeText(d.size));
            } catch (Exception e) {
                Overlay.toast(act, "上传失败：" + reason(e));
            }
            return true;
        }

        @Override
        protected void build() {
            navInset();

            // 页头：标题 + 上传文件 + 头像。「上传文件」原本在被删掉的房产档案二级页上，挪到这里
            LinearLayout head = Ui.row();
            head.addView(Ui.title("家庭档案", 24f), Ui.weight(0, 1f));
            // 深墨胶囊 r18（文档 9.1 / 画稿）：Ui.pill 是品牌橙 r12，不能用
            TextView upload = Ui.text("上传文件", 13f, 0xFFFFFFFF, true);
            upload.setGravity(Gravity.CENTER);
            upload.setMinWidth(Ui.dp(88));
            upload.setMinimumHeight(Ui.dp(36));
            upload.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
            upload.setBackground(Ui.bg(Ui.INK, 18));
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.rightMargin = Ui.dp(8);
            Ui.tap(upload, v -> uploadSheet());
            head.addView(upload, ulp);
            View avatar = Ui.familyAvatar(46);
            avatar.setOnClickListener(v -> {
                act.showTab(3);
                act.push(new SettingPages.Profile(act));
            });
            head.addView(avatar);
            add(head, 0, Ui.dp(64));

            // 数据读不出来时先示警，不能让用户以为档案真的空了（不自动覆盖损坏文件）
            if (Data.CORRUPT) {
                add(warnCard("本机数据无法读取，可从云端备份恢复", "去数据与备份",
                        () -> act.push(new SettingPages.Backup(act))), 14);
            }

            // 房产信息段：房产卡 + 住址行（内容来自被提升上来的房产档案二级页）
            add(Ui.section("房产信息", null), 4);
            add(houseCard(), 0);

            add(Ui.section("合同文件", sectionCount(Data.CONTRACTS.size(), "份")), 6);
            add(contractsBody(), 0);

            add(Ui.section("证件资料", sectionCount(Data.CERTS.size(), "份")), 6);
            add(certsBody(), 0);

            // 家庭备忘是独立功能，放最末（三段连续，不插别的卡）
            add(memoCard(), 16, Ui.dp(72));

            String saveErr = Store.saveError();
            if (!saveErr.isEmpty()) {
                // 保存失败时给一条去路：备份/导出现在都在设置的数据与备份页
                add(warnCard(saveErr, "去数据与备份", () -> act.push(new SettingPages.Backup(act))), 10);
            }
        }

        /** 房产信息卡：房产块（点进 PropertyInfo）+ 分割线 + 家庭住址行（点行编辑、右侧图标复制）。 */
        private LinearLayout houseCard() {
            LinearLayout card = Ui.card();
            LinearLayout r = Ui.row();
            // 图、文字列、chev 三者垂直居中（Ui.row() 本来就带 CENTER_VERTICAL，这里写死意图，防以后被改掉）
            r.setGravity(Gravity.CENTER_VERTICAL);
            // 方案 A（用户选定）：图顶距卡顶 19.8、图底到分割线 0~1.8，上下失衡 → 只补 12dp 下留白
            r.setPadding(0, 0, 0, Ui.dp(12));
            r.addView(Ui.rounded(R.drawable.property, 84, 60, 12));
            LinearLayout col = Ui.col();
            boolean noHouse = Data.PROPERTY.name.isEmpty() && Data.PROPERTY.room.isEmpty();
            boolean noDetail = noHouse && Data.PROPERTY.area.isEmpty() && Data.PROPERTY.layout.isEmpty();
            // 空态按文档 9.2：标题「点开填写小区与户型」、meta「小区 · 面积 · 户型待补充」
            TextView houseTitle = Ui.title(noHouse ? "点开填写小区与户型" : Data.PROPERTY.house(), 15.5f);
            houseTitle.setSingleLine(true);
            houseTitle.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(houseTitle);
            TextView meta = Ui.text(noDetail ? "小区 · 面积 · 户型待补充" : Data.PROPERTY.meta(), 11.5f, Ui.INK2, false);
            meta.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(meta);
            TextView no = Ui.text(Data.PROPERTY.certNo.isEmpty() ? "权证号待填写" : Data.PROPERTY.certNo, 10.5f, Ui.INK3, false);
            no.setPadding(0, Ui.dp(5), 0, 0);
            col.addView(no);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            r.addView(col, lp);
            // 文字列与 chev 之间留固定 12：原来只靠 weight 把箭头顶到右边，长小区名省略时会贴住。
            // chev 必须给固定 15×15：IconView 没有 onMeasure，WRAP_CONTENT 会吃掉整行宽度，
            // 同行 weight=1 的文字列被压成 0 宽（实测卡高 622.5dp、三行字竖排）
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(Ui.dp(15), Ui.dp(15));
            chevLp.leftMargin = Ui.dp(12);
            r.addView(Ui.icon("chev", 15, Ui.INK3), chevLp);
            card.addView(r);
            card.addView(Ui.divider());
            card.addView(addressRow());
            // 整卡点进编辑；住址行的复制图标有自己的点击，不会被这张卡吃掉
            Ui.tap(card, v -> act.push(new PropertyInfo(act, this::reload)));
            return card;
        }

        /**
         * 家庭住址行（房产信息卡内部）：点整行进编辑，右侧图标复制；没有住址时文案是引导、图标置灰。
         * 用户要求「住址没有地方维护」，所以点行的主语义是编辑，复制降级到图标。
         */
        private LinearLayout addressRow() {
            boolean hasAddr = !Data.PROPERTY.address.isEmpty();
            LinearLayout row = Ui.row();
            // 行高 64（文档 9.1）= 44 的复制热区盒 + 上下各 10；44 是触摸目标下限，缩内边距
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            LinearLayout col = Ui.col();
            col.addView(Ui.text("家庭住址", 10.5f, Ui.INK3, false));
            TextView addr = Ui.text(hasAddr ? Data.PROPERTY.address : "还没填写，点开补充",
                    13f, hasAddr ? Ui.INK : Ui.INK3, false);
            addr.setSingleLine(true);
            addr.setEllipsize(TextUtils.TruncateAt.END);
            addr.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(addr);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            row.addView(col, lp);
            // 复制区是 44×44 的独立热区（文档 5.1）：小于它的话，图标四周那圈会落回父容器、误进编辑页
            FrameLayout copyBox = new FrameLayout(Ui.ctx());
            copyBox.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
            View copy = Ui.icon("copy", 17, hasAddr ? Ui.INK3 : 0xFFD9CFC0);
            copyBox.addView(copy, new FrameLayout.LayoutParams(Ui.dp(17), Ui.dp(17), Gravity.CENTER));
            Ui.tap(copyBox, v -> {
                if (!hasAddr) {
                    // 置灰只是视觉提示，点了照样给一句话，别让用户以为没反应
                    Overlay.toast(act, "还没有填写住址");
                    return;
                }
                Overlay.copy(act, Data.PROPERTY.address, "已复制家庭住址");
            });
            row.addView(copyBox);
            Ui.tap(row, v -> act.push(new PropertyInfo(act, this::reload)));
            return row;
        }

        private LinearLayout contractsBody() {
            LinearLayout group = Ui.card();
            for (int i = 0; i < Data.CONTRACTS.size(); i++) {
                final Data.Doc d = Data.CONTRACTS.get(i);
                LinearLayout row = docRow(d, FileBox.isImage(d.name) ? "image" : "file");
                Ui.tap(row, v -> act.push(new DocDetail(act, d, Data.CONTRACTS, this::reload)));
                group.addView(row);
                if (i < Data.CONTRACTS.size() - 1) {
                    group.addView(Ui.divider());
                }
            }
            if (Data.CONTRACTS.isEmpty()) {
                group.addView(Ui.text("还没有合同，点右上角上传", 12f, Ui.INK3, false));
            }
            return group;
        }

        private LinearLayout certsBody() {
            LinearLayout group = Ui.card();
            group.addView(certGrid());
            return group;
        }

        private LinearLayout docRow(final Data.Doc d, String icon) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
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

        /** 备忘卡副行：0 计数不显示（「0 条 · 0 条置顶」属负信息），全空给引导文案。 */
        private String memoSubText() {
            int notes = Data.NOTES.size();
            int pinned = Data.pinnedCount();
            if (notes == 0) {
                return "还没有备忘，点这里写一条";
            }
            return pinned > 0 ? notes + " 条 · " + pinned + " 条置顶" : notes + " 条";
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



        private LinearLayout memoCard() {
            LinearLayout card = Ui.card(Ui.CARD, 16, 16);
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Ui.iconTile("pin", 36, Ui.TINT_CLAY, Ui.INK));
            LinearLayout col = Ui.col();
            col.addView(Ui.title("家庭备忘", 15f));
            TextView sub = Ui.text(memoSubText(), 11f, Ui.INK3, false);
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
        private EditText address;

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
            address = new EditText(Ui.ctx());
            card.addView(Ui.fieldRow("小区名称", Data.PROPERTY.name, "必填", name));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("房号", Data.PROPERTY.room, "", room));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("建筑面积", Data.PROPERTY.area, "89.6", area));
            card.addView(Ui.divider());
            card.addView(Ui.fieldRow("户型", Data.PROPERTY.layout, "三室两厅", layout));
            card.addView(Ui.divider());
            // 家庭住址（用户要求：原来只能在档案页看一眼，没处维护）：可空，清空即没填
            address.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
            card.addView(Ui.fieldRow("家庭住址", Data.PROPERTY.address, "选填 · 填了可一键复制", address));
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
            Data.PROPERTY.address = address.getText().toString().trim();
            Data.log(Data.ME.name, "更新房产信息");
            // 与导入/上传同口径：save() 失败不能说「已保存」，停在本页让用户重试
            if (!Store.save(act)) {
                Overlay.toast(act, "保存失败，请检查存储空间");
                return;
            }
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "房产信息已保存");
        }
    }
}
