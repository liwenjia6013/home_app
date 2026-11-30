package com.home.assistant.ui.panel;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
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
import android.widget.LinearLayout;
import android.widget.TextView;

import com.home.assistant.data.Data;
import com.home.assistant.data.FileBox;
import com.home.assistant.data.Store;
import com.home.assistant.ui.activity.HomeActivity;
import com.home.assistant.ui.view.Overlay;
import com.home.assistant.ui.view.RichText;
import com.home.assistant.ui.view.Segment;
import com.home.assistant.ui.view.Toggle;
import com.home.assistant.ui.view.Ui;

public final class NotePages {
    private NotePages() {
    }

    public static class Notes extends Page {
        private int filter = 0;
        private LinearLayout list;

        public Notes(HomeActivity a) {
            super(a, "家庭备忘", "新建", null);
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                act.pushUp(new NoteEdit(act, null, () -> {
                    reload();
                }));
            });
            TextView sub = Ui.text(Data.NOTES.size() + " 条笔记 · " + Data.pinnedCount() + " 条置顶", 11f, Ui.INK3, false);
            add(sub, 2);

            String[] items = {"全部", "置顶", "含附件"};
            Segment seg = new Segment(Ui.ctx(), items, filter);
            seg.onSelect(index -> {
                filter = index;
                reload();
            });
            add(seg, 12);

            list = Ui.col();
            add(list, 12);
            renderList();
        }

        private void renderList() {
            list.removeAllViews();
            int shown = 0;
            for (final Data.Note n : Data.NOTES) {
                if (filter == 1 && !n.pinned) {
                    continue;
                }
                if (filter == 2 && TextUtils.isEmpty(n.attach)) {
                    continue;
                }
                list.addView(noteCard(n), cardParams(shown));
                shown++;
            }
            if (shown == 0) {
                LinearLayout empty = Ui.card();
                empty.addView(Ui.text("还没有笔记，新建第一条", 13f, Ui.INK3, false));
                list.addView(empty, cardParams(0));
            }
        }

        private LinearLayout.LayoutParams cardParams(int index) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (index > 0) {
                lp.topMargin = Ui.dp(12);
            }
            return lp;
        }

        private View noteCard(final Data.Note n) {
            LinearLayout c = Ui.card(Ui.CARD, 16, 16);
            LinearLayout top = Ui.row();
            TextView title = Ui.title(n.title, 15f);
            top.addView(title, Ui.weight(0, 1f));
            if (n.pinned) {
                top.addView(Ui.smallPill("置顶", Ui.TINT_WARM, Ui.BRAND));
            }
            c.addView(top);

            TextView body = Ui.text(RichText.rich(n.body.replace("\n", " ")), 12f, Ui.INK2, false);
            body.setMaxLines(2);
            body.setEllipsize(TextUtils.TruncateAt.END);
            body.setLineSpacing(Ui.dp(4), 1f);
            body.setPadding(0, Ui.dp(9), 0, 0);
            c.addView(body);

            if (!TextUtils.isEmpty(n.attach)) {
                LinearLayout chipRow = Ui.row();
                chipRow.setPadding(0, Ui.dp(10), 0, 0);
                chipRow.addView(Ui.iconTile("file", 40, Ui.TINT_SAND, Ui.INK2));
                TextView chip = Ui.text(n.attach, 10.5f, Ui.INK2, false);
                chip.setBackground(Ui.bg(Ui.CHIP, 8));
                chip.setPadding(Ui.dp(9), Ui.dp(5), Ui.dp(9), Ui.dp(5));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                clp.leftMargin = Ui.dp(8);
                chipRow.addView(chip, clp);
                c.addView(chipRow);
            }

            TextView meta = Ui.text(n.time + " · " + n.author, 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(10), 0, 0);
            c.addView(meta);

            Ui.tap(c, v -> {
                act.push(new NoteDetail(act, n));
            });
            return c;
        }
    }

    public static class NoteDetail extends Page {
        private final Data.Note note;

        public NoteDetail(HomeActivity a, Data.Note note) {
            super(a, "笔记详情", null, null);
            this.note = note;
        }

        @Override
        protected void build() {
            add(Ui.title(note.title, 24f), 6);
            TextView meta = Ui.text(note.author + " · " + note.time + (note.pinned ? " · 已置顶" : ""), 10.5f, Ui.INK3, false);
            meta.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
            add(meta);
            add(Ui.body(RichText.rich(note.body)));

            if (!TextUtils.isEmpty(note.attach)) {
                add(Ui.section("附件", null), 14);
                LinearLayout f = Ui.card();
                LinearLayout row = Ui.row();
                row.addView(Ui.iconTile("file", 34, Ui.TINT_SAND, Ui.INK2));
                LinearLayout col = Ui.col();
                col.addView(Ui.text(note.attach, 13f, Ui.INK, true));
                TextView m = Ui.text(TextUtils.isEmpty(note.attachFile) ? "没有存原文件" : "已存原文件 · 点开预览", 10.5f, Ui.INK3, false);
                m.setPadding(0, Ui.dp(4), 0, 0);
                col.addView(m);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.leftMargin = Ui.dp(12);
                row.addView(col, lp);
                row.addView(Ui.icon("chev", 14, Ui.INK3));
                f.addView(row);
                Ui.tap(f, v -> {
                    if (TextUtils.isEmpty(note.attachFile)) {
                        Overlay.toast(act, "这条附件是旧数据，没有原文件");
                        return;
                    }
                    Data.Doc d = new Data.Doc(note.attach, note.attach, note.attach,
                            note.time, FileBox.size(act, note.attachFile), note.attachFile);
                    act.push(new ArchivePages.DocDetail(act, d, null, null));
                });
                add(f);
            }

            LinearLayout actions = Ui.row();
            TextView edit = Ui.pill("编辑笔记", true);
            edit.setGravity(Gravity.CENTER);
            actions.addView(edit, new LinearLayout.LayoutParams(0, Ui.dp(42), 1f));
            TextView del = Ui.ghost("删除");
            del.setTextColor(Ui.DANGER);
            del.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
            dlp.leftMargin = Ui.dp(10);
            actions.addView(del, dlp);
            Ui.tap(edit, v -> {
                act.pushUp(new NoteEdit(act, note, () -> {
                    reload();
                }));
            });
            Ui.tap(del, v -> {
                Overlay.confirm(act, "删除「" + note.title + "」？", "附件会一起删除，删了就找不回来。", "删除", true, () -> {
                    Data.NOTES.remove(note);
                    FileBox.delete(act, note.attachFile);
                    Data.log(Data.ME.name, "删除笔记「" + note.title + "」");
                    Store.save(act);
                    act.pop();
                    Overlay.toast(act, "笔记已删除");
                });
            });
            add(actions, 22);
        }
    }

    public static class NoteEdit extends Page {
        private static final int REQ_ATTACH = 4201;
        private final Data.Note editing;
        private final Runnable after;
        private EditText editor;
        private Toggle pin;
        private TextView attachLabel;
        private String attachName;
        private String attachFile = "";

        private final java.util.List<TextView> styleBtns = new java.util.ArrayList<>();

        public NoteEdit(HomeActivity a, Data.Note editing, Runnable after) {
            super(a, editing == null ? "新笔记" : "编辑笔记", "保存", null);
            this.editing = editing;
            this.after = after;
        }

        @Override
        protected void build() {
            setRightAction(() -> {
                save();
            });
            editor = new EditText(Ui.ctx());
            editor.setHint("记点什么…");
            editor.setHintTextColor(Ui.INK3);
            editor.setTextColor(Ui.INK);
            editor.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            editor.setBackground(null);
            editor.setLineSpacing(Ui.dp(7), 1f);
            editor.setGravity(Gravity.TOP | Gravity.START);
            editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            editor.setMinLines(8);
            editor.setPadding(0, Ui.dp(6), 0, 0);
            if (editing != null) {
                attachName = editing.attach;
                attachFile = editing.attachFile == null ? "" : editing.attachFile;
                editor.setText(RichText.rich(editing.body));
                editor.setSelection(editor.getText().length());
            }
            add(editor, 2);

            add(toolbar(), 6);

            add(Ui.section("属性", null), 16);
            LinearLayout opts = Ui.card();
            LinearLayout pinRow = Ui.row();
            pinRow.addView(Ui.text("置顶笔记", 13.5f, Ui.INK, false), Ui.weight(0, 1f));
            pin = new Toggle(Ui.ctx(), editing != null && editing.pinned);
            pinRow.addView(pin);
            opts.addView(pinRow);
            opts.addView(Ui.divider());
            LinearLayout fileRow = Ui.row();
            fileRow.setPadding(0, Ui.dp(12), 0, Ui.dp(12));
            fileRow.addView(Ui.text("附件", 13.5f, Ui.INK, false), Ui.weight(0, 1f));
            attachLabel = Ui.text(TextUtils.isEmpty(attachName) ? "添加" : attachName, 12f, Ui.INK3, false);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.leftMargin = Ui.dp(8);
            fileRow.addView(attachLabel, alp);
            Ui.tap(fileRow, v -> {
                if (!TextUtils.isEmpty(attachFile)) {
                    Overlay.sheet(act, "附件", new String[]{"换一个", "去掉附件"}, new String[]{"file", "trash"}, index -> {
                        if (index == 0) {
                            pick(false);
                            return;
                        }
                        FileBox.delete(act, attachFile);
                        attachFile = "";
                        attachName = null;
                        attachLabel.setText("添加");
                    });
                    return;
                }
                pick(false);
            });
            opts.addView(fileRow);
            add(opts);

            if (editing != null) {
                TextView del = Ui.ghost("删除这条笔记");
                del.setTextColor(Ui.DANGER);
                del.setGravity(Gravity.CENTER);
                Ui.tap(del, v -> {
                    Overlay.confirm(act, "删除「" + editing.title + "」？", "附件会一起删除，删了就找不回来。", "删除", true, () -> {
                        Data.NOTES.remove(editing);
                        FileBox.delete(act, attachFile);
                        Data.log(Data.ME.name, "删除笔记「" + editing.title + "」");
                        Store.save(act);
                        if (after != null) {
                            after.run();
                        }
                        act.pop();
                        Overlay.toast(act, "笔记已删除");
                    });
                });
                add(del, 18);
            }
        }

        private View toolbar() {
            LinearLayout bar = Ui.row();
            bar.setBackground(Ui.bg(Ui.CARD, 12));
            bar.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));

            String[] labels = {"B", "I", "•", "H"};
            String[] descs = {"加粗", "斜体", "列表", "标题"};
            boolean[] bolds = {true, false, true, true};
            boolean[] italics = {false, true, false, false};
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
                bar.addView(b, toolLp(0));
            }

            View gap = new View(Ui.ctx());
            gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
            bar.addView(gap);

            final String[] acts = {"图片", "文件"};
            final String[] icons = {"image", "file"};
            for (int i = 0; i < acts.length; i++) {
                final int pick = i;
                LinearLayout a = Ui.row();
                a.setPadding(Ui.dp(10), Ui.dp(9), Ui.dp(10), Ui.dp(9));
                a.setBackground(Ui.bg(Ui.CHIP, 8));
                a.addView(Ui.icon(icons[i], 14, Ui.INK2));
                TextView t = Ui.text(acts[i], 11.5f, Ui.INK2, true);
                t.setPadding(Ui.dp(5), 0, 0, 0);
                a.addView(t);
                Ui.tap(a, v -> {
                    pick(pick == 0);
                });
                bar.addView(a, toolLp(8));
            }
            return bar;
        }

        private void pick(boolean image) {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(image ? "image/*" : "*/*");
            act.startActivityForResult(i, REQ_ATTACH);
        }

        @Override
        public boolean onResult(int requestCode, int resultCode, Intent data) {
            if (requestCode != REQ_ATTACH || resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
                return false;
            }
            try {
                Data.Doc d = FileBox.add(act, data.getData(), false);
                attachName = d.name;
                attachFile = d.file;
                attachLabel.setText(d.name);
                Overlay.toast(act, "已添加附件 " + d.name);
            } catch (Exception e) {
                Overlay.toast(act, "添加失败：" + e.getMessage());
            }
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

        private void toggleSpan(int kind) {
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
            Editable t = editor.getText();
            int start = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
            String all = t.toString();
            int ls = start == 0 ? 0 : all.lastIndexOf('\n', start - 1) + 1;
            if (all.startsWith("· ", ls)) {
                t.delete(ls, ls + 2);
            } else {
                t.insert(ls, "· ");
            }
        }

        private void refreshTools() {
            Spannable str = editor.getText();
            int s = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
            int e = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
            boolean onBold = false;
            boolean onItalic = false;
            boolean onHead = false;
            if (s < e) {
                for (StyleSpan sp : str.getSpans(s, e, StyleSpan.class)) {
                    onBold |= sp.getStyle() == Typeface.BOLD;
                    onItalic |= sp.getStyle() == Typeface.ITALIC;
                }
                onHead = str.getSpans(s, e, RelativeSizeSpan.class).length > 0;
            }
            boolean[] on = {onBold, onItalic, onHead};
            for (int i = 0; i < styleBtns.size(); i++) {
                TextView b = styleBtns.get(i);
                b.setTextColor(on[i] ? 0xFFFFFFFF : Ui.INK2);
                b.setBackground(Ui.bg(on[i] ? Ui.BRAND : Ui.CHIP, 8));
            }
        }

        private void save() {
            String text = editor.getText().toString().trim();
            if (text.isEmpty()) {
                Overlay.toast(act, "写点什么再保存");
                return;
            }
            String first = text.split("\n")[0].trim();
            if (first.length() > 40) {
                first = first.substring(0, 40);
            }

            String marked = RichText.markup(editor.getText()).trim();
            if (editing == null) {
                Data.Note n = new Data.Note(first, marked, Data.ME.name, "编辑于刚刚", pin.isOn(),
                        TextUtils.isEmpty(attachName) ? null : attachName);
                n.attachFile = attachFile;
                Data.NOTES.add(0, n);
            } else {
                editing.title = first;
                editing.body = marked;
                editing.pinned = pin.isOn();
                editing.time = "编辑于刚刚";
                editing.attach = TextUtils.isEmpty(attachName) ? null : attachName;
                editing.attachFile = attachFile;
            }
            Data.log(Data.ME.name, (editing == null ? "新建" : "修改") + "笔记「" + first + "」");
            Store.save(act);
            if (after != null) {
                after.run();
            }
            act.pop();
            Overlay.toast(act, "笔记已保存");
        }
    }
}
