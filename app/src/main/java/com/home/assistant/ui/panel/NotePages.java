package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.Data;
import com.home.assistant.data.FileBox;
import com.home.assistant.data.Store;
import com.home.assistant.data.SyncTombstones;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.IconView;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.RichText;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

import java.util.ArrayList;
import java.util.List;

public final class NotePages {
    private static final int REQ_NOTE_ATTACH = 4202;

    private NotePages() {
    }

    public static class Notes extends Page {
        private int filter = 0;
        private String query = "";
        private LinearLayout list;
        private TextView count;
        private EditText search;
        private Segment seg;
        private LinearLayout countWrap;
        private LinearLayout segWrap;
        private View searchWrap;
        private boolean multi;
        private final java.util.Set<Data.Note> sel = new java.util.HashSet<>();
        private LinearLayout selBar;
        private TextView selCount;
        private com.home.assistant.ui.view.SwipeRow openRow;

        public Notes(HomeActivity a) {
            super(a, "家庭备忘", "新建", null);
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                if (multi) {
                    exitMulti();
                } else {
                    act.pushUp(new NoteEdit(act, null, this::reload));
                }
            });
            setRightLabel("新建");   // 取消进浮条，右上不再放第二个取消
            setRightVisible(!multi);

            if (Data.NOTES.isEmpty()) {
                list = Ui.col();
                add(list, 12);
                renderList();
                return;
            }

            searchWrap = searchBox();
            add(searchWrap, 2);

            segWrap = Ui.col();
            seg = new Segment(Ui.ctx(), new String[]{"全部", "有附件"}, filter);
            seg.onSelect(index -> {
                filter = index;
                renderList();
            });
            segWrap.addView(seg);
            add(segWrap, 12);

            countWrap = Ui.col();
            count = Ui.text("", 11f, Ui.INK3, false);
            countWrap.addView(count);
            add(countWrap, 12);

            selBar = Ui.col();
            renderSelBar();

            list = Ui.col();
            scroll.getViewTreeObserver().addOnScrollChangedListener(() -> {
                if (openRow != null && openRow.isOpen()) {
                    openRow.close();
                    openRow = null;
                }
            });
            add(list, 12);
            renderList();

            if (multi) {
                applyMultiVisibility();
            }
        }

        private View searchBox() {
            FrameLayout wrap = new FrameLayout(Ui.ctx());
            wrap.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40)));
            wrap.setBackground(Ui.bg(Ui.CHIP, 20));

            IconView mag = Ui.icon("search", 16, Ui.INK3);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(Ui.dp(16), Ui.dp(16), Gravity.START | Gravity.CENTER_VERTICAL);
            mlp.leftMargin = Ui.dp(16);
            wrap.addView(mag, mlp);

            final EditText e = new EditText(Ui.ctx());
            search = e;
            e.setText(query);
            e.setHint("搜索标题或内容");
            e.setHintTextColor(Ui.INK3);
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            e.setBackground(null);
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            e.setPadding(Ui.dp(40), 0, Ui.dp(36), 0);

            final TextView clearBtn = Ui.text("×", 16f, Ui.INK3, true);
            clearBtn.setGravity(Gravity.CENTER);
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(Ui.dp(24), Ui.dp(24), Gravity.END | Gravity.CENTER_VERTICAL);
            clp.rightMargin = Ui.dp(10);
            clearBtn.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
            Ui.tap(clearBtn, v -> {
                query = "";
                e.setText("");
                renderList();
            });

            e.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                    query = s.toString();
                    clearBtn.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                    renderList();
                }
                @Override public void afterTextChanged(Editable s) {}
            });
            wrap.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(40)));
            wrap.addView(clearBtn, clp);
            return wrap;
        }

        private void applyMultiVisibility() {
            // 多选不隐藏搜索/分段/计数，置灰且「真禁用」（点击/聚焦/输入全无响应、不弹键盘）
            float alpha = multi ? 0.55f : 1f;
            disableRecursive(searchWrap, multi, alpha);
            disableRecursive(segWrap, multi, alpha);
            disableRecursive(countWrap, multi, alpha);
            if (search != null) {
                search.setFocusable(!multi);
                search.setFocusableInTouchMode(!multi);
                search.setClickable(!multi);
                search.setEnabled(!multi);
                if (multi) {
                    search.clearFocus();
                }
            }
            // 右上「取消」橙色文字动作 / 新建恢复胶囊
            setRightAsText(multi);
            // 底部为固定操作条腾出滚动空间（72），普通态恢复默认 30
            body.setPadding(Ui.dp(20), Ui.dp(6), Ui.dp(20), Ui.dp(multi ? 72 : 30));
        }

        /** 递归置灰并禁用/启用整棵子树（真禁用，不只是视觉）。 */
        private void disableRecursive(View v, boolean off, float alpha) {
            if (v == null) {
                return;
            }
            v.setAlpha(alpha);
            v.setEnabled(!off);
            v.setClickable(!off);
            v.setFocusable(!off);
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    disableRecursive(g.getChildAt(i), off, alpha);
                }
            }
        }

        private java.util.List<Data.Note> filtered() {
            java.util.List<Data.Note> out = new ArrayList<>();
            String q = query.trim().toLowerCase();
            for (Data.Note n : Data.NOTES) {
                if (filter == 1 && n.attachments.isEmpty()) {
                    continue;
                }
                if (!q.isEmpty()) {
                    boolean hit = (n.title != null && n.title.toLowerCase().contains(q))
                            || com.home.assistant.data.NoteBlocks.searchText(n).toLowerCase().contains(q);
                    if (!hit) {
                        continue;
                    }
                }
                out.add(n);
            }
            // 稳定分组：置顶在前、非置顶在后，组内按 Data.NOTES 原顺序（取消置顶自然回原索引位）
            java.util.List<Data.Note> pinned = new ArrayList<>();
            java.util.List<Data.Note> rest = new ArrayList<>();
            for (Data.Note n : out) {
                (n.pinned ? pinned : rest).add(n);
            }
            out.clear();
            out.addAll(pinned);
            out.addAll(rest);
            return out;
        }

        private void renderList() {
            java.util.List<Data.Note> shown = filtered();
            list.removeAllViews();
            boolean searching = !query.trim().isEmpty();
            if (count != null) {
                count.setText(searching ? "找到 " + shown.size() + " 条" : Data.NOTES.size() + " 条笔记");
                count.setVisibility(searching && shown.isEmpty() ? View.GONE : View.VISIBLE);
            }
            int idx = 0;
            for (Data.Note n : shown) {
                list.addView(wrapCard(n), cardParams(idx));
                idx++;
            }
            if (shown.isEmpty()) {
                LinearLayout empty = Ui.card();
                empty.addView(Ui.text(searching ? "没有匹配的备忘" : "还没有笔记，新建第一条", 13f, Ui.INK3, false));
                TextView tip = Ui.text(searching ? "换个关键词试试" : "", 10.5f, Ui.INK3, false);
                tip.setGravity(Gravity.CENTER);
                tip.setPadding(0, Ui.dp(6), 0, 0);
                empty.addView(tip);
                list.addView(empty, cardParams(0));
            }
        }

        private View wrapCard(final Data.Note n) {
            View card = noteCard(n, multi && sel.contains(n));
            if (multi) {
                return card;
            }
            com.home.assistant.ui.view.SwipeRow row = new com.home.assistant.ui.view.SwipeRow(Ui.ctx(), card, () -> {
                Overlay.confirm(act, "删除「" + Data.noteTitle(n) + "」？", "附件会一起删除，删了就找不回来。", "删除", true, () -> {
                    List<Data.Doc> files = Store.noteFiles(n);
                    Data.NOTES.remove(n);
                    SyncTombstones.mark(act, SyncTombstones.CAT_NOTES, SyncTombstones.noteClientId(n), n.cloudId);
                    for (Data.Doc d : files) {
                        if (!Store.fileReferenced(d.file)) {
                            FileBox.delete(act, d);
                        }
                    }
                    Data.log(Data.ME.name, "删除笔记「" + Data.noteTitle(n) + "」");
                    Store.save(act);
                    reload();
                    Overlay.toast(act, "笔记已删除");
                });
            }, () -> {
                // 置顶/取消置顶：不改 updatedAtMs、不写日志（本机偏好）
                boolean was = n.pinned;
                n.pinned = !was;
                Store.save(act);
                reload();
                Overlay.toast(act, was ? "已取消置顶" : "已置顶");
                if (!was) {
                    scrollToTop();   // 刚置顶 → 滚到顶部
                }
            });
            row.setPinned(n.pinned);   // 置顶格文案随状态（已置顶显示「取消置顶」）
            row.setOnOpen(r -> {
                if (openRow != null && openRow != r) {
                    openRow.close();
                }
                openRow = r;
            });
            return row;
        }

        private View noteCard(final Data.Note n, boolean selected) {
            LinearLayout c = Ui.card(selected ? 0xFFF7E6DA : Ui.CARD, 16, 16);
            LinearLayout top = Ui.row();
            TextView title = Ui.title(Data.noteTitle(n), 15f);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(title, Ui.weight(0, 1f));
            if (n.pinned && !multi) {
                TextView pinChip = Ui.text("置顶", 10f, 0xFFE07856, true);
                pinChip.setGravity(Gravity.CENTER);
                pinChip.setBackground(Ui.bg(0xFFFBECE5, 7));
                pinChip.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(18)));
                LinearLayout.LayoutParams plp = (LinearLayout.LayoutParams) pinChip.getLayoutParams();
                plp.rightMargin = Ui.dp(16);
                plp.gravity = Gravity.CENTER_VERTICAL;
                top.addView(pinChip);
            }
            if (multi) {
                top.addView(check(n));
            }
            c.addView(top);

            TextView body = Ui.text(RichText.rich(n.body.replace("\n", " ")), 12f, Ui.INK2, false);
            body.setMaxLines(2);
            body.setEllipsize(TextUtils.TruncateAt.END);
            body.setLineSpacing(Ui.dp(4), 1f);
            body.setPadding(0, Ui.dp(9), 0, 0);
            c.addView(body);

            if (!n.attachments.isEmpty()) {
                LinearLayout chipRow = Ui.row();
                chipRow.setPadding(0, Ui.dp(10), 0, 0);
                chipRow.addView(Ui.iconTile("file", 40, Ui.TINT_SAND, Ui.INK2));
                TextView chip = Ui.text("附件 " + n.attachments.size() + " 份", 10.5f, Ui.INK2, false);
                chip.setBackground(Ui.bg(Ui.CHIP, 8));
                chip.setPadding(Ui.dp(9), Ui.dp(5), Ui.dp(9), Ui.dp(5));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.leftMargin = Ui.dp(8);
                chipRow.addView(chip, clp);
                c.addView(chipRow);
            }

            TextView meta = Ui.text(Data.noteTimeText(n) + " · " + n.author, 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(10), 0, 0);
            c.addView(meta);

            if (multi) {
                Ui.tap(c, v -> toggleSel(n));
            } else {
                Ui.tap(c, v -> {
                    if (openRow != null && openRow.isOpen()) {
                        openRow.close();
                        openRow = null;
                        return;
                    }
                    act.push(new NoteDetail(act, n, this::reload));
                });
            }
            c.setOnLongClickListener(v -> {
                enterMulti(n);
                return true;
            });
            return c;
        }

        private View check(final Data.Note n) {
            TextView c = Ui.text(sel.contains(n) ? "✓" : "", 12f, 0xFFFFFFFF, true);
            c.setGravity(Gravity.CENTER);
            c.setBackground(Ui.bg(sel.contains(n) ? Ui.BRAND : 0x00000000, 11));
            if (!sel.contains(n)) {
                c.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
            }
            c.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            return c;
        }

        private void toggleSel(Data.Note n) {
            if (sel.contains(n)) {
                sel.remove(n);
            } else {
                sel.add(n);
            }
            renderList();
            renderSelBar();
        }

        private void enterMulti(Data.Note n) {
            multi = true;
            sel.clear();
            sel.add(n);
            if (openRow != null) {
                openRow.close();
                openRow = null;
            }
            setRightVisible(false);
            applyMultiVisibility();
            // 收起软键盘，别让输入法遮住选择栏
            try {
                android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(act.getWindow().getDecorView().getWindowToken(), 0);
                }
            } catch (Exception ignored) {
            }
            renderList();
            renderSelBar();
        }

        private void exitMulti() {
            multi = false;
            sel.clear();
            if (openRow != null) {
                openRow.close();
                openRow = null;
            }
            setRightVisible(true);
            applyMultiVisibility();
            renderList();
            renderSelBar();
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
            if (selBar == null) {
                return;
            }
            selBar.removeAllViews();
            if (!multi) {
                setBottomBar(null);   // 退出多选移除底部条
                return;
            }
            LinearLayout bar = Ui.row();
            bar.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            bar.setBackground(Ui.bg(Ui.CARD, 16));   // r16 浮起白卡
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(350), Ui.dp(56)));
            TextView cancel = Ui.text("取消", 12f, Ui.BRAND, true);
            Ui.tap(cancel, v -> exitMulti());
            bar.addView(cancel);
            LinearLayout.LayoutParams cancelGap = new LinearLayout.LayoutParams(Ui.dp(26), 1);
            bar.addView(new View(Ui.ctx()), cancelGap);
            selCount = Ui.text("已选 " + sel.size() + " 项", 12f, Ui.INK, false);
            bar.addView(selCount, Ui.weight(0, 1f));
            java.util.List<Data.Note> visible = filtered();
            boolean all = visible.size() > 0 && sel.containsAll(visible);
            TextView allBtn = Ui.text(all ? "全不选" : "全选", 12f, Ui.BRAND, true);
            Ui.tap(allBtn, v -> {
                if (all) {
                    sel.clear();
                } else {
                    sel.addAll(visible);
                }
                renderList();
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
                Overlay.confirm(act, "删除选中的 " + sel.size() + " 条备忘？", "笔记里的附件会一起删除，删了就找不回来。", "删除", true, () -> {
                    for (Data.Note n : sel) {
                        List<Data.Doc> files = Store.noteFiles(n);
                        Data.NOTES.remove(n);
                        SyncTombstones.mark(act, SyncTombstones.CAT_NOTES, SyncTombstones.noteClientId(n), n.cloudId);
                        for (Data.Doc d : files) {
                            if (!Store.fileReferenced(d.file)) {
                                FileBox.delete(act, d);
                            }
                        }
                    }
                    Data.log(Data.ME.name, "删除 " + sel.size() + " 条笔记");
                    Store.save(act);
                    int cnt = sel.size();
                    exitMulti();
                    reload();
                    Overlay.toast(act, "已删除 " + cnt + " 项");
                });
            });
            bar.addView(delBtn, dlp);
            selBar.setGravity(Gravity.CENTER_HORIZONTAL);   // 内部 350 白卡水平居中
            selBar.addView(bar);
            setBottomBar(selBar);   // 底部固定条，顶部头部不位移
            // 距底 22dp：setBottomBar 会加 MATCH_PARENT 的 LP，这里再补 bottomMargin
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) selBar.getLayoutParams();
            if (lp != null) {
                lp.bottomMargin = Ui.dp(22);
                selBar.setLayoutParams(lp);
            }
        }

        /** 置顶后滚到列表顶部（scroll 是 Page 的滚动容器）。 */
        private void scrollToTop() {
            if (scroll != null) {
                scroll.smoothScrollTo(0, 0);
            }
        }

        private LinearLayout.LayoutParams cardParams(int index) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (index > 0) {
                lp.topMargin = Ui.dp(12);
            }
            return lp;
        }
    }

    public static class NoteDetail extends Page {
        private final Data.Note note;
        private boolean multiAtt;
        private final java.util.Set<Data.Doc> attSel = new java.util.HashSet<>();
        private LinearLayout attSelBar;
        private TextView attSelCount;
        /** 已渲染的块视图（与 note.blocks 顺序对齐，跳过未知类型），用于锚点定位。 */
        private final List<View> blockViews = new ArrayList<>();
        /** 进入编辑时记录的锚点块索引（blockViews 下标）与块内偏移（px）。 */
        private int anchorIndex = -1;
        private int anchorOffsetPx = 0;
        /** 捕获锚点时的块数：保存返回时若块数变了（增/删块）就说明锚点身份可能移位，偏移不再可靠。 */
        private int anchorBlockCount = -1;
        /** 页头「编辑」防连点：300ms 内重复点击只进一次。 */
        private long lastEditTap = 0L;
        /** 保存后刷新列表的回调（标题改名后列表立即显示新标题）。 */
        private final Runnable onChanged;

        public NoteDetail(HomeActivity a, Data.Note note) {
            this(a, note, null);
        }

        public NoteDetail(HomeActivity a, Data.Note note, Runnable onChanged) {
            super(a, "笔记详情", null, null);
            this.note = note;
            this.onChanged = onChanged;
        }

        @Override
        protected void build() {
            buildHeaderEdit();
            add(Ui.title(Data.noteTitle(note), 24f), 6);
            TextView meta = Ui.text(note.author + " · " + Data.noteTimeText(note), 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
            add(meta);
            renderBlocks();

            attSelBar = Ui.col();
            add(attSelBar, 0);
            renderAttSelBar();

            if (!note.attachments.isEmpty()) {
                add(Ui.section("附件 · " + note.attachments.size() + " 份", null), 14);
                LinearLayout card = Ui.card();
                for (int i = 0; i < note.attachments.size(); i++) {
                    final Data.Doc d = note.attachments.get(i);
                    if (multiAtt) {
                        View row = attachRow(d, multiAtt && attSel.contains(d));
                        Ui.tap(row, v -> toggleAttSel(d));
                        row.setOnLongClickListener(v -> {
                            toggleAttSel(d);
                            return true;
                        });
                        card.addView(row);
                    } else {
                        View row = attachRow(d, false);
                        com.home.assistant.ui.view.SwipeRow sr = new com.home.assistant.ui.view.SwipeRow(Ui.ctx(), row, () -> {
                            Overlay.confirm(act, "删除附件「" + d.name + "」？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                                note.attachments.remove(d);
                                if (!Store.fileReferenced(d.file)) {
                                    FileBox.delete(act, d);
                                }
                                Data.log(Data.ME.name, "删除笔记附件「" + d.name + "」");
                                note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                                Store.save(act);
                                reload();
                                Overlay.toast(act, "已删除");
                            });
                        });
                        card.addView(sr);
                    }
                    if (i < note.attachments.size() - 1) {
                        card.addView(Ui.divider());
                    }
                }
                add(card);
            }
        }

        /** 页头右侧「编辑」文字按钮（44×32 热区、无底色、BRAND 加粗），单击进编辑并带锚点。 */
        private void buildHeaderEdit() {
            TextView edit = Ui.text("编辑", 13f, Ui.BRAND, true);
            edit.setGravity(Gravity.CENTER);
            edit.setMinWidth(Ui.dp(44));
            edit.setMinHeight(Ui.dp(32));
            edit.setContentDescription("编辑笔记");
            Ui.tap(edit, v -> {
                long now = System.currentTimeMillis();
                if (now - lastEditTap < 300) {
                    return;
                }
                lastEditTap = now;
                captureAnchor();
                act.pushUp(new NoteEdit(act, note, this::onReturnFromEdit, anchorIndex, anchorOffsetPx));
            });
            setHeaderRight(edit);
        }

        /** 记录当前视口第一个仍可见的块（bottom > scrollY+8dp）及其块内偏移；滚过全部块则记为末尾。 */
        private void captureAnchor() {
            int scrollY = scroll.getScrollY();
            int threshold = scrollY + Ui.dp(8);
            anchorIndex = blockViews.size();
            anchorOffsetPx = 0;
            anchorBlockCount = blockViews.size();
            for (int i = 0; i < blockViews.size(); i++) {
                View v = blockViews.get(i);
                if (v.getBottom() > threshold) {
                    anchorIndex = i;
                    anchorOffsetPx = Math.max(0, scrollY - v.getTop());
                    break;
                }
            }
        }

        /** 编辑页保存/删除后回调：重建详情再按锚点滚回（删块则落到最近块）；顺带刷新列表（标题改名立即显示）。 */
        private void onReturnFromEdit() {
            reload();
            scroll.post(this::restoreAnchor);
            if (onChanged != null) {
                onChanged.run();  // 保存后刷新「家庭备忘」列表（只 save 走这里，delete 已走 reloadTop）
            }
        }

        private void restoreAnchor() {
            if (blockViews.isEmpty()) {
                scroll.scrollTo(0, 0);
                return;
            }
            int idx = Math.min(anchorIndex, blockViews.size() - 1);
            if (idx < 0) {
                scroll.scrollTo(0, 0);
                return;
            }
            // 锚点块被删（块数变化）时，原块内偏移套到新块会漂（图片块 400px 套到 43px 段落会多走 5 块），
            // 此时只滚到最近块顶部、不套偏移；块数未变才保留 top+offset 的精确回位。
            int offset = (anchorBlockCount == blockViews.size()) ? anchorOffsetPx : 0;
            View v = blockViews.get(idx);
            scroll.scrollTo(0, Math.max(0, v.getTop() + offset));
        }

        private void renderBlocks() {
            com.home.assistant.data.NoteBlocks.parse(note);
            blockViews.clear();
            int idx = 0;
            for (Data.NoteBlock b : note.blocks) {
                float top = idx == 0 ? 0 : 12;
                if ("p".equals(b.type)) {
                    View v = Ui.bodySelectable(RichText.rich(b.text));
                    add(v, top);
                    blockViews.add(v);
                } else if ("todo".equals(b.type)) {
                    View v = todoBlock(b);
                    add(v, top);
                    blockViews.add(v);
                } else if ("table".equals(b.type)) {
                    View v = tableBlock(b);
                    add(v, top);
                    blockViews.add(v);
                } else if ("divider".equals(b.type)) {
                    View line = new View(Ui.ctx());
                    line.setBackgroundColor(Ui.LINE);
                    add(line, top, Ui.dp(1));
                    blockViews.add(line);
                } else if ("image".equals(b.type)) {
                    View v = detailImage(b);
                    add(v, top);
                    blockViews.add(v);
                } else if ("file".equals(b.type)) {
                    View v = detailFile(b);
                    add(v, top);
                    blockViews.add(v);
                } else {
                    continue;  // 未知块跳过渲染
                }
                idx++;
            }
        }

        private View detailImage(final Data.NoteBlock b) {
            LinearLayout wrap = Ui.col();
            if (b.doc == null) {
                return wrap;
            }
            final boolean missing = b.doc.file == null || b.doc.file.isEmpty()
                    || !new java.io.File(act.getFilesDir(), b.doc.file).exists();
            android.widget.ImageView img = new android.widget.ImageView(Ui.ctx());
            java.io.File f = new java.io.File(act.getFilesDir(), b.doc.file == null ? "" : b.doc.file);
            if (f.exists()) {
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bmp != null) {
                    img.setImageBitmap(bmp);
                }
            }
            img.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            img.setAdjustViewBounds(true);
            img.setBackground(Ui.bg(Ui.CHIP, 14));
            img.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(240)));
            if (missing) {
                TextView lost = Ui.text("文件已丢失", 12.5f, Ui.INK3, false);
                lost.setGravity(Gravity.CENTER);
                lost.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(240)));
                wrap.addView(lost);
                // 文件缺失也能进预览（预览页显示「文件已丢失」，仍可删除）
                Ui.tap(lost, v -> act.push(new PreviewPage(act, note, b, this::reload)));
            } else {
                wrap.addView(img);
                Ui.tap(img, v -> act.push(new PreviewPage(act, note, b, this::reload)));
            }
            TextView meta = Ui.text((b.doc.name == null ? "" : b.doc.name) + " · " + Data.sizeText(b.doc.size), 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(6), 0, 0);
            wrap.addView(meta);
            img.setOnLongClickListener(v -> {
                Overlay.confirm(act, "删除这张图片？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                    Data.NoteBlock toRemove = null;
                    for (Data.NoteBlock blk : note.blocks) {
                        if (blk == b) {
                            toRemove = blk;
                            break;
                        }
                    }
                    if (toRemove != null) {
                        note.blocks.remove(toRemove);
                    }
                    if (!Store.fileReferenced(b.doc.file)) {
                        FileBox.delete(act, b.doc);
                    }
                    Data.log(Data.ME.name, "删除笔记图片「" + b.doc.name + "」");
                    note.body = com.home.assistant.data.NoteBlocks.body(note.blocks);
                    note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                    Store.save(act);
                    reload();
                });
                return true;
            });
            return wrap;
        }

        private View detailFile(final Data.NoteBlock b) {
            LinearLayout card = Ui.card(Ui.CARD, 12, 0);
            final boolean missing = b.doc == null || b.doc.file == null || b.doc.file.isEmpty()
                    || !new java.io.File(act.getFilesDir(), b.doc.file).exists();
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(64));
            row.addView(Ui.iconTile(FileBox.isImage(b.doc == null ? "" : b.doc.name) ? "image" : "file", 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            TextView nm = Ui.text(b.doc == null ? "" : b.doc.name, 13f, Ui.INK, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nm);
            TextView m = Ui.text(missing ? "文件已丢失" : Data.sizeText(b.doc.size) + " · " + b.doc.date, 10.5f, missing ? Ui.DANGER : Ui.INK3, false);
            m.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(10);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            card.addView(row);
            Ui.tap(row, v -> act.push(new PreviewPage(act, note, b, this::reload)));
            row.setOnLongClickListener(v -> {
                Overlay.confirm(act, "删除这个文件？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                    note.blocks.remove(b);
                    if (!Store.fileReferenced(b.doc.file)) {
                        FileBox.delete(act, b.doc);
                    }
                    Data.log(Data.ME.name, "删除笔记文件「" + b.doc.name + "」");
                    note.body = com.home.assistant.data.NoteBlocks.body(note.blocks);
                    note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                    Store.save(act);
                    reload();
                });
                return true;
            });
            return card;
        }

        private View todoBlock(final Data.NoteBlock b) {
            LinearLayout card = Ui.card(Ui.CARD, 14, 14);
            if (b.items != null) {
                for (final Data.NoteItem it : b.items) {
                    LinearLayout row = Ui.row();
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
                    final TextView cb = Ui.text(it.done ? "✓" : "", 12f, 0xFFFFFFFF, true);
                    cb.setGravity(Gravity.CENTER);
                    cb.setBackground(Ui.bg(it.done ? Ui.BRAND : 0x00000000, 11));
                    if (!it.done) {
                        cb.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
                    }
                    cb.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
                    row.addView(cb);
                    final TextView t = Ui.text(it.text, 13f, it.done ? Ui.INK3 : Ui.INK, false);
                    if (it.done) {
                        t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.leftMargin = Ui.dp(10);
                    row.addView(t, lp);
                    Ui.tap(row, v -> {
                        it.done = !it.done;
                        note.body = com.home.assistant.data.NoteBlocks.body(note.blocks);
                        note.hasBlocks = true;
                        note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                        Store.save(act);
                        cb.setText(it.done ? "✓" : "");
                        cb.setBackground(Ui.bg(it.done ? Ui.BRAND : 0x00000000, 11));
                        if (!it.done) {
                            cb.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
                        }
                        t.setTextColor(it.done ? Ui.INK3 : Ui.INK);
                        if (it.done) {
                            t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                        } else {
                            t.setPaintFlags(t.getPaintFlags() & ~android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                        }
                    });
                    card.addView(row);
                }
            }
            return card;
        }

        private View tableBlock(final Data.NoteBlock b) {
            int cols = (b.rows == null || b.rows.isEmpty()) ? 1 : b.rows.get(0).size();
            LinearLayout card = Ui.card(Ui.CARD, 0, 0);
            if (b.rows == null) {
                return card;
            }
            if (cols <= 4) {
                LinearLayout table = Ui.col();
                for (int i = 0; i < b.rows.size(); i++) {
                    if (i > 0) {
                        table.addView(hLine());
                    }
                    table.addView(gridRow(b.rows.get(i), i == 0, false));
                }
                card.addView(table);
                return card;
            }
            android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(Ui.ctx());
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout inner = Ui.col();
            inner.setMinimumWidth(Ui.dp(88 * cols));
            for (int i = 0; i < b.rows.size(); i++) {
                if (i > 0) {
                    inner.addView(hLine());
                }
                inner.addView(gridRow(b.rows.get(i), i == 0, true));
            }
            hsv.addView(inner);
            card.addView(hsv);
            return card;
        }

        private View hLine() {
            View h = new View(Ui.ctx());
            h.setBackgroundColor(Ui.LINE);
            h.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(1)));
            return h;
        }

        private View gridRow(List<String> cells, boolean head, boolean wide) {
            LinearLayout row = Ui.row();
            for (int j = 0; j < cells.size(); j++) {
                if (j > 0) {
                    View v = new View(Ui.ctx());
                    v.setBackgroundColor(Ui.LINE);
                    row.addView(v, new LinearLayout.LayoutParams(Ui.dp(1), Ui.dp(36)));
                }
                TextView cell = Ui.text(cells.get(j), head ? 12f : 12.5f, head ? Ui.INK : Ui.INK2, head);
                cell.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                cell.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
                if (head) {
                    cell.setBackgroundColor(Ui.TINT_SAND);
                }
                row.addView(cell, wide
                        ? new LinearLayout.LayoutParams(Ui.dp(88), Ui.dp(36))
                        : new LinearLayout.LayoutParams(0, Ui.dp(36), 1f));
            }
            return row;
        }

        private View attachRow(final Data.Doc d, boolean selected) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.setBackground(Ui.bg(selected ? Ui.TINT_WARM : Ui.CARD, 0));  // 不透明白底，盖住 SwipeRow 红底
            row.addView(Ui.iconTile(FileBox.isImage(d.name) ? "image" : "file", 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            TextView nm = Ui.text(d.name, 13f, Ui.INK, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nm);
            TextView m = Ui.text(Data.sizeText(d.size) + " · " + d.date, 10.5f, Ui.INK3, false);
            m.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(12);
            row.addView(col, lp);
            row.addView(Ui.icon("chev", 14, Ui.INK3));
            if (multiAtt) {
                TextView check = Ui.text(selected ? "✓" : "", 12f, 0xFFFFFFFF, true);
                check.setGravity(Gravity.CENTER);
                if (selected) {
                    check.setBackground(Ui.bg(Ui.BRAND, 11));
                } else {
                    check.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
                }
                check.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
                row.addView(check);
            } else {
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                Ui.tap(row, v -> act.push(new PreviewPage(act, note, d, this::reload)));
                row.setOnLongClickListener(v -> {
                    enterAttMulti(d);
                    return true;
                });
            }
            return row;
        }

        private void enterAttMulti(Data.Doc d) {
            multiAtt = true;
            attSel.clear();
            attSel.add(d);
            reload();
        }

        private void exitAttMulti() {
            multiAtt = false;
            attSel.clear();
            reload();
        }

        private void toggleAttSel(Data.Doc d) {
            if (attSel.contains(d)) {
                attSel.remove(d);
            } else {
                attSel.add(d);
            }
            reload();
            renderAttSelBar();
        }

        @Override
        public boolean onBackPressed() {
            if (multiAtt) {
                exitAttMulti();
                return true;
            }
            return false;
        }

        private void renderAttSelBar() {
            attSelBar.removeAllViews();
            if (!multiAtt) {
                return;
            }
            LinearLayout bar = Ui.row();
            bar.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
            bar.setBackground(Ui.bg(Ui.TINT_WARM, 12));
            bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(48)));
            TextView cancelBtn = Ui.text("取消", 12f, Ui.INK2, true);
            Ui.tap(cancelBtn, v -> exitAttMulti());
            bar.addView(cancelBtn);
            attSelCount = Ui.text("已选 " + attSel.size() + " 项", 12f, Ui.INK, false);
            LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cntLp.leftMargin = Ui.dp(14);
            bar.addView(attSelCount, cntLp);
            bar.addView(Ui.spacer(), new LinearLayout.LayoutParams(0, 1, 1f));
            boolean all = note.attachments.size() > 0 && attSel.containsAll(note.attachments);
            TextView allBtn = Ui.text(all ? "全不选" : "全选", 12f, Ui.BRAND, true);
            Ui.tap(allBtn, v -> {
                if (all) {
                    attSel.clear();
                } else {
                    attSel.addAll(note.attachments);
                }
                reload();
                renderAttSelBar();
            });
            bar.addView(allBtn);
            TextView delBtn = Ui.text("删除", 12f, attSel.isEmpty() ? Ui.INK3 : Ui.DANGER, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Ui.dp(16);
            Ui.tap(delBtn, v -> {
                if (attSel.isEmpty()) {
                    return;
                }
                Overlay.confirm(act, "删除选中的 " + attSel.size() + " 份附件？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                    int cnt = attSel.size();
                    for (Data.Doc d : attSel) {
                        note.attachments.remove(d);
                        if (!Store.fileReferenced(d.file)) {
                            FileBox.delete(act, d);
                        }
                    }
                    Data.log(Data.ME.name, "删除 " + cnt + " 份笔记附件");
                    note.updatedAtMs = Data.nextUpdatedAt(note.updatedAtMs);
                    Store.save(act);
                    exitAttMulti();
                    Overlay.toast(act, "已删除 " + cnt + " 项");
                });
            });
            bar.addView(delBtn, dlp);
            attSelBar.addView(bar);
        }

        private void pickAttachments() {
            Overlay.sheet(act, "添加附件 · 单份不超过 20 MB",
                    new String[]{"从文件选择", "从相册选择"},
                    new String[]{"file", "image"},
                    index -> {
                        Intent i;
                        if (index == 0) {
                            i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        } else if (Build.VERSION.SDK_INT >= 33) {
                            i = new Intent(MediaStore.ACTION_PICK_IMAGES)
                                    .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, MediaStore.getPickImagesMaxLimit());
                        } else {
                            i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        }
                        act.startActivityForResult(i, REQ_NOTE_ATTACH);
                    });
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_NOTE_ATTACH || resultCode != Activity.RESULT_OK || data == null) {
                return false;
            }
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
            if (uris.isEmpty()) {
                return true;
            }
            importAttachments(uris);
            return true;
        }

        private void importAttachments(List<Uri> uris) {
            final boolean multi = uris.size() >= 2;
            new Thread(() -> {
                int done = 0, tooBig = 0, truncated = 0;
                long total = 0;
                List<Data.Doc> added = new ArrayList<>();
                for (Uri u : uris) {
                    long sz = sizeOf(u);
                    if (sz > 20L * 1024 * 1024) {
                        tooBig++;
                        continue;
                    }
                    if (sz > 0 && total + sz > 200L * 1024 * 1024) {
                        truncated++;
                        continue;
                    }
                    try {
                        Data.Doc d = FileBox.add(act, u, false);
                        note.attachments.add(d);
                        added.add(d);
                        total += d.size;
                        done++;
                    } catch (Exception e) {
                        tooBig++;
                    }
                }
                if (multi && done >= 1) {
                    int skipped = tooBig + truncated;
                    Data.log(Data.ME.name, "批量上传 " + done + " 份 · 笔记附件" + (skipped > 0 ? "（" + skipped + " 份跳过）" : ""));
                } else if (done == 1 && !added.isEmpty()) {
                    Data.log(Data.ME.name, "上传「" + added.get(0).name + "」");
                }
                boolean saved = done > 0 && Store.save(act);
                final String msg;
                if (done > 0 && !saved) {
                    for (Data.Doc d : added) {
                        note.attachments.remove(d);
                        FileBox.delete(act, d);
                    }
                    msg = "保存失败，这次上传没有存下，请检查存储空间";
                } else if (done == 0) {
                    msg = "没有文件存入：都超过 20 MB";
                } else if (truncated > 0) {
                    msg = "已存入 " + done + " 份，因超出单次 200 MB 上限跳过 " + truncated + " 份";
                } else if (tooBig > 0) {
                    msg = "已存入 " + done + " 份，" + tooBig + " 份超过 20 MB 未上传";
                } else {
                    msg = "已存入 " + done + " 份";
                }
                act.runOnUiThread(() -> {
                    reload();
                    Overlay.toast(act, msg);
                });
            }).start();
        }

        private long sizeOf(Uri u) {
            try (android.database.Cursor c = act.getContentResolver().query(u, null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    int i = c.getColumnIndex(android.provider.OpenableColumns.SIZE);
                    if (i >= 0 && !c.isNull(i)) {
                        return c.getLong(i);
                    }
                }
            } catch (Exception ignore) {
            }
            return -1;
        }
    }

    public static class NoteEdit extends Page {
        private static final int REQ_ATTACH = 4201;
        private final Data.Note editing;
        private final Runnable after;
        private final List<Data.Doc> attachments = new ArrayList<>();
        private final List<Data.NoteBlock> blocks = new ArrayList<>();
        private LinearLayout blockList;
        private TextView attachLabel;
        private int focusedBlock = -1;
        private EditText focusedParagraph;
        /** 待插入的块类型（null=无，image/file），onResult 里据此插块。 */
        private String pendingInsert = null;
        /** 长按段落空白插图时的目标位置（>=0 时覆盖 focusedBlock 的默认位置）。 */
        /** 编辑态删除的附件/块文件路径：延迟到保存才删（取消编辑不删）。 */
        private final java.util.Set<String> pendingDeleteFiles = new java.util.HashSet<>();
        private android.widget.PopupWindow imageBubble;
        private int lastRootHeight = 0;
        private View kbdRoot;
        private android.view.ViewTreeObserver.OnGlobalLayoutListener kbdListener;
        private boolean initialized = false;
        private final java.util.List<TextView> styleBtns = new java.util.ArrayList<>();
        /** 从详情进入时的锚点块索引（blocks 下标）与块内偏移（px）；<0 表示无锚点（新建笔记）。 */
        private final int anchorIndex;
        private final int anchorOffsetPx;
        /** 标题输入框（正文上方，24sp 加粗单行）。 */
        private EditText titleField;

        public NoteEdit(HomeActivity a, Data.Note editing, Runnable after) {
            this(a, editing, after, -1, 0);
        }

        public NoteEdit(HomeActivity a, Data.Note editing, Runnable after, int anchorIndex, int anchorOffsetPx) {
            super(a, editing == null ? "新笔记" : "编辑笔记", "保存", null);
            this.editing = editing;
            this.after = after;
            this.anchorIndex = anchorIndex;
            this.anchorOffsetPx = anchorOffsetPx;
            this.noTransition = true;  // 进入/退出编辑页不加滑动过渡（用户要求直切）
        }

        @Override
        protected void build() {
            setRightAction(this::save);
            if (!initialized) {
                initialized = true;
                if (editing != null) {
                    attachments.addAll(editing.attachments);
                    com.home.assistant.data.NoteBlocks.parse(editing);
                    for (Data.NoteBlock b : editing.blocks) {
                        blocks.add(copyBlock(b));
                    }
                } else {
                    blocks.add(new Data.NoteBlock("p"));
                }
            }

            buildTitleField();
            blockList = Ui.col();
            add(blockList, 6);
            renderBlocks();

            // 旧附件区（编辑老笔记时显示；保存时转成正文块）
            if (!attachments.isEmpty()) {
                add(Ui.section("旧附件 · " + attachments.size() + " 份", null), 16);
                LinearLayout card = Ui.card();
                for (int i = 0; i < attachments.size(); i++) {
                    card.addView(oldAttachRow(i));
                    if (i < attachments.size() - 1) {
                        card.addView(Ui.divider());
                    }
                }
                add(card);
            }

            if (editing != null) {
                TextView del = Ui.ghost("删除这条笔记");
                del.setTextColor(Ui.DANGER);
                del.setGravity(Gravity.CENTER);
                Ui.tap(del, v -> {
                    Overlay.confirm(act, "删除「" + Data.noteTitle(editing) + "」？", "附件会一起删除，删了就找不回来。", "删除", true, () -> {
                        List<Data.Doc> files = Store.noteFiles(editing);
                        Data.NOTES.remove(editing);
                        SyncTombstones.mark(act, SyncTombstones.CAT_NOTES, SyncTombstones.noteClientId(editing), editing.cloudId);
                        for (Data.Doc d : files) {
                            if (!Store.fileReferenced(d.file)) {
                                FileBox.delete(act, d);
                            }
                        }
                        Data.log(Data.ME.name, "删除笔记「" + Data.noteTitle(editing) + "」");
                        Store.save(act);
                        // 删完直接回笔记列表：先出编辑页、再出详情页（栈空 pop 只刷 tab，不刷 push 出来的列表页，
                        // 故再显式 reloadTop 刷新「家庭备忘」列表），避免删后残留详情/列表仍显示已删笔记
                        act.pop();
                        act.pop();
                        act.reloadTop();
                        Overlay.toast(act, "笔记已删除");
                    });
                });
                add(del, 18);
            }

            // 底部固定工具栏（随键盘上浮）
            setBottomBar(toolbar());

            // 检测键盘收起（按返回键系统输入法先消费、焦点不变），键盘从有到无时收起插图气泡
            if (kbdRoot != null && kbdListener != null) {
                kbdRoot.getViewTreeObserver().removeOnGlobalLayoutListener(kbdListener);
            }
            kbdRoot = act.getWindow().getDecorView().getRootView();
            lastRootHeight = 0;
            kbdListener = () -> {
                if (kbdRoot == null || !isAttachedToWindow()) {
                    return;
                }
                android.graphics.Rect r = new android.graphics.Rect();
                kbdRoot.getWindowVisibleDisplayFrame(r);
                int h = r.height();
                if (lastRootHeight != 0 && h > lastRootHeight) {
                    dismissImageBubble();
                }
                lastRootHeight = h;
            };
            kbdRoot.getViewTreeObserver().addOnGlobalLayoutListener(kbdListener);

            // 从详情带锚点进入：滚到锚点块附近（不抢焦点/不弹键盘，用户先定位再点），保证锚点块不被遮挡
            // 否则（新建/无锚点）：聚焦标题输入（不是首块正文），别让打字写进下层搜索框
            blockList.post(() -> {
                if (anchorIndex >= 0) {
                    scrollToAnchor();
                    return;
                }
                if (titleField != null) {
                    titleField.requestFocus();
                    titleField.post(() -> {
                        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                        if (imm != null) {
                            imm.showSoftInput(titleField, 0);
                        }
                    });
                    return;
                }
                EditText first = findFirstEdit(blockList);
                if (first != null) {
                    first.requestFocus();
                    first.post(() -> {
                        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                        if (imm != null) {
                            imm.showSoftInput(first, 0);
                        }
                    });
                }
            });
        }

        /** 正文上方的标题输入：24sp 加粗单行、hint「标题（留空自动取第一行）」、≤40 code point、下方 1dp 分隔线。 */
        private void buildTitleField() {
            // 保留已输入文本（reload 时不丢用户正在敲的标题）
            String cur = titleField != null ? titleField.getText().toString()
                    : (editing == null || editing.title == null ? "" : editing.title);
            titleField = new EditText(Ui.ctx());
            titleField.setText(cur);
            titleField.setHint("标题（留空自动取第一行）");
            titleField.setHintTextColor(Ui.INK3);
            titleField.setTextColor(Ui.INK);
            titleField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f);
            titleField.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            titleField.setSingleLine(true);
            titleField.setBackground(null);
            titleField.setPadding(0, 0, 0, Ui.dp(10));
            titleField.setFilters(new android.text.InputFilter[]{cpLimit(40)});
            add(titleField, 0);
            View div = new View(Ui.ctx());
            div.setBackgroundColor(Ui.LINE);
            add(div, 0, Ui.dp(1));
        }

        /** 按 Unicode code point 限长（emoji 不截半）。 */
        private static android.text.InputFilter cpLimit(final int maxCp) {
            return (source, start, end, dest, dstart, dend) -> {
                String d = dest.toString();
                String s = source.toString();
                int keep = d.codePointCount(0, dstart) + d.codePointCount(dend, d.length());
                int room = maxCp - keep;
                if (room <= 0) {
                    return "";
                }
                if (s.codePointCount(start, end) <= room) {
                    return null;  // 全部放行
                }
                int cut = start + s.offsetByCodePoints(start, room);
                return s.subSequence(start, cut);
            };
        }

        /** 滚到锚点块顶部（再减去块内偏移），锚点越界落到最近块。 */
        private void scrollToAnchor() {
            if (blockList.getChildCount() == 0) {
                return;
            }
            int idx = Math.min(anchorIndex, blockList.getChildCount() - 1);
            if (idx < 0) {
                return;
            }
            View v = blockList.getChildAt(idx);
            scroll.scrollTo(0, Math.max(0, blockList.getTop() + v.getTop() + anchorOffsetPx));
        }

        private View oldAttachRow(final int ai) {
            final Data.Doc d = attachments.get(ai);
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(10), 0, Ui.dp(10));
            row.setMinimumHeight(Ui.dp(56));
            row.addView(Ui.iconTile(FileBox.isImage(d.name) ? "image" : "file", 30, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            TextView nm = Ui.text(d.name, 13f, Ui.INK, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nm);
            TextView m = Ui.text(Data.sizeText(d.size) + " · " + d.date, 10.5f, Ui.INK3, false);
            m.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(10);
            row.addView(col, lp);
            TextView x = Ui.text("×", 16f, Ui.INK3, true);
            x.setGravity(Gravity.CENTER);
            x.setPadding(Ui.dp(8), 0, 0, 0);
            Ui.tap(x, v -> {
                Overlay.confirm(act, "删除附件「" + d.name + "」？", "原文件会一起删掉。", "删除", true, () -> {
                    attachments.remove(d);
                    pendingDeleteFiles.add(d.file);  // 延迟到保存才删
                    reload();
                });
            });
            row.addView(x);
            return row;
        }

        private Data.NoteBlock copyBlock(Data.NoteBlock b) {
            Data.NoteBlock c = new Data.NoteBlock(b.type);
            c.text = b.text;
            c.raw = b.raw;
            c.doc = b.doc;
            if (b.items != null) {
                c.items = new java.util.ArrayList<>();
                for (Data.NoteItem it : b.items) {
                    c.items.add(new Data.NoteItem(it.text, it.done));
                }
            }
            if (b.rows != null) {
                c.rows = new java.util.ArrayList<>();
                for (java.util.List<String> r : b.rows) {
                    c.rows.add(new java.util.ArrayList<>(r));
                }
            }
            return c;
        }

        private void renderBlocks() {
            blockList.removeAllViews();
            for (int i = 0; i < blocks.size(); i++) {
                blockList.addView(blockEditor(i), blockLp(i));
            }
        }

        private LinearLayout.LayoutParams blockLp(int idx) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (idx > 0) {
                lp.topMargin = Ui.dp(12);
            }
            return lp;
        }

        private View blockEditor(final int idx) {
            Data.NoteBlock b = blocks.get(idx);
            if ("p".equals(b.type)) {
                return paragraphEditor(idx);
            }
            View v;
            if ("todo".equals(b.type)) {
                v = todoEditor(idx);
            } else if ("table".equals(b.type)) {
                v = tableEditor(idx);
            } else if ("divider".equals(b.type)) {
                v = dividerEditor(idx);
            } else if ("image".equals(b.type)) {
                v = imageEditor(idx);
            } else if ("file".equals(b.type)) {
                v = fileEditor(idx);
            } else {
                v = new View(Ui.ctx());
            }
            // 修上一轮 P2：待办/表格输入框获得焦点时也更新 focusedBlock，插块落当前块之后
            setBlockFocus(v, idx);
            return v;
        }

        private void setBlockFocus(View v, final int idx) {
            if (v instanceof EditText) {
                v.setOnFocusChangeListener((x, has) -> {
                    if (has) {
                        focusedBlock = idx;
                    }
                });
            } else if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    setBlockFocus(g.getChildAt(i), idx);
                }
            }
        }

        private View imageEditor(final int idx) {
            final Data.NoteBlock b = blocks.get(idx);
            LinearLayout card = Ui.card(Ui.CARD, 10, 10);
            if (b.doc == null) {
                return card;
            }
            LinearLayout top = Ui.row();
            android.widget.ImageView img = new android.widget.ImageView(Ui.ctx());
            if (b.doc.file != null && !b.doc.file.isEmpty()) {
                java.io.File f = new java.io.File(act.getFilesDir(), b.doc.file);
                if (f.exists()) {
                    android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bmp != null) {
                        img.setImageBitmap(bmp);
                    }
                }
            }
            img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            img.setBackground(Ui.bg(Ui.CHIP, 10));
            img.setAdjustViewBounds(true);
            top.addView(img, new LinearLayout.LayoutParams(0, Ui.dp(180), 1f));
            TextView x = Ui.text("×", 16f, Ui.INK3, true);
            x.setGravity(Gravity.CENTER);
            x.setPadding(Ui.dp(8), 0, 0, 0);
            Ui.tap(x, v -> {
                Overlay.confirm(act, "删除这张图片？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                    if (b.doc != null) {
                        pendingDeleteFiles.add(b.doc.file);  // 延迟到保存才删
                    }
                    blocks.remove(idx);
                    renderBlocks();
                });
            });
            top.addView(x);
            card.addView(top);
            TextView meta = Ui.text(b.doc.name + " · " + Data.sizeText(b.doc.size), 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(6), 0, 0);
            card.addView(meta);
            Ui.tap(img, v -> act.push(new ArchivePages.DocDetail(act, b.doc, null, this::reload)));
            return card;
        }

        private View fileEditor(final int idx) {
            final Data.NoteBlock b = blocks.get(idx);
            LinearLayout card = Ui.card(Ui.CARD, 12, 0);
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(64));
            row.addView(Ui.iconTile(FileBox.isImage(b.doc == null ? "" : b.doc.name) ? "image" : "file", 34, Ui.TINT_SAND, Ui.INK2));
            LinearLayout col = Ui.col();
            TextView nm = Ui.text(b.doc == null ? "" : b.doc.name, 13f, Ui.INK, true);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(nm);
            TextView m = Ui.text((b.doc == null ? "" : Data.sizeText(b.doc.size) + " · " + b.doc.date), 10.5f, Ui.INK3, false);
            m.setPadding(0, Ui.dp(4), 0, 0);
            col.addView(m);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Ui.dp(10);
            row.addView(col, lp);
            TextView x = Ui.text("×", 16f, Ui.INK3, true);
            x.setGravity(Gravity.CENTER);
            x.setPadding(Ui.dp(8), 0, 0, 0);
            Ui.tap(x, v -> {
                Overlay.confirm(act, "删除这个文件？", "原文件会一起删掉，删了就找不回来。", "删除", true, () -> {
                    if (b.doc != null) {
                        pendingDeleteFiles.add(b.doc.file);  // 延迟到保存才删
                    }
                    blocks.remove(idx);
                    renderBlocks();
                });
            });
            row.addView(x);
            card.addView(row);
            Ui.tap(row, v -> act.push(new ArchivePages.DocDetail(act, b.doc, null, this::reload)));
            return card;
        }

        private View paragraphEditor(final int idx) {
            final Data.NoteBlock blk = blocks.get(idx);
            final EditText e = new EditText(Ui.ctx());
            e.setText(RichText.rich(blk.text));
            e.setHint("记点什么…");
            e.setHintTextColor(Ui.INK3);
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            e.setBackground(null);
            e.setLineSpacing(Ui.dp(7), 1f);
            e.setGravity(Gravity.TOP | Gravity.START);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(2);
            e.setPadding(0, Ui.dp(6), 0, 0);
            e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(com.home.assistant.data.NoteBlocks.MAX_P)});
            e.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                    blk.text = RichText.markup(e.getText());
                }
                @Override public void afterTextChanged(Editable s) {}
            });
            e.setOnFocusChangeListener((v, has) -> {
                if (has) {
                    focusedBlock = idx;
                    focusedParagraph = e;
                    refreshTools();
                } else {
                    dismissImageBubble();  // 失焦（含收键盘）时收起气泡
                }
            });
            // 长按完全交还系统（选字/复制/粘贴/全选）：这里不再挂 setOnLongClickListener，
            // 否则会吞掉长按事件、系统 OCR/剪贴板菜单出不来（用户反馈「不能长按粘贴」）。
            // 插图入口保留在底部工具栏的「图片」按钮（toolbar()），长按插图属冗余入口，已移除。
            return e;
        }

        private View todoEditor(final int idx) {
            final Data.NoteBlock b = blocks.get(idx);
            if (b.items == null) {
                b.items = new java.util.ArrayList<>();
            }
            LinearLayout card = Ui.card(Ui.CARD, 12, 12);
            LinearLayout items = Ui.col();
            card.addView(items);
            for (int k = 0; k < b.items.size(); k++) {
                items.addView(todoItemRow(b, k));
            }
            LinearLayout bottom = Ui.row();
            TextView add = Ui.text("＋ 添加一项", 12f, Ui.BRAND, true);
            Ui.tap(add, v -> {
                b.items.add(new Data.NoteItem("", false));
                renderBlocks();
            });
            bottom.addView(add);
            TextView del = Ui.text("删除清单", 12f, Ui.DANGER, true);
            del.setPadding(Ui.dp(16), 0, 0, 0);
            Ui.tap(del, v -> {
                boolean has = false;
                for (Data.NoteItem it : b.items) {
                    if (it.text != null && !it.text.trim().isEmpty()) {
                        has = true;
                    }
                }
                if (has) {
                    Overlay.confirm(act, "删除这条清单？", "清单里的内容会一起删除。", "删除", true, () -> {
                        blocks.remove(idx);
                        renderBlocks();
                    });
                } else {
                    blocks.remove(idx);
                    renderBlocks();
                }
            });
            bottom.addView(del);
            card.addView(bottom);
            return card;
        }

        private View todoItemRow(final Data.NoteBlock b, final int k) {
            LinearLayout row = Ui.row();
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(4), 0, Ui.dp(4));
            final Data.NoteItem it = b.items.get(k);
            final TextView cb = Ui.text(it.done ? "✓" : "", 12f, 0xFFFFFFFF, true);
            cb.setGravity(Gravity.CENTER);
            cb.setBackground(Ui.bg(it.done ? Ui.BRAND : 0x00000000, 11));
            if (!it.done) {
                cb.setBackground(Ui.strokeBg(0x00000000, 11, Ui.LINE, 1.5f));
            }
            cb.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(22), Ui.dp(22)));
            Ui.tap(cb, v -> {
                it.done = !it.done;
                renderBlocks();
            });
            row.addView(cb);
            EditText e = new EditText(Ui.ctx());
            e.setText(it.text);
            e.setHint("待办事项");
            e.setHintTextColor(Ui.INK3);
            e.setTextColor(Ui.INK);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            e.setBackground(null);
            e.setSingleLine(true);
            e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(com.home.assistant.data.NoteBlocks.MAX_ITEM)});
            e.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                    it.text = s.toString();
                }
                @Override public void afterTextChanged(Editable s) {}
            });
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            elp.leftMargin = Ui.dp(8);
            row.addView(e, elp);
            TextView x = Ui.text("×", 16f, Ui.INK3, true);
            x.setGravity(Gravity.CENTER);
            x.setPadding(Ui.dp(6), 0, 0, 0);
            Ui.tap(x, v -> {
                b.items.remove(k);
                if (b.items.isEmpty()) {
                    b.items.add(new Data.NoteItem("", false));
                }
                renderBlocks();
            });
            row.addView(x);
            return row;
        }

        private View tableEditor(final int idx) {
            final Data.NoteBlock b = blocks.get(idx);
            if (b.rows == null || b.rows.isEmpty()) {
                b.rows = new java.util.ArrayList<>();
                b.rows.add(new java.util.ArrayList<>(java.util.Arrays.asList("", "")));
                b.rows.add(new java.util.ArrayList<>(java.util.Arrays.asList("", "")));
            }
            LinearLayout card = Ui.card(Ui.CARD, 8, 8);
            int colCount = b.rows.get(0).size();
            boolean wide = colCount > 4;
            LinearLayout grid = Ui.col();
            for (int i = 0; i < b.rows.size(); i++) {
                grid.addView(tableRow(b, i, wide));
            }
            if (wide) {
                android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(Ui.ctx());
                hsv.setHorizontalScrollBarEnabled(false);
                LinearLayout inner = Ui.col();
                inner.setMinimumWidth(Ui.dp(88 * colCount));
                inner.addView(grid);
                hsv.addView(inner);
                card.addView(hsv);
            } else {
                card.addView(grid);
            }
            LinearLayout bottom = Ui.row();
            TextView addRow = Ui.text("＋ 行", 12f, Ui.BRAND, true);
            Ui.tap(addRow, v -> {
                int cols = b.rows.get(0).size();
                if (b.rows.size() >= com.home.assistant.data.NoteBlocks.MAX_ROWS) {
                    Overlay.toast(act, "最多 20 行");
                    return;
                }
                java.util.List<String> row = new java.util.ArrayList<>();
                for (int j = 0; j < cols; j++) {
                    row.add("");
                }
                b.rows.add(row);
                renderBlocks();
            });
            bottom.addView(addRow);
            TextView addCol = Ui.text("＋ 列", 12f, Ui.BRAND, true);
            addCol.setPadding(Ui.dp(16), 0, 0, 0);
            Ui.tap(addCol, v -> {
                int cols = b.rows.get(0).size();
                if (cols >= com.home.assistant.data.NoteBlocks.MAX_COLS) {
                    Overlay.toast(act, "最多 6 列");
                    return;
                }
                for (java.util.List<String> row : b.rows) {
                    row.add("");
                }
                renderBlocks();
            });
            bottom.addView(addCol);
            TextView del = Ui.text("删除表格", 12f, Ui.DANGER, true);
            del.setPadding(Ui.dp(16), 0, 0, 0);
            Ui.tap(del, v -> {
                boolean has = false;
                for (java.util.List<String> row : b.rows) {
                    for (String c : row) {
                        if (c != null && !c.trim().isEmpty()) {
                            has = true;
                        }
                    }
                }
                if (has) {
                    Overlay.confirm(act, "删除这个表格？", "表格里的内容会一起删除。", "删除", true, () -> {
                        blocks.remove(idx);
                        renderBlocks();
                    });
                } else {
                    blocks.remove(idx);
                    renderBlocks();
                }
            });
            bottom.addView(del);
            card.addView(bottom);
            return card;
        }

        private View tableRow(final Data.NoteBlock b, final int ri, final boolean wide) {
            LinearLayout row = Ui.row();
            final java.util.List<String> cells = b.rows.get(ri);
            for (int ci = 0; ci < cells.size(); ci++) {
                final int col = ci;
                EditText e = new EditText(Ui.ctx());
                e.setText(cells.get(ci));
                e.setTextColor(ri == 0 ? Ui.INK : Ui.INK2);
                e.setTextSize(TypedValue.COMPLEX_UNIT_SP, ri == 0 ? 12f : 12.5f);
                e.setTypeface(ri == 0 ? Typeface.create("sans-serif", Typeface.BOLD) : Typeface.DEFAULT);
                e.setBackground(null);
                e.setSingleLine(true);
                e.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                e.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
                if (ri == 0) {
                    e.setBackgroundColor(Ui.TINT_SAND);
                }
                e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(com.home.assistant.data.NoteBlocks.MAX_CELL)});
                e.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                    @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                        cells.set(col, s.toString());
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                row.addView(e, wide
                        ? new LinearLayout.LayoutParams(Ui.dp(88), Ui.dp(40))
                        : new LinearLayout.LayoutParams(0, Ui.dp(40), 1f));
            }
            return row;
        }

        private View dividerEditor(final int idx) {
            LinearLayout wrap = Ui.row();
            wrap.setGravity(Gravity.CENTER_VERTICAL);
            View line = new View(Ui.ctx());
            line.setBackgroundColor(Ui.LINE);
            wrap.addView(line, new LinearLayout.LayoutParams(0, Ui.dp(1), 1f));
            TextView x = Ui.text("×", 16f, Ui.INK3, true);
            x.setGravity(Gravity.CENTER);
            x.setPadding(Ui.dp(8), 0, 0, 0);
            Ui.tap(x, v -> {
                blocks.remove(idx);
                renderBlocks();
            });
            wrap.addView(x);
            return wrap;
        }

        private View toolbar() {
            LinearLayout bar = Ui.col();
            bar.setBackground(Ui.bg(Ui.CARD, 12));
            bar.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));

            LinearLayout row1 = Ui.row();
            String[] labels = {"B", "I", "•", "H"};
            String[] descs = {"加粗", "斜体", "列表", "标题"};
            boolean[] bolds = {true, false, true, true};
            boolean[] italics = {false, true, false, false};
            styleBtns.clear();  // 页面重建时防重复累积（refreshTools 按此列表长度遍历会越界）
            for (int i = 0; i < labels.length; i++) {
                final int kind = i;
                TextView b = toolBtn(labels[i], bolds[i], italics[i]);
                b.setContentDescription(descs[i]);
                if (i < 3) {
                    styleBtns.add(b);
                }
                Ui.tap(b, v -> {
                    if (kind == 2) {
                        toggleList();
                    } else {
                        toggleSpan(kind);
                    }
                    refreshTools();
                });
                row1.addView(b, toolLp(0));
            }
            View gap = new View(Ui.ctx());
            gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
            row1.addView(gap);
            final String[] acts = {"图片", "文件"};
            final String[] icons = {"image", "file"};
            for (int i = 0; i < acts.length; i++) {
                final int pick = i;
                LinearLayout a = Ui.row();
                a.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(8));
                a.setBackground(Ui.bg(Ui.CHIP, 8));
                a.addView(Ui.icon(icons[i], 14, Ui.INK2));
                TextView t = Ui.text(acts[i], 11.5f, Ui.INK2, true);
                t.setPadding(Ui.dp(5), 0, 0, 0);
                a.addView(t);
                Ui.tap(a, v -> {
                    pick(pick == 0);
                });
                row1.addView(a, actionLp(8));
            }
            bar.addView(row1);

            LinearLayout row2 = Ui.row();
            row2.setPadding(0, Ui.dp(8), 0, 0);
            addInsertBtn(row2, "段落", () -> insertBlock("p"));
            addInsertBtn(row2, "☑ 待办", () -> insertBlock("todo"));
            addInsertBtn(row2, "▦ 表格", () -> insertBlock("table"));
            addInsertBtn(row2, "— 分割线", () -> insertBlock("divider"));
            bar.addView(row2);
            return bar;
        }

        private void addInsertBtn(LinearLayout row, String label, Runnable r) {
            TextView b = Ui.text(label, 12f, Ui.INK2, true);
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.bg(Ui.CHIP, 8));
            b.setPadding(Ui.dp(12), Ui.dp(7), Ui.dp(12), Ui.dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(30));
            lp.leftMargin = Ui.dp(8);
            Ui.tap(b, v -> r.run());
            row.addView(b, lp);
        }

        private void insertBlock(String type) {
            if (blocks.size() >= com.home.assistant.data.NoteBlocks.MAX_BLOCKS) {
                Overlay.toast(act, "最多 100 个内容块");
                return;
            }
            Data.NoteBlock b = new Data.NoteBlock(type);
            if ("p".equals(type)) {
                b.text = "";
            } else if ("todo".equals(type)) {
                b.items = new java.util.ArrayList<>();
                b.items.add(new Data.NoteItem("", false));
            } else if ("table".equals(type)) {
                b.rows = new java.util.ArrayList<>();
                b.rows.add(new java.util.ArrayList<>(java.util.Arrays.asList("", "")));
                b.rows.add(new java.util.ArrayList<>(java.util.Arrays.asList("", "")));
            }
            int at = focusedBlock >= 0 ? focusedBlock + 1 : blocks.size();
            if (at > blocks.size()) {
                at = blocks.size();
            }
            blocks.add(at, b);
            renderBlocks();
            // 聚焦新块第一个输入框，避免焦点落回下层搜索框
            final int focusAt = at;
            blockList.post(() -> {
                View blockView = blockList.getChildAt(focusAt);
                if (blockView != null) {
                    EditText first = findFirstEdit(blockView);
                    if (first != null) {
                        first.requestFocus();
                        first.post(() -> {
                            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager) act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                            if (imm != null) {
                                imm.showSoftInput(first, 0);
                            }
                        });
                    }
                }
            });
        }

        private EditText findFirstEdit(View v) {
            if (v instanceof EditText) {
                return (EditText) v;
            }
            if (v instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    EditText e = findFirstEdit(g.getChildAt(i));
                    if (e != null) {
                        return e;
                    }
                }
            }
            return null;
        }

        private void dismissImageBubble() {
            if (imageBubble != null) {
                imageBubble.dismiss();
                imageBubble = null;
            }
        }

        @Override
        public boolean onBackPressed() {
            if (imageBubble != null) {
                dismissImageBubble();
                return true;
            }
            return false;
        }

        @Override
        protected void onDetachedFromWindow() {
            dismissImageBubble();
            if (kbdRoot != null && kbdListener != null) {
                kbdRoot.getViewTreeObserver().removeOnGlobalLayoutListener(kbdListener);
            }
            kbdRoot = null;
            kbdListener = null;
            super.onDetachedFromWindow();
        }

        private void pick(boolean image) {
            pendingInsert = image ? "image" : "file";
            Intent i;
            if (image && Build.VERSION.SDK_INT >= 33) {
                i = new Intent(MediaStore.ACTION_PICK_IMAGES);
            } else {
                i = new Intent(image ? Intent.ACTION_GET_CONTENT : Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(image ? "image/*" : "*/*");
            }
            act.startActivityForResult(i, REQ_ATTACH);
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_ATTACH || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                pendingInsert = null;
                    return false;
            }
            try {
                Data.Doc d = FileBox.add(act, data.getData(), false);
                boolean over20 = d.size > 20L * 1024 * 1024;
                if (over20) {
                    FileBox.delete(act, d);
                    Overlay.toast(act, (pendingInsert == null || "image".equals(pendingInsert) ? "图片超过 20 MB，未插入" : "文件超过 20 MB，未插入"));
                } else if (blocks.size() >= com.home.assistant.data.NoteBlocks.MAX_BLOCKS) {
                    FileBox.delete(act, d);
                    Overlay.toast(act, "最多 100 个内容块");
                } else {
                    long total = d.size;
                    for (Data.Doc dd : attachments) {
                        total += dd.size;
                    }
                    for (Data.NoteBlock bb : blocks) {
                        if (bb.doc != null) {
                            total += bb.doc.size;
                        }
                    }
                    if (total > 200L * 1024 * 1024) {
                        FileBox.delete(act, d);
                        Overlay.toast(act, "这个笔记的文件总量超过 200 MB，未插入");
                    } else {
                        Data.NoteBlock b = new Data.NoteBlock(pendingInsert == null ? "file" : pendingInsert);
                        b.doc = d;
                        int at = focusedBlock >= 0 ? focusedBlock + 1 : blocks.size();  // 插图落位：焦点块之后
                        if (at > blocks.size()) {
                            at = blocks.size();
                        }
                        blocks.add(at, b);
                        renderBlocks();
                    }
                }
            } catch (Exception e) {
                Overlay.toast(act, "添加失败：" + e.getMessage());
            }
            pendingInsert = null;
            return true;
        }

        private TextView toolBtn(String label, boolean bold, boolean italic) {
            TextView b = Ui.text(label, 13.5f, Ui.INK2, bold);
            if (italic) {
                b.setTypeface(Typeface.create("sans-serif", Typeface.ITALIC));
            }
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.bg(Ui.CHIP, 8));
            return b;
        }

        private LinearLayout.LayoutParams toolLp(int leftMargin) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(38), Ui.dp(34));
            lp.leftMargin = Ui.dp(leftMargin);
            return lp;
        }

        private LinearLayout.LayoutParams actionLp(int leftMargin) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(34));
            lp.leftMargin = Ui.dp(leftMargin);
            return lp;
        }

        private EditText currentParagraph() {
            return focusedParagraph;
        }

        private void toggleSpan(int kind) {
            EditText editor = currentParagraph();
            if (editor == null) {
                Overlay.toast(act, "先选中要设置的文字");
                return;
            }
            int s = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
            int e = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
            if (s == e) {
                Overlay.toast(act, "先选中要设置的文字");
                return;
            }
            Spannable str = editor.getText();
            Object want = kind == 2 ? new RelativeSizeSpan(1.3f) : new StyleSpan(kind == 0 ? Typeface.BOLD : Typeface.ITALIC);
            Object[] same = kind == 2
                    ? str.getSpans(s, e, RelativeSizeSpan.class)
                    : hitSameStyle(str, s, e, kind == 0 ? Typeface.BOLD : Typeface.ITALIC);
            for (Object o : same) {
                str.removeSpan(o);
            }
            if (same.length == 0) {
                str.setSpan(want, s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            syncFocusedParagraph();
        }

        private void syncFocusedParagraph() {
            if (focusedParagraph != null && focusedBlock >= 0 && focusedBlock < blocks.size()) {
                Data.NoteBlock b = blocks.get(focusedBlock);
                if ("p".equals(b.type)) {
                    b.text = RichText.markup(focusedParagraph.getText());
                }
            }
        }

        private Object[] hitSameStyle(Spannable str, int s, int e, int style) {
            java.util.List<Object> out = new java.util.ArrayList<>();
            for (StyleSpan sp : str.getSpans(s, e, StyleSpan.class)) {
                if (sp.getStyle() == style) {
                    out.add(sp);
                }
            }
            return out.toArray();
        }

        private void toggleList() {
            EditText editor = currentParagraph();
            if (editor == null) {
                return;
            }
            Editable t = editor.getText();
            int start = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
            String all = t.toString();
            int ls = start == 0 ? 0 : all.lastIndexOf('\n', start - 1) + 1;
            if (all.startsWith("· ", ls)) {
                t.delete(ls, ls + 2);
            } else {
                t.insert(ls, "· ");
            }
            syncFocusedParagraph();
        }

        private void refreshTools() {
            EditText editor = currentParagraph();
            boolean onBold = false;
            boolean onItalic = false;
            boolean onHead = false;
            if (editor != null) {
                Spannable str = editor.getText();
                int s = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
                int e = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
                if (s < e) {
                    for (StyleSpan sp : str.getSpans(s, e, StyleSpan.class)) {
                        onBold |= sp.getStyle() == Typeface.BOLD;
                        onItalic |= sp.getStyle() == Typeface.ITALIC;
                    }
                    onHead = str.getSpans(s, e, RelativeSizeSpan.class).length > 0;
                }
            }
            boolean[] on = {onBold, onItalic, onHead};
            for (int i = 0; i < styleBtns.size(); i++) {
                TextView b = styleBtns.get(i);
                b.setTextColor(on[i] ? 0xFFFFFFFF : Ui.INK2);
                b.setBackground(Ui.bg(on[i] ? Ui.BRAND : Ui.CHIP, 8));
            }
        }

        private void save() {
            // 老附件按顺序转成 file/image 块追加到正文末尾，附件清空
            for (Data.Doc d : attachments) {
                Data.NoteBlock b = new Data.NoteBlock(FileBox.isImage(d.name) ? "image" : "file");
                b.doc = d;
                blocks.add(b);
            }
            List<Data.NoteBlock> cleaned = com.home.assistant.data.NoteBlocks.clean(blocks);
            if (cleaned.isEmpty()) {
                Overlay.toast(act, "写点什么再保存");
                return;
            }
            // 标题：用户输入 trim；空 → 回退自动首行（剥标记）；仍空 → 拒绝。填了则原样保存（不剥标记、不查重）。
            String typedTitle = titleField == null ? "" : titleField.getText().toString().trim();
            String first = typedTitle.isEmpty() ? com.home.assistant.data.NoteBlocks.title(cleaned) : typedTitle;
            if (first.isEmpty()) {
                Overlay.toast(act, "写点什么再保存");
                return;
            }
            String body = com.home.assistant.data.NoteBlocks.body(cleaned);
            if (editing == null) {
                Data.Note n = new Data.Note(first, body, Data.ME.name, "", false, null);
                n.blocks = cleaned;
                n.hasBlocks = true;
                n.uid = java.util.UUID.randomUUID().toString();  // 新笔记生成稳定 uid
                n.updatedAtMs = Data.nextUpdatedAt(0);
                n.time = Data.noteTimeText(n);  // 兼容字段：写绝对时间文案，不再写「编辑于刚刚」
                Data.NOTES.add(0, n);
            } else {
                editing.title = first;
                editing.body = body;
                editing.attachments.clear();
                editing.attach = null;
                editing.attachFile = "";
                editing.blocks = cleaned;
                editing.hasBlocks = true;
                editing.updatedAtMs = Data.nextUpdatedAt(editing.updatedAtMs);
                editing.time = Data.noteTimeText(editing);  // 兼容字段：只改当前这条，绝对文案
                Data.ensureNoteUid(editing);  // 老笔记保存时惰性补 uid 并落盘
            }
            Data.log(Data.ME.name, (editing == null ? "新建" : "修改") + "笔记「" + first + "」");
            // 编辑态删除的文件延迟到保存才删：更新完 note 引用后再查引用删文件，取消编辑则不走到这里
            for (String f : pendingDeleteFiles) {
                if (!Store.fileReferenced(f)) {
                    FileBox.delete(act, f);
                }
            }
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "笔记已保存");
        }
    }
}
