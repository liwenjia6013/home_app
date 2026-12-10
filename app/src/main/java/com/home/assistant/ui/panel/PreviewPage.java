package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.Data;
import com.home.assistant.data.DocProvider;
import com.home.assistant.data.FileBox;
import com.home.assistant.data.Store;
import com.home.assistant.data.SyncTombstones;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.Ui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 统一全屏预览页（深色）：图片缩放/双击、PDF 翻页，右上「更多」出信息详情 / 分享 / 用其他应用打开 /
 * 加水印导出（仅证件图片）/ 另存为 / 删除。四种入口共用：
 * 合同、证件（Doc + group）、笔记附件（note + doc）、笔记图片/文件块（note + block）。
 */
public final class PreviewPage extends Page {
    private static final int REQ_SAVE = 4210;
    private static final int BG = 0xFF12100E;
    private static final int FG = 0xFFFFFFFF;
    private static final int FG2 = 0x80FFFFFF;

    private static final int ACT_INFO = 0;
    private static final int ACT_SHARE = 1;
    private static final int ACT_OPEN = 2;
    private static final int ACT_WATERMARK = 3;
    private static final int ACT_SAVE = 4;
    private static final int ACT_DELETE = 5;

    private final Data.Doc doc;
    private final List<Data.Doc> group;
    private final Data.Note note;
    private final Data.NoteBlock block;
    private final Runnable after;

    private LinearLayout rootView;
    private FrameLayout content;
    private TextView pageLabel;
    private int pageIndex = 0;
    private int pageCount = 0;
    private Bitmap shown;
    private Data.Doc pendingSave;
    private boolean downloading;

    /** 合同 / 证件（group 决定删除归属与墓碑类别）。 */
    public PreviewPage(HomeActivity a, Data.Doc doc, List<Data.Doc> group, Runnable after) {
        super(a, null, null, null);
        this.doc = doc;
        this.group = group;
        this.note = null;
        this.block = null;
        this.after = after;
    }

    /** 笔记附件。 */
    public PreviewPage(HomeActivity a, Data.Note note, Data.Doc doc, Runnable after) {
        super(a, null, null, null);
        this.doc = doc;
        this.group = null;
        this.note = note;
        this.block = null;
        this.after = after;
    }

    /** 笔记正文 image/file 块。 */
    public PreviewPage(HomeActivity a, Data.Note note, Data.NoteBlock block, Runnable after) {
        super(a, null, null, null);
        this.doc = block == null ? null : block.doc;
        this.group = null;
        this.note = note;
        this.block = block;
        this.after = after;
    }

    @Override
    protected boolean darkWindow() {
        return true;  // 深色全屏：状态栏/导航栏深底白字
    }

    @Override
    protected void build() {
        if (rootView != null) {
            removeView(rootView);
        }
        rootView = Ui.col();
        rootView.setBackgroundColor(BG);
        addView(rootView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rootView.addView(topBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(56)));

        content = new FrameLayout(Ui.ctx());
        rootView.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rootView.addView(footer(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        renderContent();
        maybeDownload();
    }

    private View topBar() {
        LinearLayout bar = Ui.row();
        bar.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(10), Ui.dp(12));

        FrameLayout back = new FrameLayout(Ui.ctx());
        back.setBackground(Ui.bg(0x33FFFFFF, 16));
        back.setContentDescription("返回");
        back.addView(Ui.icon("back", 18, FG), new FrameLayout.LayoutParams(Ui.dp(18), Ui.dp(18), Gravity.CENTER));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(32), Ui.dp(32));
        bar.addView(back, blp);
        Ui.tap(back, v -> act.pop());

        TextView name = Ui.text(doc == null ? "" : doc.name, 15f, FG, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = Ui.dp(12);
        nlp.rightMargin = Ui.dp(6);
        bar.addView(name, nlp);

        TextView more = Ui.text("⋯", 22f, FG, true);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("更多");
        bar.addView(more, new LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44)));
        Ui.tap(more, v -> showMore());
        return bar;
    }

    private View footer() {
        TextView f = Ui.text(footerText(), 11f, FG2, false);
        f.setGravity(Gravity.CENTER);
        f.setPadding(Ui.dp(16), Ui.dp(10), Ui.dp(16), Ui.dp(16));
        return f;
    }

    private String footerText() {
        if (doc == null) {
            return "";
        }
        String type = FileBox.isPdf(doc.name) ? "PDF" : (FileBox.isImage(doc.name) ? "图片" : "文档");
        String date = doc.date == null || doc.date.isEmpty() ? "" : doc.date;
        StringBuilder sb = new StringBuilder(Data.sizeText(doc.size));
        if (!date.isEmpty()) {
            sb.append(" · ").append(date);
        }
        sb.append(" · ").append(type);
        return sb.toString();
    }

    private boolean hasOriginal() {
        File f = FileBox.file(act, doc);
        return doc != null && doc.hasFile() && f != null && f.isFile();
    }

    /** 渲染内容区：图片（缩放）/ PDF（翻页）/ 其它格式占位 / 文件缺失。 */
    private void renderContent() {
        content.removeAllViews();
        if (shown != null && !shown.isRecycled()) {
            shown = null;  // 位图交给 ImageView 持有，这里只清引用，避免重复回收闪退
        }
        if (doc == null) {
            showMessage("文件已丢失", false, null);
            return;
        }
        if (!doc.hasFile()) {
            showMessage("文件已丢失", false, null);
            return;
        }
        File f = FileBox.file(act, doc);
        if (f == null || !f.isFile()) {
            if (downloading) {
                showMessage("正在下载原文件…", true, null);
            } else {
                showMessage("文件已丢失", false, null);
            }
            return;
        }
        if (FileBox.isImage(doc.name)) {
            Bitmap bmp = FileBox.image(act, doc, 2048);
            if (bmp == null) {
                showMessage("这个格式暂不支持预览", false, null);
                return;
            }
            shown = bmp;
            ImageView iv = new ImageView(Ui.ctx());
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            content.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            setupZoom(iv);
            return;
        }
        if (FileBox.isPdf(doc.name)) {
            FileBox.PdfPage p = FileBox.pdfPage(f, pageIndex, 2048);
            if (p == null) {
                showMessage("这个格式暂不支持预览", false, null);
                return;
            }
            pageCount = p.pageCount;
            pageIndex = Math.max(0, Math.min(pageCount - 1, pageIndex));
            shown = p.bitmap;
            ImageView iv = new ImageView(Ui.ctx());
            iv.setImageBitmap(p.bitmap);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            content.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            addPageBar();
            return;
        }
        // 其它格式：占位 + 「用其他应用打开」
        LinearLayout box = Ui.col();
        box.setGravity(Gravity.CENTER);
        box.addView(Ui.icon("file", 54, FG2), new LinearLayout.LayoutParams(Ui.dp(54), Ui.dp(54)));
        TextView tip = Ui.text("这个格式暂不支持预览", 12.5f, FG2, false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, Ui.dp(10), 0, 0);
        box.addView(tip);
        if (canOpenWithOther()) {
            TextView open = Ui.text("用其他应用打开", 13f, FG, true);
            open.setGravity(Gravity.CENTER);
            open.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), Ui.dp(8));
            open.setBackground(Ui.bg(0x33FFFFFF, 12));
            Ui.tap(open, v -> openWithOther());
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            olp.topMargin = Ui.dp(16);
            box.addView(open, olp);
        }
        content.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 居中提示（可带进度圈 / 可点重试）。 */
    private void showMessage(String text, boolean loading, Runnable onClick) {
        content.removeAllViews();
        LinearLayout box = Ui.col();
        box.setGravity(Gravity.CENTER);
        if (loading) {
            android.widget.ProgressBar pb = new android.widget.ProgressBar(Ui.ctx());
            box.addView(pb, new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(28)));
        }
        TextView t = Ui.text(text, 12.5f, FG2, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(12), 0, 0);
        box.addView(t);
        if (onClick != null) {
            Ui.tap(box, v -> onClick.run());
        }
        content.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** PDF 底部翻页条：‹ 第 N / M 页 ›。 */
    private void addPageBar() {
        LinearLayout bar = Ui.row();
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(0, 0, 0, Ui.dp(12));
        TextView prev = Ui.text("‹", 20f, pageIndex > 0 ? FG : FG2, true);
        prev.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        bar.addView(prev);
        pageLabel = Ui.text("第 " + (pageIndex + 1) + " / " + pageCount + " 页", 12f, FG, false);
        pageLabel.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        bar.addView(pageLabel);
        TextView next = Ui.text("›", 20f, pageIndex < pageCount - 1 ? FG : FG2, true);
        next.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        bar.addView(next);
        Ui.tap(prev, v -> turnPage(-1));
        Ui.tap(next, v -> turnPage(1));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        content.addView(bar, lp);
    }

    private void turnPage(int delta) {
        int target = pageIndex + delta;
        if (target < 0 || target >= pageCount) {
            return;
        }
        pageIndex = target;
        renderContent();
    }

    /** 图片：双指缩放 + 双击放大/还原。 */
    private void setupZoom(final ImageView iv) {
        final android.view.ScaleGestureDetector scale = new android.view.ScaleGestureDetector(Ui.ctx(),
                new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(android.view.ScaleGestureDetector d) {
                        float s = Math.max(1f, Math.min(4f, iv.getScaleX() * d.getScaleFactor()));
                        iv.setScaleX(s);
                        iv.setScaleY(s);
                        return true;
                    }
                });
        final android.view.GestureDetector tap = new android.view.GestureDetector(Ui.ctx(),
                new android.view.GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(MotionEvent e) {
                        return true;
                    }

                    @Override
                    public boolean onDoubleTap(MotionEvent e) {
                        float s = iv.getScaleX() > 1.2f ? 1f : 2f;
                        iv.animate().scaleX(s).scaleY(s).setDuration(180).start();
                        return true;
                    }
                });
        iv.setOnTouchListener((v, ev) -> {
            scale.onTouchEvent(ev);
            tap.onTouchEvent(ev);
            return true;
        });
    }

    /** 云端拉取的文件尚未下载（file 置空、pendingDoc 有 sha256）→ 后台下载，完成自动渲染。 */
    private void maybeDownload() {
        if (doc == null || downloading) {
            return;
        }
        String pendingKey = doc.cloudId == null || doc.cloudId.isEmpty() ? "" : doc.cloudId;
        final String sha = com.home.assistant.data.SyncPrefs.pendingDocSha(act, pendingKey);
        if (sha == null || sha.isEmpty()) {
            return;
        }
        if (hasOriginal()) {
            return;
        }
        downloading = true;
        showMessage("正在下载原文件…", true, null);
        final String key = pendingKey;
        new Thread(() -> {
            try {
                String filename = com.home.assistant.data.SyncPrefs.pendingFilename(act, sha);
                if (filename == null || filename.isEmpty()) {
                    filename = doc.name;
                }
                File out = com.home.assistant.data.SyncClient.downloadFile(
                        com.home.assistant.data.SyncPrefs.server(act),
                        com.home.assistant.data.SyncPrefs.token(act),
                        sha, FileBox.docsDir(act), filename);
                if (out != null && out.isFile()) {
                    doc.file = "docs/" + out.getName();
                    com.home.assistant.data.SyncPrefs.clearPendingDownload(act, sha);
                    com.home.assistant.data.SyncPrefs.clearPendingDoc(act, key.isEmpty() ? sha : key);
                    com.home.assistant.data.SyncPrefs.setFileHash(act, doc.file, sha);
                    Store.save(act);
                    act.runOnUiThread(() -> {
                        downloading = false;
                        reload();
                    });
                } else {
                    act.runOnUiThread(() -> retryDownload("下载失败，点此重试"));
                }
            } catch (Exception e) {
                act.runOnUiThread(() -> retryDownload("下载失败，点此重试"));
            }
        }).start();
    }

    private void retryDownload(String msg) {
        downloading = false;
        showMessage(msg, false, () -> {
            downloading = false;
            maybeDownload();
        });
    }

    // ---------- 更多菜单 ----------

    private void showMore() {
        List<String> labels = new ArrayList<>();
        List<String> icons = new ArrayList<>();
        final List<Integer> acts = new ArrayList<>();
        labels.add("信息详情");
        icons.add("info");
        acts.add(ACT_INFO);
        boolean original = hasOriginal();
        if (original) {
            labels.add("分享");
            icons.add("share");
            acts.add(ACT_SHARE);
            if (canOpenWithOther()) {
                labels.add("用其他应用打开");
                icons.add("file");
                acts.add(ACT_OPEN);
            }
        }
        if (isCertImage()) {
            labels.add("加水印导出");
            icons.add("shield");
            acts.add(ACT_WATERMARK);
        }
        if (original) {
            labels.add("另存为");
            icons.add("download");
            acts.add(ACT_SAVE);
        }
        labels.add("删除");
        icons.add("trash");
        acts.add(ACT_DELETE);
        Overlay.sheet(act, "更多操作", labels.toArray(new String[0]), icons.toArray(new String[0]),
                labels.size() - 1, index -> {
                    switch (acts.get(index)) {
                        case ACT_INFO:
                            act.push(new ArchivePages.DocDetail(act, doc, group, note == null ? null : this::reload));
                            break;
                        case ACT_SHARE:
                            shareFile();
                            break;
                        case ACT_OPEN:
                            openWithOther();
                            break;
                        case ACT_WATERMARK:
                            act.push(new ArchivePages.WatermarkPage(act, doc));
                            break;
                        case ACT_SAVE:
                            saveAs();
                            break;
                        case ACT_DELETE:
                            deleteDoc();
                            break;
                        default:
                            break;
                    }
                });
    }

    private boolean isCertImage() {
        return group == Data.CERTS && doc != null && FileBox.isImage(doc.name);
    }

    private boolean canOpenWithOther() {
        if (doc == null || !doc.hasFile()) {
            return false;
        }
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(DocProvider.uriFor(doc.file), FileBox.mime(doc.name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i.resolveActivity(act.getPackageManager()) != null;
    }

    private void openWithOther() {
        if (doc == null || !doc.hasFile()) {
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(DocProvider.uriFor(doc.file), FileBox.mime(doc.name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            act.startActivity(i);
        } catch (Exception e) {
            Overlay.toast(act, "没有能打开这个文件的应用");
        }
    }

    private void shareFile() {
        try {
            Uri uri = FileBox.shareUri(act, doc);
            Intent send = new Intent(Intent.ACTION_SEND).setType(FileBox.mime(doc.name))
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(Intent.createChooser(send, "分享档案"));
        } catch (Exception e) {
            Overlay.toast(act, "分享失败：" + reason(e));
        }
    }

    private void saveAs() {
        if (!hasOriginal()) {
            Overlay.toast(act, "这份档案没有原文件，重新上传后才能导出");
            return;
        }
        pendingSave = doc;
        Intent pick = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(FileBox.mime(doc.name))
                .putExtra(Intent.EXTRA_TITLE, doc.name);
        act.startActivityForResult(pick, REQ_SAVE);
    }

    @Override
    public boolean onResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_SAVE) {
            return false;
        }
        final Data.Doc target = pendingSave;
        pendingSave = null;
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
            final String text = msg;
            act.runOnUiThread(() -> Overlay.toast(act, text));
        }).start();
        return true;
    }

    /** 删除：按来源弹对应确认，确认后移除记录/块/附件、删文件（查引用）、写日志、save、关预览、刷新。 */
    private void deleteDoc() {
        if (doc == null) {
            return;
        }
        if (block != null) {
            final boolean image = "image".equals(block.type);
            Overlay.confirm(act, image ? "删除这张图片？" : "删除这个文件？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                if (note == null) {
                    return;
                }
                note.blocks.remove(block);
                if (!Store.fileReferenced(doc.file)) {
                    FileBox.delete(act, doc);
                }
                Data.log(Data.ME.name, (image ? "删除笔记图片「" : "删除笔记文件「") + doc.name + "」");
                note.body = com.home.assistant.data.NoteBlocks.body(note.blocks);
                note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                Store.save(act);
                finishDelete();
            });
            return;
        }
        if (note != null) {
            Overlay.confirm(act, "删除附件「" + doc.name + "」？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                note.attachments.remove(doc);
                if (!Store.fileReferenced(doc.file)) {
                    FileBox.delete(act, doc);
                }
                Data.log(Data.ME.name, "删除笔记附件「" + doc.name + "」");
                note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                Store.save(act);
                finishDelete();
            });
            return;
        }
        final List<Data.Doc> target = group;
        if (target == null) {
            return;  // 只读（无归属）时不删
        }
        Overlay.confirm(act, "删除「" + doc.name + "」？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
            String cat = target == Data.CERTS ? SyncTombstones.CAT_CERTS : SyncTombstones.CAT_CONTRACTS;
            SyncTombstones.mark(act, cat, SyncTombstones.docClientId(doc), doc.cloudId);
            target.remove(doc);
            // 先移出自己再查引用：还被证件/笔记共用时不删磁盘原文件，删最后一份引用才删
            if (!Store.fileReferenced(doc.file)) {
                FileBox.delete(act, doc);
            }
            Data.log(Data.ME.name, "删除「" + doc.name + "」");
            Store.save(act);
            finishDelete();
        });
    }

    private void finishDelete() {
        if (after != null) {
            after.run();
        }
        act.pop();
        Overlay.toast(act, "已删除");
    }

    private static String reason(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "未知错误" : m;
    }
}
