package com.home.assistant.ui.panel;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.graphics.Bitmap;
import android.graphics.Paint;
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
import com.home.assistant.data.DocProvider;
import com.home.assistant.data.FileBox;
import com.home.assistant.data.Store;
import com.home.assistant.data.SyncTombstones;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Motion;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;
import com.home.assistant.ui.view.Watermark;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class ArchivePages {
    private static final int REQ_UPLOAD = 4101;
    private static final int REQ_SAVE_DOC = 4105;
    private static final int REQ_WATERMARK_SAVE = 4106;
    public static final int REQ_WATERMARK_STORAGE = 4107;

    private ArchivePages() {
    }

    private static String reason(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    /** 缩略图内存缓存：key = 文件相对路径，8MB 上限，防重复解码。 */
    private static final android.util.LruCache<String, Bitmap> THUMBS =
            new android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value == null ? 0 : value.getByteCount();
                }
            };

    /** 缩略图块：图片异步解码缩略图，非图片/失败用默认图标，PDF 右下加「PDF」角标。 */
    static View thumbTile(final HomeActivity act, final Data.Doc d, final int sizeDp, final int radiusDp) {
        boolean isImg = FileBox.isImage(d.name);
        boolean pdf = FileBox.isPdf(d.name);
        FrameLayout box = new FrameLayout(Ui.ctx());
        box.setBackground(Ui.bg(Ui.TINT_SAND, radiusDp));
        box.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(sizeDp), Ui.dp(sizeDp)));
        float iconSize = sizeDp * 0.52f;
        IconView ic = Ui.icon(isImg ? "image" : "file", iconSize, Ui.INK3);
        box.addView(ic, new FrameLayout.LayoutParams(Ui.dp(iconSize), Ui.dp(iconSize), Gravity.CENTER));
        if (pdf) {
            TextView badge = Ui.text("PDF", 9f, 0xFFFFFFFF, true);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.bg(Ui.BRAND, 3));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(24), Ui.dp(12), Gravity.BOTTOM | Gravity.END);
            blp.bottomMargin = Ui.dp(2);
            blp.rightMargin = Ui.dp(2);
            box.addView(badge, blp);
        }
        if (isImg && d.hasFile()) {
            ImageView iv = new ImageView(Ui.ctx());
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            final float r = radiusDp;
            iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(r));
                }
            });
            box.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            bindThumb(act, iv, d, sizeDp);
        }
        return box;
    }

    private static void bindThumb(final HomeActivity act, final ImageView iv, final Data.Doc d, final int sizeDp) {
        final String key = d.file == null ? "" : d.file;
        Bitmap cached = key.isEmpty() ? null : THUMBS.get(key);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        new Thread(() -> {
            Bitmap bmp = FileBox.image(act, d, Ui.dp(sizeDp) * 2);
            if (bmp != null && !key.isEmpty()) {
                THUMBS.put(key, bmp);
            }
            final Bitmap out = bmp;
            act.runOnUiThread(() -> iv.setImageBitmap(out));
        }).start();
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

            // 页头：只留标题（右上头像快捷入口已删），按提醒页写法 padding 8/10 + 固定高 58
            LinearLayout head = Ui.row();
            head.setPadding(0, Ui.dp(8), 0, Ui.dp(10));
            head.addView(Ui.title("家庭档案", 24f), Ui.weight(0, 1f));
            add(head, 0, Ui.dp(58));

            // 数据读不出来时先示警，不能让用户以为档案真的空了（不自动覆盖损坏文件）
            if (Data.CORRUPT) {
                add(warnCard("本机数据无法读取，可从云端备份恢复", "去数据与备份",
                        () -> act.push(new SettingPages.Backup(act))), 14);
            }

            // 房产信息卡直接放在档案页首屏（原 PropertyHome 二级页取消）；下面四张入口卡进合同/证件/福利/备忘
            add(houseCard(), 12);
            add(entryCard("folder", Ui.TINT_SAND, "合同文件", contractsSub(), v -> act.push(new Contracts(act))), 16, Ui.dp(92));
            add(entryCard("shield", Ui.TINT_SAND, "证件资料", certsSub(), v -> act.push(new Certs(act))), 12, Ui.dp(92));
            add(entryCard("wallet", Ui.TINT_CLAY, "公司福利", welfareSub(), v -> act.push(new WelfarePages.WelfareList(act))), 12, Ui.dp(92));
            add(entryCard("pin", Ui.TINT_CLAY, "家庭备忘", memoSubText(), v -> act.push(new NotePages.Notes(act))), 12, Ui.dp(92));

            String saveErr = Store.saveError();
            if (!saveErr.isEmpty()) {
                add(warnCard(saveErr, "去数据与备份", () -> act.push(new SettingPages.Backup(act))), 10);
            }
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



        /** 合同入口副行：N 份 · 最近 MM-DD（最近=该组 date 的 max）。 */
        private String contractsSub() {
            return docGroupSub(Data.CONTRACTS, "还没有合同，点这里上传");
        }

        /** 证件入口副行：N 份 · 最近 MM-DD（与合同走同一 helper）。 */
        private String certsSub() {
            return docGroupSub(Data.CERTS, "还没有证件，点这里上传");
        }

        /** 备忘卡副行：只有 N 条（置顶已删）；0 条给引导文案。 */
        private String memoSubText() {
            return Data.NOTES.isEmpty() ? "还没有备忘，点这里写一条" : Data.NOTES.size() + " 条";
        }

        /** 公司福利卡副行：0 张给引导文案，N 张给数量。 */
        private String welfareSub() {
            return Data.WELFARE.isEmpty() ? "福利卡号和密码，点一下复制" : Data.WELFARE.size() + " 张卡 · 点开使用";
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
                        d.updatedAtMs = Data.nextUpdatedAt(0);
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
        private boolean multi;
        private final java.util.Set<Data.Doc> sel = new java.util.HashSet<>();
        private LinearLayout selBar;
        private TextView selCount;
        private com.home.assistant.ui.view.SwipeRow openRow;

        public Contracts(HomeActivity a) {
            super(a, "合同文件", false);
        }

        @Override
        protected void build() {
            if (multi) {
                setRightAction(this::exitMulti);
                setRightLabel("取消");
            } else {
                initUpload();
                setRightLabel("上传");
            }
            TextView sub = Ui.text(Data.CONTRACTS.isEmpty() ? "还没有合同" : "共 " + docGroupSub(Data.CONTRACTS, ""), 11f, Ui.INK3, false);
            if (multi) {
                sub.setVisibility(View.GONE);
            }
            add(sub, 2);

            selBar = Ui.col();
            add(selBar, 0);
            renderSelBar();

            LinearLayout group = Ui.card();
            scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
                if (openRow != null && openRow.isOpen()) {
                    openRow.close();
                    openRow = null;
                }
            });
            for (int i = 0; i < Data.CONTRACTS.size(); i++) {
                final Data.Doc d = Data.CONTRACTS.get(i);
                LinearLayout row = docRow(d, multi && sel.contains(d));
                if (multi) {
                    Ui.tap(row, v -> toggleSel(d));
                    row.setOnLongClickListener(v -> {
                        toggleSel(d);
                        return true;
                    });
                    group.addView(row);
                } else {
                    com.home.assistant.ui.view.SwipeRow sr = new com.home.assistant.ui.view.SwipeRow(Ui.ctx(), row, () -> {
                        Overlay.confirm(act, "删除「" + d.name + "」？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                            Data.CONTRACTS.remove(d);
                            SyncTombstones.mark(act, SyncTombstones.CAT_CONTRACTS, SyncTombstones.docClientId(d), d.cloudId);
                            FileBox.delete(act, d);
                            Data.log(Data.ME.name, "删除「" + d.name + "」");
                            Store.save(act);
                            reload();
                            Overlay.toast(act, "已删除");
                        });
                    });
                    sr.setOnOpen(r -> {
                        if (openRow != null && openRow != r) {
                            openRow.close();
                        }
                        openRow = r;
                    });
                    group.addView(sr);
                }
                if (i < Data.CONTRACTS.size() - 1) {
                    group.addView(Ui.divider());
                }
            }
            if (Data.CONTRACTS.isEmpty()) {
                group.addView(Ui.text("还没有合同，点右上角上传", 12f, Ui.INK3, false));
            }
            add(group, 8);
        }

        private View check(Data.Doc d) {
            TextView c = Ui.text(sel.contains(d) ? "✓" : "", 12f, 0xFFFFFFFF, true);
            c.setGravity(Gravity.CENTER);
            if (sel.contains(d)) {
                c.setBackground(Ui.bg(Ui.BRAND, 11));
            } else {
                c.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
            }
            c.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            return c;
        }

        private LinearLayout docRow(final Data.Doc d, boolean selected) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(62));
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            // 非选中态给不透明白底（同卡片色+圆角），盖住 SwipeRow 的红底，未滑动时不透出
            row.setBackground(Ui.bg(selected ? Ui.TINT_WARM : Ui.CARD, 16));
            row.addView(thumbTile(act, d, 40, 8));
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
            if (multi) {
                row.addView(check(d));
            } else {
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> {
                    if (openRow != null && openRow.isOpen()) {
                        openRow.close();
                        openRow = null;
                        return;
                    }
                    act.push(new DocDetail(act, d, Data.CONTRACTS, this::reload));
                });
                row.setOnLongClickListener(v -> {
                    enterMulti(d);
                    return true;
                });
            }
            return row;
        }

        private void toggleSel(Data.Doc d) {
            if (sel.contains(d)) {
                sel.remove(d);
            } else {
                sel.add(d);
            }
            reload();
            renderSelBar();
        }

        private void enterMulti(Data.Doc d) {
            multi = true;
            sel.clear();
            sel.add(d);
            reload();
        }

        private void exitMulti() {
            multi = false;
            sel.clear();
            if (openRow != null) {
                openRow.close();
                openRow = null;
            }
            reload();
        }

        @Override
        public boolean onBackPressed() {
            if (openRow != null && openRow.isOpen()) {
                openRow.close();
                openRow = null;
                return true;
            }
            if (multi) {
                exitMulti();
                return true;
            }
            return false;
        }

        private void renderSelBar() {
            selBar.removeAllViews();
            if (!multi) {
                return;
            }
            LinearLayout bar = Ui.row();
            bar.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            bar.setBackground(Ui.bg(Ui.TINT_WARM, 12));
            bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(48)));
            selCount = Ui.text("已选 " + sel.size() + " 项", 12f, Ui.INK, false);
            bar.addView(selCount, Ui.weight(0, 1f));
            boolean all = Data.CONTRACTS.size() > 0 && sel.containsAll(Data.CONTRACTS);
            TextView allBtn = Ui.text(all ? "全不选" : "全选", 12f, Ui.BRAND, true);
            Ui.tap(allBtn, v -> {
                if (all) {
                    sel.clear();
                } else {
                    sel.addAll(Data.CONTRACTS);
                }
                reload();
                renderSelBar();
            });
            bar.addView(allBtn);
            TextView delBtn = Ui.text("删除", 12f, sel.isEmpty() ? Ui.INK3 : Ui.DANGER, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(16);
            Ui.tap(delBtn, v -> {
                if (sel.isEmpty()) {
                    return;
                }
                Overlay.confirm(act, "删除选中的 " + sel.size() + " 份合同？", "原文件会一起删除，删了就找不回来。", "删除", true, () -> {
                    for (Data.Doc d : sel) {
                        Data.CONTRACTS.remove(d);
                        SyncTombstones.mark(act, SyncTombstones.CAT_CONTRACTS, SyncTombstones.docClientId(d), d.cloudId);
                        FileBox.delete(act, d);
                    }
                    Data.log(Data.ME.name, "删除 " + sel.size() + " 份合同");
                    Store.save(act);
                    int cnt = sel.size();
                    exitMulti();
                    Overlay.toast(act, "已删除 " + cnt + " 项");
                });
            });
            bar.addView(delBtn, dlp);
            selBar.addView(bar);
        }
    }

    /** 证件资料二级页。 */
    public static class Certs extends DocsPage {
        private boolean multi;
        private final java.util.Set<Data.Doc> sel = new java.util.HashSet<>();
        private LinearLayout selBar;
        private TextView selCount;

        public Certs(HomeActivity a) {
            super(a, "证件资料", true);
        }

        @Override
        protected void build() {
            if (multi) {
                setRightAction(this::exitMulti);
                setRightLabel("取消");
            } else {
                initUpload();
                setRightLabel("上传");
            }
            TextView sub = Ui.text(Data.CERTS.isEmpty() ? "还没有证件" : "共 " + docGroupSub(Data.CERTS, ""), 11f, Ui.INK3, false);
            if (multi) {
                sub.setVisibility(View.GONE);
            }
            add(sub, 2);

            selBar = Ui.col();
            add(selBar, 0);
            renderSelBar();

            LinearLayout group = Ui.card();
            group.addView(certGrid());
            add(group, 8);
        }

        private View check(Data.Doc d) {
            TextView c = Ui.text(sel.contains(d) ? "✓" : "", 12f, 0xFFFFFFFF, true);
            c.setGravity(Gravity.CENTER);
            if (sel.contains(d)) {
                c.setBackground(Ui.bg(Ui.BRAND, 11));
            } else {
                c.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
            }
            c.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            return c;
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
            // 按 C 屏定高：缩略图 x16 y16、名称 y72、大小 y94、下距约 8 → 卡片 116
            LinearLayout c = Ui.card(multi && sel.contains(d) ? Ui.TINT_WARM : Ui.CARD, 16, 0);
            c.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(8));
            c.setMinimumHeight(Ui.dp(116));
            FrameLayout top = new FrameLayout(Ui.ctx());
            top.addView(thumbTile(act, d, 48, 10));
            if (multi) {
                FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.TOP | Gravity.END);
                top.addView(check(d), clp);
            }
            c.addView(top);
            TextView t = Ui.text(d.name, 13f, Ui.INK, true);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(0, Ui.dp(8), 0, 0);
            c.addView(t);
            TextView s = Ui.text(d.hasFile() ? Data.sizeText(d.size) + " · " + d.date : d.note, 10.5f, Ui.INK3, false);
            s.setPadding(0, Ui.dp(4), 0, 0);
            c.addView(s);
            if (multi) {
                Ui.tap(c, v -> toggleSel(d));
            } else {
                Ui.tap(c, v -> act.push(new DocDetail(act, d, Data.CERTS, this::reload)));
            }
            c.setOnLongClickListener(v -> {
                enterMulti(d);
                return true;
            });
            return c;
        }

        private void toggleSel(Data.Doc d) {
            if (sel.contains(d)) {
                sel.remove(d);
            } else {
                sel.add(d);
            }
            reload();
            renderSelBar();
        }

        private void enterMulti(Data.Doc d) {
            multi = true;
            sel.clear();
            sel.add(d);
            reload();
        }

        private void exitMulti() {
            multi = false;
            sel.clear();
            reload();
        }

        @Override
        public boolean onBackPressed() {
            if (multi) {
                exitMulti();
                return true;
            }
            return false;
        }

        private void renderSelBar() {
            selBar.removeAllViews();
            if (!multi) {
                return;
            }
            LinearLayout bar = Ui.row();
            bar.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            bar.setBackground(Ui.bg(Ui.TINT_WARM, 12));
            bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(48)));
            selCount = Ui.text("已选 " + sel.size() + " 项", 12f, Ui.INK, false);
            bar.addView(selCount, Ui.weight(0, 1f));
            boolean all = Data.CERTS.size() > 0 && sel.containsAll(Data.CERTS);
            TextView allBtn = Ui.text(all ? "全不选" : "全选", 12f, Ui.BRAND, true);
            Ui.tap(allBtn, v -> {
                if (all) {
                    sel.clear();
                } else {
                    sel.addAll(Data.CERTS);
                }
                reload();
                renderSelBar();
            });
            bar.addView(allBtn);
            TextView delBtn = Ui.text("删除", 12f, sel.isEmpty() ? Ui.INK3 : Ui.DANGER, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(16);
            Ui.tap(delBtn, v -> {
                if (sel.isEmpty()) {
                    return;
                }
                Overlay.confirm(act, "删除选中的 " + sel.size() + " 份证件？", "原文件会一起删除；成员详情里的关联证件也会一起消失。", "删除", true, () -> {
                    for (Data.Doc d : sel) {
                        Data.CERTS.remove(d);
                        SyncTombstones.mark(act, SyncTombstones.CAT_CERTS, SyncTombstones.docClientId(d), d.cloudId);
                        FileBox.delete(act, d);
                    }
                    Data.log(Data.ME.name, "删除 " + sel.size() + " 份证件");
                    Store.save(act);
                    int cnt = sel.size();
                    exitMulti();
                    Overlay.toast(act, "已删除 " + cnt + " 项");
                });
            });
            bar.addView(delBtn, dlp);
            selBar.addView(bar);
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

        private boolean isCert() {
            return group == Data.CERTS;
        }

        /** 后台按需下载云端文件（拉取时 file 置空、pendingDoc 记 sha256）；成功落 docs/ 并回填 file。 */
        private void triggerPendingDownload(final String sha256) {
            new Thread(() -> {
                try {
                    String filename = com.home.assistant.data.SyncPrefs.pendingFilename(act, sha256);
                    if (filename == null || filename.isEmpty()) {
                        filename = doc.name;
                    }
                    java.io.File out = com.home.assistant.data.SyncClient.downloadFile(
                            com.home.assistant.data.SyncPrefs.server(act),
                            com.home.assistant.data.SyncPrefs.token(act),
                            sha256, FileBox.docsDir(act), filename);
                    if (out != null && out.isFile()) {
                        // 回填 Doc.file 为 docs/ 相对路径 + 清 pending + 落盘 + 刷新
                        doc.file = "docs/" + out.getName();
                        com.home.assistant.data.SyncPrefs.clearPendingDownload(act, sha256);
                        String pendingKey = doc.cloudId == null || doc.cloudId.isEmpty() ? sha256 : doc.cloudId;
                        com.home.assistant.data.SyncPrefs.clearPendingDoc(act, pendingKey);
                        com.home.assistant.data.SyncPrefs.setFileHash(act, doc.file, sha256);
                        com.home.assistant.data.Store.save(act);
                        act.runOnUiThread(this::reload);
                    } else {
                        act.runOnUiThread(() -> Overlay.toast(act, "文件下载失败，请重试"));
                    }
                } catch (Exception e) {
                    act.runOnUiThread(() -> Overlay.toast(act, "文件下载失败，请重试"));
                }
            }).start();
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_SAVE_DOC) {
                return false;
            }
            final Data.Doc target = pending;
            pending = null;
            if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || target == null) {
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
            // 云端拉取的文件尚未下载（file 置空、pending 有 sha256）→ 后台按需下载后刷新。
            // 用 cloudId 做键（稳定且必填），退化为 sha256。
            String pendingKey = doc.cloudId == null || doc.cloudId.isEmpty() ? "" : doc.cloudId;
            String pendingSha = com.home.assistant.data.SyncPrefs.pendingDocSha(act, pendingKey);
            if (pendingSha != null && !pendingSha.isEmpty() && (doc.file == null || doc.file.isEmpty())) {
                triggerPendingDownload(pendingSha);
            }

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
                preview.addView(icon, dlp);
            }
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
            if (isCert()) {
                info.addView(Ui.divider());
                info.addView(memberRow());
            }
            add(info);

            // 底部三动作：预览（主）+ 加水印导出/分享 + 更多
            boolean previewable = doc.hasFile() && f != null && f.isFile()
                    && (FileBox.isImage(doc.name) || FileBox.isPdf(doc.name));
            TextView previewBtn = Ui.pill("预览", true);
            previewBtn.setGravity(Gravity.CENTER);
            previewBtn.setAlpha(previewable ? 1f : 0.5f);
            Ui.tap(previewBtn, v -> openPreview());
            add(previewBtn, 18);

            boolean watermark = isCert() && FileBox.isImage(doc.name);
            LinearLayout row2 = Ui.row();
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
            TextView secondary = Ui.ghost(watermark ? "加水印导出" : "分享");
            secondary.setGravity(Gravity.CENTER);
            row2.addView(secondary, lp2);
            TextView more = Ui.ghost("更多");
            more.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
            lp3.leftMargin = Ui.dp(10);
            row2.addView(more, lp3);
            Ui.tap(secondary, v -> {
                if (watermark) {
                    act.push(new WatermarkPage(act, doc));
                } else {
                    shareFile();
                }
            });
            Ui.tap(more, v -> {
                Overlay.sheet(act, "更多", new String[]{"分享", "另存为", "删除"}, new String[]{"share", "download", "trash"}, index -> {
                    if (index == 0) {
                        shareFile();
                    } else if (index == 1) {
                        saveAs();
                    } else {
                        deleteDoc();
                    }
                });
            });
            add(row2, 10);
        }

        /** 关联成员行（仅证件）：无关联显示「未关联 ›」，多人单行省略；点行进多选页。 */
        private View memberRow() {
            LinearLayout row = Ui.row();
            row.setPadding(0, Ui.dp(9), 0, Ui.dp(9));
            row.addView(Ui.text("关联成员", 12.5f, Ui.INK3, false));
            TextView val = Ui.text(membersText(), 11f, Ui.INK3, false);
            val.setSingleLine(true);
            val.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            vlp.leftMargin = Ui.dp(8);
            row.addView(val, vlp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            Ui.tap(row, v -> act.push(new MemberPicker(act, doc, this::reload)));
            return row;
        }

        private String membersText() {
            List<String> valid = new ArrayList<>();
            for (String m : doc.members) {
                if (isRealMember(m)) {
                    valid.add(m);
                }
            }
            if (valid.isEmpty()) {
                return "未关联 ›";
            }
            if (valid.size() == 1) {
                return valid.get(0);
            }
            if (valid.size() == 2) {
                return valid.get(0) + "、" + valid.get(1);
            }
            return valid.get(0) + "、" + valid.get(1) + " 等 " + valid.size() + " 人";
        }

        private boolean isRealMember(String name) {
            for (Data.Member m : Data.MEMBERS) {
                if (m.name.equals(name)) {
                    return true;
                }
            }
            return false;
        }

        private void openPreview() {
            if (!doc.hasFile() || FileBox.file(act, doc) == null) {
                Overlay.toast(act, "还没有原文件，重新上传后可预览");
                return;
            }
            if (!FileBox.isImage(doc.name) && !FileBox.isPdf(doc.name)) {
                Overlay.toast(act, "这个格式不支持系统预览，可以分享或另存");
                return;
            }
            Uri uri = DocProvider.uriFor(doc.file);
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, FileBox.mime(doc.name))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (i.resolveActivity(act.getPackageManager()) == null) {
                Overlay.toast(act, "没有能打开这个文件的应用");
                return;
            }
            act.startActivity(i);
        }

        private void shareFile() {
            try {
                Uri uri = FileBox.shareUri(act, doc);
                Intent send = new Intent(Intent.ACTION_SEND).setType(FileBox.mime(doc.name))
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(Intent.createChooser(send, "分享档案"));
            } catch (Exception e) {
                Overlay.toast(act, reason(e));
            }
        }

        private void saveAs() {
            if (FileBox.file(act, doc) == null) {
                Overlay.toast(act, "这份档案没有原文件，重新上传后才能导出");
                return;
            }
            pending = doc;
            Intent pick = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(FileBox.mime(doc.name))
                    .putExtra(Intent.EXTRA_TITLE, doc.name);
            act.startActivityForResult(pick, REQ_SAVE_DOC);
        }

        private void deleteDoc() {
            if (group == null) {
                return;
            }
            Overlay.confirm(act, "删除「" + doc.name + "」？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                String cat = group == Data.CERTS ? SyncTombstones.CAT_CERTS : SyncTombstones.CAT_CONTRACTS;
                SyncTombstones.mark(act, cat, SyncTombstones.docClientId(doc), doc.cloudId);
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
        }
    }

    /** 关联成员多选页：checkbox 复选，右上「完成」写回。 */
    public static class MemberPicker extends Page {
        private final Data.Doc doc;
        private final Runnable after;
        private final List<String> selected = new ArrayList<>();

        public MemberPicker(HomeActivity a, Data.Doc doc, Runnable after) {
            super(a, "关联成员", "完成", null);
            this.doc = doc;
            this.after = after;
            this.selected.addAll(doc.members);
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                doc.members.clear();
                doc.members.addAll(selected);
                Store.save(act);
                if (after != null) {
                    after.run();
                }
                act.pop();
                Overlay.toast(act, "已更新关联成员");
            });
            if (Data.MEMBERS.isEmpty()) {
                add(Ui.text("还没有家庭成员，先去成员页添加", 12f, Ui.INK3, false), 8);
                return;
            }
            LinearLayout card = Ui.card();
            for (int i = 0; i < Data.MEMBERS.size(); i++) {
                final Data.Member m = Data.MEMBERS.get(i);
                final String name = m.name;
                LinearLayout row = Ui.row();
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
                row.addView(Ui.initials(name, 34));
                LinearLayout col = Ui.col();
                col.addView(Ui.text(name, 13.5f, Ui.INK, false));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(12);
                row.addView(col, lp);
                final TextView box = Ui.text(selected.contains(name) ? "✓" : "", 16f, Ui.BRAND, true);
                row.addView(box);
                Ui.tap(row, v -> {
                    if (selected.contains(name)) {
                        selected.remove(name);
                    } else {
                        selected.add(name);
                    }
                    box.setText(selected.contains(name) ? "✓" : "");
                });
                card.addView(row);
                if (i < Data.MEMBERS.size() - 1) {
                    card.addView(Ui.divider());
                }
            }
            add(card, 8);
        }
    }

    /** 水印导出页：大图预览 + 文案输入 + 保存/分享，纯 Canvas 叠斜向平铺水印。 */
    public static class WatermarkPage extends Page {
        private final Data.Doc doc;
        private Bitmap base;
        private Bitmap result;
        private ImageView preview;
        private EditText input;
        private boolean saving;

        public WatermarkPage(HomeActivity a, Data.Doc doc) {
            super(a, "加水印导出", null, null);
            this.doc = doc;
        }

        @Override
        protected void build() {
            base = FileBox.image(act, doc, 2000);
            if (base == null) {
                add(Ui.text("读不到原图，无法加水印", 12f, Ui.INK3, false), 8);
                return;
            }
            preview = new ImageView(Ui.ctx());
            preview.setBackground(Ui.bg(Ui.TINT_SAND, 18));
            preview.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(320)));
            preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
            add(preview, 4);

            add(Ui.section("水印文案", null), 8);
            LinearLayout card = Ui.card();
            input = new EditText(Ui.ctx());
            input.setText("仅供 家庭档案 使用");
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
            input.setTextColor(Ui.INK);
            input.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f);
            input.setBackground(null);
            input.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            input.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { refresh(); }
                @Override public void afterTextChanged(android.text.Editable e) {}
            });
            card.addView(input);
            add(card);

            TextView note = Ui.text("水印只加在导出的副本上，原图不变", 10.5f, Ui.INK3, false);
            add(note, 8);

            LinearLayout row = Ui.row();
            TextView save = Ui.pill("保存到相册", true);
            save.setGravity(Gravity.CENTER);
            row.addView(save, new LinearLayout.LayoutParams(0, Ui.dp(44), 1f));
            TextView share = Ui.ghost("分享");
            share.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, Ui.dp(44), 1f);
            slp.leftMargin = Ui.dp(10);
            row.addView(share, slp);
            Ui.tap(save, v -> saveToAlbum());
            Ui.tap(share, v -> share());
            add(row, 18);

            refresh();
        }

        private void refresh() {
            String text = input.getText().toString();
            if (text.trim().isEmpty()) {
                text = "仅供 家庭档案 使用";
            }
            float density = Ui.ctx().getResources().getDisplayMetrics().density;
            result = Watermark.apply(base, text, density);
            preview.setImageBitmap(result);
            // 不主动 recycle：旧位图被 ImageView 替换后无强引用，交给 GC；避免与保存线程 compress 竞态
        }

        private void saveToAlbum() {
            if (saving) {
                return;
            }
            // API 26–28 要存储权限；29+ 走 MediaStore 免权限
            if (Build.VERSION.SDK_INT < 29
                    && act.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                act.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_WATERMARK_STORAGE);
                return;
            }
            saving = true;
            final Bitmap toSave = result;
            new Thread(() -> {
                String msg;
                try {
                    writeToAlbum(toSave);
                    msg = "已保存到相册";
                } catch (Exception e) {
                    msg = "保存失败：" + reason(e);
                }
                String text = msg;
                act.runOnUiThread(() -> {
                    saving = false;
                    Overlay.toast(act, text);
                });
            }).start();
        }

        @Override
        public void onPermissionResult(int requestCode, boolean granted) {
            if (requestCode != REQ_WATERMARK_STORAGE) {
                return;
            }
            if (granted) {
                saveToAlbum();
            } else {
                Overlay.toast(act, "没有相册写入权限，无法保存");
            }
        }

        /** 写到系统相册：29+ MediaStore（Pictures/家庭小管家，IS_PENDING）；26–28 公共 Pictures 子目录 + scanFile。 */
        private void writeToAlbum(Bitmap bmp) throws Exception {
            String name = "水印-" + baseName() + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.CHINA).format(new Date()) + ".png";
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/家庭小管家");
                values.put(MediaStore.Images.Media.IS_PENDING, 1);
                Uri uri = act.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri == null) {
                    throw new IllegalStateException("无法写入相册");
                }
                try (OutputStream os = act.getContentResolver().openOutputStream(uri)) {
                    if (os == null) {
                        throw new IllegalStateException("无法写入相册");
                    }
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
                    os.flush();
                }
                values.clear();
                values.put(MediaStore.Images.Media.IS_PENDING, 0);
                act.getContentResolver().update(uri, values, null, null);
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "家庭小管家");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IllegalStateException("无法创建相册目录");
                }
                File f = new File(dir, name);
                try (FileOutputStream os = new FileOutputStream(f)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
                    os.flush();
                }
                MediaScannerConnection.scanFile(act, new String[]{f.getAbsolutePath()}, new String[]{"image/png"}, null);
            }
        }

        private String baseName() {
            String n = doc.name == null ? "" : doc.name.trim();
            int i = n.lastIndexOf('.');
            if (i >= 0) {
                n = n.substring(0, i);
            }
            // sanitize 掉非法文件名字符，替换成 _
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < n.length(); k++) {
                char ch = n.charAt(k);
                boolean bad = ch == '/' || ch == ':' || ch == '*' || ch == '?' || ch == '"'
                        || ch == '<' || ch == '>' || ch == '|' || ch == '\\';
                sb.append(bad ? '_' : ch);
            }
            String out = sb.toString().trim();
            return out.isEmpty() ? "未命名" : out;
        }

        private void share() {
            try {
                File f = new File(act.getCacheDir(), "watermark-" + System.currentTimeMillis() + ".png");
                try (FileOutputStream os = new FileOutputStream(f)) {
                    result.compress(Bitmap.CompressFormat.PNG, 100, os);
                    os.flush();
                }
                Uri uri = DocProvider.uriForCache(f.getName());
                Intent send = new Intent(Intent.ACTION_SEND).setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(Intent.createChooser(send, "分享带水印副本"));
            } catch (Exception e) {
                Overlay.toast(act, "分享失败：" + reason(e));
            }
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
            TextView head = Ui.text("房号修改后需重新上传凭证。", 11f, Ui.INK3, false);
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
            Data.PROPERTY.updatedAtMs = Data.nextUpdatedAt(Data.PROPERTY.updatedAtMs);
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
