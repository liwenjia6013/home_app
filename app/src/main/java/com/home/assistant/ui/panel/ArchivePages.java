package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.os.Build;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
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
import java.util.ArrayList;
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
    /**
     * 一组档案（合同/证件）入口副行：N 份 + 「最近 MM-DD」；最近取该组文件 date 的 max
     * （不是 get(0)、不是上传日志时间）；空组用 zeroText，不出现 0 计数。
     */
    static String docGroupSub(List<Data.Doc> group, String zeroText) {
        if (group.isEmpty()) {
            return zeroText;
        }
        String max = "";
        for (Data.Doc d : group) {
            if (d.date != null && d.date.compareTo(max) > 0) {
                max = d.date;
            }
        }
        String recent = max.length() >= 10 ? max.substring(5) : "";
        return group.size() + " 份" + (recent.isEmpty() ? "" : " · 最近 " + recent);
    }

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

    public static class Home extends Page {
        public Home(HomeActivity a) {
            super(a);
        }

        @Override
        protected void build() {
            navInset();

            // 页头：标题 + 头像（上传入口已挪进合同/证件二级页）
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
                add(warnCard("本机数据无法读取，可从云端备份恢复", "去数据与备份",
                        () -> act.push(new SettingPages.Backup(act))), 14);
            }

            // 方案 A（用户选定）：四张整行入口卡 350×96，房产信息 / 合同文件 / 证件资料 / 家庭备忘
            add(entryCard("home", Ui.TINT_WARM, "房产信息", propertySub(), v -> act.push(new PropertyHome(act))), 12, Ui.dp(96));
            add(entryCard("folder", Ui.TINT_SAND, "合同文件", contractsSub(), v -> act.push(new Contracts(act))), 12, Ui.dp(96));
            add(entryCard("shield", Ui.TINT_SAND, "证件资料", certsSub(), v -> act.push(new Certs(act))), 12, Ui.dp(96));
            add(entryCard("pin", Ui.TINT_CLAY, "家庭备忘", memoSubText(), v -> act.push(new NotePages.Notes(act))), 12, Ui.dp(96));

            String saveErr = Store.saveError();
            if (!saveErr.isEmpty()) {
                add(warnCard(saveErr, "去数据与备份", () -> act.push(new SettingPages.Backup(act))), 10);
            }
        }

        /** 入口卡：350×96、图标块 44、标题 15.5/700、副行 11.5/ink-2 单行省略、chev。 */
        private View entryCard(String icon, int tintBg, String title, String sub, View.OnClickListener l) {
            LinearLayout card = Ui.card(Ui.CARD, 16, 16);
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(Ui.iconTile(icon, 44, tintBg, Ui.INK));
            LinearLayout col = Ui.col();
            col.addView(Ui.title(title, 15.5f));
            TextView s = Ui.text(sub, 11.5f, Ui.INK2, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            s.setPadding(0, Ui.dp(3), 0, 0);
            col.addView(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 15, Ui.INK3));
            card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            Ui.tap(card, l);
            return card;
        }

        /** 房产信息入口副行：小区名 · 房号 · 面积；无房产名时引导文案。 */
        private String propertySub() {
            if (Data.PROPERTY.name.isEmpty() && Data.PROPERTY.room.isEmpty()) {
                return "点开填写小区与户型";
            }
            String h = (Data.PROPERTY.name + " " + Data.PROPERTY.room).trim();
            if (!Data.PROPERTY.area.isEmpty()) {
                h += " · " + Data.PROPERTY.area + "㎡";
            }
            return h;
        }

        /** 合同入口副行：N 份 · 最近 MM-DD（最近=该组 date 的 max）。 */
        private String contractsSub() {
            return docGroupSub(Data.CONTRACTS, "还没有合同，点这里上传");
        }

        /** 证件入口副行：N 份 · 最近 MM-DD（与合同走同一 helper）。 */
        private String certsSub() {
            return docGroupSub(Data.CERTS, "还没有证件，点这里上传");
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
    }

    /** 房产信息二级页：右上「编辑」进 PropertyInfo，页内是房产卡 + 住址行。 */
    public static class PropertyHome extends Page {
        public PropertyHome(HomeActivity a) {
            super(a, "房产信息", "编辑", null);
        }

        @Override
        protected void build() {
            setRightAction(() -> act.push(new PropertyInfo(act, this::reload)));
            add(houseCard(), 4);
        }

        /** 房产卡：房产块（点进 PropertyInfo）+ 分割线 + 家庭住址行（点行编辑、右侧图标复制）。 */
        private LinearLayout houseCard() {
            LinearLayout card = Ui.card();
            LinearLayout r = Ui.row();
            r.setGravity(Gravity.CENTER_VERTICAL);
            // 方案 A：图与分割线之间补 12dp 下留白，避免图压在分割线上
            r.setPadding(0, 0, 0, Ui.dp(12));
            r.addView(Ui.rounded(R.drawable.property, 84, 60, 12));
            LinearLayout col = Ui.col();
            boolean noHouse = Data.PROPERTY.name.isEmpty() && Data.PROPERTY.room.isEmpty();
            boolean noDetail = noHouse && Data.PROPERTY.area.isEmpty() && Data.PROPERTY.layout.isEmpty();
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
            LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(Ui.dp(15), Ui.dp(15));
            chevLp.leftMargin = Ui.dp(12);
            r.addView(Ui.icon("chev", 15, Ui.INK3), chevLp);
            card.addView(r);
            card.addView(Ui.divider());
            card.addView(addressRow());
            Ui.tap(card, v -> act.push(new PropertyInfo(act, this::reload)));
            return card;
        }

        /** 家庭住址行：点整行进编辑，右侧 44×44 图标复制；空态引导文案、图标置灰。 */
        private LinearLayout addressRow() {
            boolean hasAddr = !Data.PROPERTY.address.isEmpty();
            LinearLayout row = Ui.row();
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
            FrameLayout copyBox = new FrameLayout(Ui.ctx());
            copyBox.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
            View copy = Ui.icon("copy", 17, hasAddr ? Ui.INK3 : 0xFFD9CFC0);
            copyBox.addView(copy, new FrameLayout.LayoutParams(Ui.dp(17), Ui.dp(17), Gravity.CENTER));
            Ui.tap(copyBox, v -> {
                if (!hasAddr) {
                    Overlay.toast(act, "还没有填写住址");
                    return;
                }
                Overlay.copy(act, Data.PROPERTY.address, "已复制家庭住址");
            });
            row.addView(copyBox);
            Ui.tap(row, v -> act.push(new PropertyInfo(act, this::reload)));
            return row;
        }
    }

    /** 合同/证件二级页共用的上传多选与批量导入。 */
    public static abstract class DocsPage extends Page {
        private static final long MAX_FILE = 20L * 1024 * 1024;
        private static final long MAX_TOTAL = 200L * 1024 * 1024;
        protected final boolean cert;

        DocsPage(HomeActivity a, String title, boolean cert) {
            super(a, title, "上传", null);
            this.cert = cert;
        }

        String category() {
            return cert ? "证件资料" : "合同文件";
        }

        protected void initUpload() {
            setRightAction(this::startUpload);
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_UPLOAD) {
                return false;
            }
            if (resultCode != Activity.RESULT_OK || data == null) {
                return true;
            }
            List<Uri> uris = collectUris(data);
            if (uris.isEmpty()) {
                return true;
            }
            importBatch(uris);
            return true;
        }

        private void startUpload() {
            Overlay.sheet(act, "添加档案 · 单份不超过 20 MB",
                    new String[]{"从文件选择", "从相册选择"},
                    new String[]{"file", "image"},
                    index -> {
                        Intent i;
                        if (index == 0) {
                            i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        } else if (Build.VERSION.SDK_INT >= 33) {
                            // 根因：EXTRA_ALLOW_MULTIPLE 是给 SAF（OPEN_DOCUMENT/GET_CONTENT）用的，
                            // 系统照片选择器（ACTION_PICK_IMAGES）不认它，没设上限就退回单选。
                            // 正确做法是显式给 EXTRA_PICK_IMAGES_MAX = 系统上限，AndroidX 的
                            // PickMultipleVisualMedia 就是这么干的。
                            i = new Intent(MediaStore.ACTION_PICK_IMAGES)
                                    .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit());
                        } else {
                            // API 26–32 降级：GET_CONTENT，系统只回一份就按单份走，不报错
                            i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        }
                        act.startActivityForResult(i, REQ_UPLOAD);
                    });
        }

        private List<Uri> collectUris(Intent data) {
            List<Uri> uris = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) {
                for (int i = 0; i < cd.getItemCount(); i++) {
                    Uri u = cd.getItemAt(i).getUri();
                    if (u != null) {
                        uris.add(u);
                    }
                }
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
            return uris;
        }

        private void importBatch(List<Uri> uris) {
            final boolean multi = uris.size() >= 2;
            setRightLabel("上传中…");
            setRightEnabled(false);
            new Thread(() -> {
                int done = 0;
                int tooBig = 0;
                int failed = 0;
                int truncated = 0;
                long total = 0;
                List<Data.Doc> added = new ArrayList<>();
                List<Data.Doc> group = cert ? Data.CERTS : Data.CONTRACTS;
                for (Uri u : uris) {
                    long sz = sizeOf(u);
                    if (sz > MAX_FILE) {
                        tooBig++;
                        continue;
                    }
                    if (sz > 0 && total + sz > MAX_TOTAL) {
                        truncated++;
                        continue;
                    }
                    try {
                        Data.Doc d = FileBox.add(act, u, cert);
                        group.add(0, d);
                        added.add(d);
                        total += d.size;
                        done++;
                    } catch (Exception e) {
                        if (reason(e).contains("20 MB")) {
                            tooBig++;
                        } else {
                            failed++;
                        }
                    }
                }
                // 变更日志：单份记一条；批量只记一条汇总，防止一次 20 份冲光 30 条上限
                // 只有真存进去的才记日志：全失败（done==0）等于什么都没传，不写「批量上传 0 份」
                if (multi && done >= 1) {
                    int skipped = tooBig + failed + truncated;
                    Data.log(Data.ME.name, "批量上传 " + done + " 份 · " + category()
                            + (skipped > 0 ? "（" + skipped + " 份跳过）" : ""));
                } else if (done == 1 && !added.isEmpty()) {
                    Data.log(Data.ME.name, "上传「" + added.get(0).name + "」");
                }
                boolean saved = done > 0 && Store.save(act);
                final String msg;
                if (done > 0 && !saved) {
                    // 保存失败整批回滚：删文件、移出内存，不留半批
                    for (Data.Doc d : added) {
                        group.remove(d);
                        FileBox.delete(act, d);
                    }
                    msg = "保存失败，这次上传没有存下，请检查存储空间";
                } else {
                    long singleSize = (!multi && done == 1 && !added.isEmpty()) ? added.get(0).size : 0;
                    msg = resultMessage(done, tooBig, failed, truncated, multi, singleSize);
                }
                act.runOnUiThread(() -> {
                    setRightLabel("上传");
                    setRightEnabled(true);
                    reload();
                    Overlay.toast(act, msg);
                });
            }).start();
        }

        private String resultMessage(int done, int tooBig, int failed, int truncated, boolean multi, long singleSize) {
            if (done == 0) {
                if (tooBig > 0 && failed == 0 && truncated == 0) {
                    return "没有文件存入：都超过 20 MB";
                }
                if (truncated > 0 && tooBig == 0 && failed == 0) {
                    return "没有文件存入：超过单次 200 MB 上限";
                }
                return "没有文件存入";
            }
            if (!multi && tooBig == 0 && failed == 0 && truncated == 0) {
                return "已存入" + category() + " · " + Data.sizeText(singleSize);
            }
            if (tooBig == 0 && failed == 0 && truncated == 0) {
                return "已存入" + category() + " " + done + " 份";
            }
            StringBuilder sb = new StringBuilder("已存入 ").append(done).append(" 份");
            if (tooBig > 0) {
                sb.append("，").append(tooBig).append(" 份超过 20 MB 未上传");
            } else if (failed > 0) {
                sb.append("，").append(failed).append(" 份读取失败");
            }
            if (truncated > 0) {
                sb.append("，因超出单次 200 MB 上限跳过 ").append(truncated).append(" 份");
            }
            return sb.toString();
        }

        private long sizeOf(Uri u) {
            try (Cursor c = act.getContentResolver().query(u, null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int i = c.getColumnIndex(OpenableColumns.SIZE);
                    if (i >= 0 && !c.isNull(i)) {
                        return c.getLong(i);
                    }
                }
            } catch (Exception ignore) {
                // 拿不到大小就交给 FileBox.add 去限额
            }
            return -1;
        }
    }

    /** 合同文件二级页。 */
    public static class Contracts extends DocsPage {
        public Contracts(HomeActivity a) {
            super(a, "合同文件", false);
        }

        @Override
        protected void build() {
            initUpload();
            TextView sub = Ui.text(Data.CONTRACTS.isEmpty() ? "还没有合同" : "共 " + docGroupSub(Data.CONTRACTS, ""), 11f, Ui.INK3, false);
            add(sub, 2);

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
            add(group, 8);
        }

        private LinearLayout docRow(final Data.Doc d, String icon) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.addView(Ui.iconTile(icon, 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            TextView nm = Ui.text(d.name, 13.5f, Ui.INK, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nm);
            TextView meta = Ui.text(d.note, 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(meta);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            return row;
        }
    }

    /** 证件资料二级页。 */
    public static class Certs extends DocsPage {
        public Certs(HomeActivity a) {
            super(a, "证件资料", true);
        }

        @Override
        protected void build() {
            initUpload();
            TextView sub = Ui.text(Data.CERTS.isEmpty() ? "还没有证件" : "共 " + docGroupSub(Data.CERTS, ""), 11f, Ui.INK3, false);
            add(sub, 2);

            LinearLayout group = Ui.card();
            group.addView(certGrid());
            add(group, 8);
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
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(0, Ui.dp(12), 0, 0);
            c.addView(t);
            TextView s = Ui.text(d.hasFile() ? Data.sizeText(d.size) + " · " + d.date : d.note, 10.5f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(4), 0, 0);
            c.addView(s);
            Ui.tap(c, v -> act.push(new DocDetail(act, d, Data.CERTS, this::reload)));
            return c;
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
