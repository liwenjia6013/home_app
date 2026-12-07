package com.home.assistant.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 备忘内容块的解析/序列化/body 镜像/清洗/搜索文本/上限，纯 Java 逻辑、可离线测。 */
public final class NoteBlocks {
    public static final int MAX_BLOCKS = 100;
    public static final int MAX_P = 2000;
    public static final int MAX_ITEM = 200;
    public static final int MAX_CELL = 100;
    public static final int MAX_COLS = 6;
    public static final int MAX_ROWS = 20;

    private NoteBlocks() {
    }

    /** 确保 note.blocks 就绪：有块用块，无块当单个 p 块（text=body，不写文件）。 */
    public static void parse(Data.Note n) {
        if (!n.blocks.isEmpty()) {
            return;
        }
        Data.NoteBlock b = new Data.NoteBlock("p");
        b.text = n.body == null ? "" : n.body;
        n.blocks.add(b);
    }

    /** 从 JSONArray 读块（未知 type 原样保留 raw）。 */
    public static void read(Data.Note n, JSONArray arr) {
        n.blocks.clear();
        if (arr == null || arr.length() == 0) {
            return;  // 无块 / 空数组：不算有块，parse() 按需补单段落
        }
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            n.blocks.add(readBlock(o));
        }
    }

    private static Data.NoteBlock readBlock(JSONObject o) {
        String type = o.optString("type", "");
        if ("p".equals(type)) {
            Data.NoteBlock b = new Data.NoteBlock("p");
            b.text = o.optString("text", "");
            return b;
        } else if ("todo".equals(type)) {
            Data.NoteBlock b = new Data.NoteBlock("todo");
            b.items = new ArrayList<>();
            JSONArray items = o.optJSONArray("items");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) {
                    continue;
                }
                b.items.add(new Data.NoteItem(it.optString("text", "").replace("\n", " "), it.optBoolean("done", false)));
            }
            return b;
        } else if ("table".equals(type)) {
            Data.NoteBlock b = new Data.NoteBlock("table");
            b.rows = new ArrayList<>();
            JSONArray rows = o.optJSONArray("rows");
            int cols = 0;
            for (int i = 0; rows != null && i < rows.length(); i++) {
                JSONArray r = rows.optJSONArray(i);
                List<String> row = new ArrayList<>();
                if (r != null) {
                    for (int j = 0; j < r.length(); j++) {
                        row.add(r.optString(j, ""));
                    }
                }
                cols = Math.max(cols, row.size());
                b.rows.add(row);
            }
            for (List<String> row : b.rows) {
                while (row.size() < cols) {
                    row.add("");
                }
            }
            return b;
        } else if ("divider".equals(type)) {
            return new Data.NoteBlock("divider");
        } else if ("image".equals(type) || "file".equals(type)) {
            Data.NoteBlock b = new Data.NoteBlock(type);
            JSONObject d = o.optJSONObject("doc");
            if (d != null) {
                b.doc = new Data.Doc(d.optString("id", ""), d.optString("name", ""), d.optString("note", ""),
                        d.optString("date", ""), d.optLong("size", 0), d.optString("file", ""));
            }
            return b;
        } else {
            Data.NoteBlock b = new Data.NoteBlock(type);
            b.raw = o;
            return b;
        }
    }

    /** 序列化块列表为 JSONArray。 */
    public static JSONArray write(List<Data.NoteBlock> blocks) throws Exception {
        JSONArray out = new JSONArray();
        for (Data.NoteBlock b : blocks) {
            out.put(writeBlock(b));
        }
        return out;
    }

    private static JSONObject writeBlock(Data.NoteBlock b) throws Exception {
        if ("p".equals(b.type)) {
            return new JSONObject().put("type", "p").put("text", b.text == null ? "" : b.text);
        } else if ("todo".equals(b.type)) {
            JSONArray items = new JSONArray();
            if (b.items != null) {
                for (Data.NoteItem it : b.items) {
                    items.put(new JSONObject().put("text", it.text == null ? "" : it.text).put("done", it.done));
                }
            }
            return new JSONObject().put("type", "todo").put("items", items);
        } else if ("table".equals(b.type)) {
            JSONArray rows = new JSONArray();
            if (b.rows != null) {
                for (List<String> row : b.rows) {
                    JSONArray r = new JSONArray();
                    for (String c : row) {
                        r.put(c == null ? "" : c);
                    }
                    rows.put(r);
                }
            }
            return new JSONObject().put("type", "table").put("rows", rows);
        } else if ("divider".equals(b.type)) {
            return new JSONObject().put("type", "divider");
        } else if ("image".equals(b.type) || "file".equals(b.type)) {
            JSONObject d = new JSONObject();
            if (b.doc != null) {
                d.put("id", b.doc.id)
                        .put("name", b.doc.name)
                        .put("note", b.doc.note == null ? "" : b.doc.note)
                        .put("date", b.doc.date == null ? "" : b.doc.date)
                        .put("size", b.doc.size)
                        .put("file", b.doc.file == null ? "" : b.doc.file);
            }
            return new JSONObject().put("type", b.type).put("doc", d);
        } else {
            return b.raw != null ? b.raw : new JSONObject().put("type", b.type);
        }
    }

    /** 由块重算 body 纯文本镜像。 */
    public static String body(List<Data.NoteBlock> blocks) {
        StringBuilder sb = new StringBuilder();
        for (Data.NoteBlock b : blocks) {
            String seg = blockText(b);
            if (seg.isEmpty()) {
                continue;  // 未知块/空段不进 body 镜像，不插空行
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(seg);
        }
        return sb.toString();
    }

    private static String blockText(Data.NoteBlock b) {
        if ("p".equals(b.type)) {
            return b.text == null ? "" : b.text;
        }
        if ("todo".equals(b.type)) {
            StringBuilder sb = new StringBuilder();
            if (b.items != null) {
                for (int i = 0; i < b.items.size(); i++) {
                    Data.NoteItem it = b.items.get(i);
                    if (i > 0) {
                        sb.append('\n');
                    }
                    sb.append(it.done ? "☑ " : "☐ ").append(it.text == null ? "" : it.text);
                }
            }
            return sb.toString();
        }
        if ("table".equals(b.type)) {
            StringBuilder sb = new StringBuilder();
            if (b.rows != null) {
                for (int i = 0; i < b.rows.size(); i++) {
                    if (i > 0) {
                        sb.append('\n');
                    }
                    List<String> row = b.rows.get(i);
                    for (int j = 0; j < row.size(); j++) {
                        if (j > 0) {
                            sb.append(" | ");
                        }
                        sb.append(row.get(j));
                    }
                }
            }
            return sb.toString();
        }
        if ("divider".equals(b.type)) {
            return "———";
        }
        if ("image".equals(b.type)) {
            return "[图片] " + (b.doc == null || b.doc.name == null ? "" : b.doc.name);
        }
        if ("file".equals(b.type)) {
            return "[文件] " + (b.doc == null || b.doc.name == null ? "" : b.doc.name);
        }
        return "";
    }

    /** 清洗：丢空段落/空白待办项/全空清单/表格尾部全空行列；至少保留 1 数据行、2 列。 */
    public static List<Data.NoteBlock> clean(List<Data.NoteBlock> in) {
        List<Data.NoteBlock> out = new ArrayList<>();
        for (Data.NoteBlock b : in) {
            if ("p".equals(b.type)) {
                if (b.text != null && !b.text.trim().isEmpty()) {
                    out.add(b);
                }
            } else if ("todo".equals(b.type)) {
                List<Data.NoteItem> items = new ArrayList<>();
                if (b.items != null) {
                    for (Data.NoteItem it : b.items) {
                        if (it.text != null && !it.text.trim().isEmpty()) {
                            items.add(it);
                        }
                    }
                }
                if (!items.isEmpty()) {
                    Data.NoteBlock nb = new Data.NoteBlock("todo");
                    nb.items = items;
                    out.add(nb);
                }
            } else if ("table".equals(b.type)) {
                Data.NoteBlock nb = cleanTable(b);
                if (nb != null) {
                    out.add(nb);
                }
            } else if ("image".equals(b.type) || "file".equals(b.type)) {
                // doc 为 null 或名为空 → 丢弃；文件丢失的块保留（doc.file 非空但文件不存在时不丢）
                if (b.doc != null && b.doc.name != null && !b.doc.name.trim().isEmpty()) {
                    out.add(b);
                }
            } else {
                out.add(b);  // divider / 未知块原样保留
            }
        }
        return truncate(out);
    }

    /** 超限截断（手改 json 读入后保存时）：100 块、6 列、20 行、段落 2000/待办 200/单元格 100。 */
    private static List<Data.NoteBlock> truncate(List<Data.NoteBlock> in) {
        List<Data.NoteBlock> out = new ArrayList<>();
        int n = Math.min(in.size(), MAX_BLOCKS);
        for (int i = 0; i < n; i++) {
            Data.NoteBlock b = in.get(i);
            if ("p".equals(b.type)) {
                if (b.text != null && b.text.length() > MAX_P) {
                    b.text = b.text.substring(0, MAX_P);
                }
            } else if ("todo".equals(b.type) && b.items != null) {
                for (Data.NoteItem it : b.items) {
                    if (it.text != null && it.text.length() > MAX_ITEM) {
                        it.text = it.text.substring(0, MAX_ITEM);
                    }
                }
            } else if ("table".equals(b.type) && b.rows != null) {
                List<List<String>> rows = new ArrayList<>();
                for (int r = 0; r < b.rows.size() && r < MAX_ROWS; r++) {
                    List<String> row = b.rows.get(r);
                    List<String> nr = new ArrayList<>();
                    int cols = Math.min(row.size(), MAX_COLS);
                    for (int c = 0; c < cols; c++) {
                        String cell = row.get(c);
                        if (cell != null && cell.length() > MAX_CELL) {
                            cell = cell.substring(0, MAX_CELL);
                        }
                        nr.add(cell == null ? "" : cell);
                    }
                    rows.add(nr);
                }
                b.rows = rows;
            }
            out.add(b);
        }
        return out;
    }

    private static Data.NoteBlock cleanTable(Data.NoteBlock b) {
        if (b.rows == null || b.rows.isEmpty()) {
            return null;
        }
        // 全空表格丢弃（表头有字就不丢，即便数据行全空）
        boolean any = false;
        for (List<String> row : b.rows) {
            for (String c : row) {
                if (c != null && !c.trim().isEmpty()) {
                    any = true;
                    break;
                }
            }
            if (any) {
                break;
            }
        }
        if (!any) {
            return null;
        }
        List<List<String>> rows = new ArrayList<>(b.rows);
        // 删尾部空行，但至少保留表头 + 1 数据行
        while (rows.size() > 2 && rowEmpty(rows.get(rows.size() - 1))) {
            rows.remove(rows.size() - 1);
        }
        // 补到至少 2 行（表头 + 1 数据行）
        int width = rows.isEmpty() ? 2 : rows.get(0).size();
        while (rows.size() < 2) {
            List<String> empty = new ArrayList<>();
            for (int j = 0; j < width; j++) {
                empty.add("");
            }
            rows.add(empty);
        }
        // 裁尾部空列，但至少保留 2 列
        int cols = rows.get(0).size();
        int keep = cols;
        while (keep > 2 && colEmpty(rows, keep - 1)) {
            keep--;
        }
        keep = Math.max(keep, 2);
        List<List<String>> outRows = new ArrayList<>();
        for (List<String> row : rows) {
            List<String> r = new ArrayList<>();
            for (int j = 0; j < keep; j++) {
                r.add(j < row.size() ? row.get(j) : "");
            }
            outRows.add(r);
        }
        Data.NoteBlock nb = new Data.NoteBlock("table");
        nb.rows = outRows;
        return nb;
    }

    private static boolean rowEmpty(List<String> row) {
        for (String c : row) {
            if (c != null && !c.trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static boolean colEmpty(List<List<String>> rows, int col) {
        for (List<String> row : rows) {
            if (col < row.size() && row.get(col) != null && !row.get(col).trim().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** 搜索用的纯文本（段落 + 待办项 + 表格单元格，不含分割线/未知块）。 */
    public static String searchText(Data.Note n) {        parse(n);
        StringBuilder sb = new StringBuilder();
        for (Data.NoteBlock b : n.blocks) {
            if ("p".equals(b.type)) {
                if (b.text != null) {
                    sb.append(b.text);
                }
            } else if ("todo".equals(b.type)) {
                if (b.items != null) {
                    for (Data.NoteItem it : b.items) {
                        sb.append(it.text == null ? "" : it.text);
                    }
                }
            } else if ("table".equals(b.type)) {
                if (b.rows != null) {
                    for (List<String> row : b.rows) {
                        for (String c : row) {
                            sb.append(c == null ? "" : c);
                        }
                    }
                }
            } else if ("image".equals(b.type) || "file".equals(b.type)) {
                if (b.doc != null && b.doc.name != null) {
                    sb.append(b.doc.name);
                }
            }
        }
        return sb.toString();
    }

    /** 首个非空块的首行作为标题，≤40 字。 */
    public static String title(List<Data.NoteBlock> blocks) {
        for (Data.NoteBlock b : blocks) {
            String first = null;
            if ("p".equals(b.type)) {
                first = b.text;
                if (first != null) {
                    int nl = first.indexOf('\n');
                    if (nl >= 0) {
                        first = first.substring(0, nl);
                    }
                    first = stripMarks(first);  // 剥掉 **/_/# 标记
                }
            } else if ("todo".equals(b.type)) {
                if (b.items != null && !b.items.isEmpty()) {
                    first = b.items.get(0).text;
                }
            } else if ("table".equals(b.type)) {
                if (b.rows != null && !b.rows.isEmpty() && !b.rows.get(0).isEmpty()) {
                    first = b.rows.get(0).get(0);
                }
            }
            if (first != null && !first.trim().isEmpty()) {
                String t = first.trim();
                int cp = t.codePointCount(0, t.length());
                return cp > 40 ? t.substring(0, t.offsetByCodePoints(0, 40)) : t;
            }
        }
        // 全篇只有图片/文件时，取第一个文件名（去扩展名、≤40 code point）
        for (Data.NoteBlock b : blocks) {
            if (("image".equals(b.type) || "file".equals(b.type)) && b.doc != null && b.doc.name != null && !b.doc.name.trim().isEmpty()) {
                String n = b.doc.name.trim();
                int dot = n.lastIndexOf('.');
                if (dot > 0) {
                    n = n.substring(0, dot);
                }
                int cp = n.codePointCount(0, n.length());
                return cp > 40 ? n.substring(0, n.offsetByCodePoints(0, 40)) : n;
            }
        }
        return "";
    }

    /** 剥掉 Markdown 标记（星号/下划线/井号/反斜杠转义），纯 Java，与 RichText.rich 的纯文本提取同规则。 */
    private static String stripMarks(String marked) {
        if (marked == null) {
            return "";
        }
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < marked.length(); i++) {
            char c = marked.charAt(i);
            if (c == '\\' && i + 1 < marked.length()) {
                plain.append(marked.charAt(++i));
                continue;
            }
            if (c == '*' && i + 1 < marked.length() && marked.charAt(i + 1) == '*') {
                i++;
                continue;
            }
            if (c == '_' || c == '#') {
                continue;
            }
            plain.append(c);
        }
        return plain.toString();
    }
}
