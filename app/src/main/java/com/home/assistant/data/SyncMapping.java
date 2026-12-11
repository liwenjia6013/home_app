package com.home.assistant.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 类别字段映射：Data 记录 ↔ 云端同步 JSON（字段名与云端 catalog.py json_keys 一致）。
 * push 输出 {clientId, cloudId?, updatedAt, ...业务字段}；pull 解析 {cloudId, clientId, updatedAt, ...业务字段}。
 */
public final class SyncMapping {
    private SyncMapping() {
    }

    /* ---------------- push 序列化 ---------------- */

    public static JSONObject memberToJson(Data.Member m) {
        JSONObject o = new JSONObject();
        try {
            o.put("name", m.name == null ? "" : m.name);
            o.put("role", m.role == null ? "" : m.role);
            o.put("birth", m.birth == null ? "" : m.birth);
            o.put("birthCal", m.birthCal == null ? "" : m.birthCal);
            o.put("birthLunar", m.birthLunar == null ? "" : m.birthLunar);
            o.put("birthLeap", m.birthLeap == null ? "" : m.birthLeap);
            o.put("birthAheadIdx", m.birthAheadIdx);
            o.put("id", m.id == null ? "" : m.id);
            o.put("note", m.note == null ? "" : m.note);
            if (m.medical != null) {
                o.put("medical", m.medical);  // null 省略；"" 显式清空必须带出去
            }
            o.put("phones", new JSONArray(m.phones == null ? new ArrayList<String>() : m.phones));
            o.put("clientId", SyncTombstones.memberClientId(m));
            if (m.cloudId != null) {
                o.put("cloudId", m.cloudId);
            }
            o.put("updatedAt", m.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static JSONObject noteToJson(Data.Note n) {
        JSONObject o = new JSONObject();
        try {
            o.put("title", n.title == null ? "" : n.title);
            o.put("body", n.body == null ? "" : n.body);
            o.put("author", n.author == null ? "" : n.author);
            o.put("time", n.time == null ? "" : n.time);
            o.put("attachments", docListToJson(n.attachments));
            o.put("blocks", n.hasBlocks ? NoteBlocks.write(n.blocks) : new JSONArray());
            o.put("clientId", SyncTombstones.noteClientId(n));
            if (n.cloudId != null) {
                o.put("cloudId", n.cloudId);
            }
            o.put("updatedAt", n.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static JSONObject billToJson(Data.Bill b) {
        JSONObject o = new JSONObject();
        try {
            o.put("name", b.name == null ? "" : b.name);
            o.put("status", b.status == null ? "" : b.status);
            o.put("due", b.due == null ? "" : b.due);
            o.put("day", b.day);
            o.put("method", b.method == null ? "" : b.method);
            o.put("paid", b.paid);
            o.put("clientId", SyncTombstones.billClientId(b));
            if (b.cloudId != null) {
                o.put("cloudId", b.cloudId);
            }
            o.put("updatedAt", b.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static JSONObject reminderToJson(Data.Reminder r) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", r.id);
            o.put("title", r.title == null ? "" : r.title);
            o.put("note", r.note == null ? "" : r.note);
            o.put("when", r.when == null ? "" : r.when);
            o.put("repeat", r.repeat == null ? "" : r.repeat);
            o.put("repeatIndex", r.repeatIndex);
            o.put("repeatN", r.repeatN);
            o.put("repeatUnit", r.repeatUnit);
            o.put("aheadIdx", r.aheadIdx);
            o.put("date", r.date == null ? "" : r.date);
            o.put("time", r.time == null ? "" : r.time);
            o.put("tail", r.tail == null ? "" : r.tail);
            o.put("member", r.member == null ? "" : r.member);
            o.put("uid", r.uid == null ? "" : r.uid);
            // S39：新写入云端的 clientId 用 uid；已经上过云（有 cloudId）的沿用历史 clientId，避免云端造第二条
            o.put("clientId", (r.cloudId != null && !r.cloudId.isEmpty())
                    ? SyncTombstones.legacyReminderClientId(r)
                    : SyncTombstones.reminderClientId(r));
            if (r.cloudId != null) {
                o.put("cloudId", r.cloudId);
            }
            o.put("updatedAt", r.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static JSONObject docToJson(Data.Doc d) {
        JSONObject o = new JSONObject();
        try {
            o.put("id", d.id == null ? "" : d.id);
            o.put("name", d.name == null ? "" : d.name);
            o.put("note", d.note == null ? "" : d.note);
            o.put("date", d.date == null ? "" : d.date);
            o.put("size", d.size);
            o.put("file", d.file == null ? "" : d.file);
            o.put("members", new JSONArray(d.members == null ? new ArrayList<String>() : d.members));
            o.put("clientId", SyncTombstones.docClientId(d));
            if (d.cloudId != null) {
                o.put("cloudId", d.cloudId);
            }
            o.put("updatedAt", d.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static JSONObject welfareToJson(Data.WelfareCard w) {
        JSONObject o = new JSONObject();
        try {
            o.put("name", w.name == null ? "" : w.name);
            o.put("link", w.link == null ? "" : w.link);
            o.put("cardNo", w.cardNo == null ? "" : w.cardNo);
            o.put("password", w.password == null ? "" : w.password);
            o.put("clientId", SyncTombstones.welfareClientId(w));
            if (w.cloudId != null) {
                o.put("cloudId", w.cloudId);
            }
            o.put("updatedAt", w.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    public static JSONObject propertyToJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("name", Data.PROPERTY.name);
            o.put("room", Data.PROPERTY.room);
            o.put("area", Data.PROPERTY.area);
            o.put("layout", Data.PROPERTY.layout);
            o.put("address", Data.PROPERTY.address);
            o.put("updatedAt", Data.PROPERTY.updatedAtMs);
        } catch (Exception ignore) {
        }
        return o;
    }

    /* ---------------- pull 反序列化 ---------------- */

    public static Data.Member jsonToMember(JSONObject o) {
        return jsonToMember(o, null);
    }

    /**
     * 反序列化成员。base = 本机同身份记录（合并用）：
     * 远端 medical 为 null/缺失时保留本机 medical（null 视为「未提供」，不代表清空）；
     * 远端显式 "" 才清空本机；其它字段仍按整条记录覆盖（updatedAt 新者胜的口径不变）。
     */
    public static Data.Member jsonToMember(JSONObject o, Data.Member base) {
        Data.Member m = new Data.Member(o.optString("name", ""), o.optString("role", ""),
                o.optString("birth", ""), o.optString("id", ""));
        m.birthCal = o.optString("birthCal", "");
        m.birthLunar = o.optString("birthLunar", "");
        m.birthLeap = o.optString("birthLeap", "");
        m.birthAheadIdx = o.optInt("birthAheadIdx", -1);
        m.note = o.optString("note", "");
        // 三态：缺失或 JSON null → null；"" → ""；有值 → 原值。
        // 注意 org.json 的 has() 对 JSON null 返回 true、optString 会得到字面量 "null"，必须先判 isNull。
        if (!o.has("medical") || o.isNull("medical")) {
            // 远端「未提供」：保留本机已有病史（不能把本机内容清掉）
            m.medical = base == null ? null : base.medical;
        } else {
            m.medical = o.optString("medical", null);  // 含显式 ""（已清空）
        }
        JSONArray phones = o.optJSONArray("phones");
        if (phones != null) {
            for (int i = 0; i < phones.length(); i++) {
                m.phones.add(phones.optString(i, ""));
            }
        }
        m.updatedAtMs = o.optLong("updatedAt", 0);
        m.cloudId = o.has("cloudId") && !o.isNull("cloudId") ? o.optString("cloudId", null) : null;
        return m;
    }

    public static Data.Note jsonToNote(JSONObject o) {
        Data.Note n = new Data.Note(o.optString("title", ""), o.optString("body", ""),
                o.optString("author", ""), o.optString("time", ""), false, null);
        n.attachments = jsonToDocList(o.optJSONArray("attachments"));
        JSONArray blocks = o.optJSONArray("blocks");
        if (blocks != null && blocks.length() > 0) {
            NoteBlocks.read(n, blocks);
            n.hasBlocks = true;
        }
        n.updatedAtMs = o.optLong("updatedAt", 0);
        n.cloudId = o.has("cloudId") && !o.isNull("cloudId") ? o.optString("cloudId", null) : null;
        // uid 从线上 clientId 回填（缺失时 ensureNoteUid 再按 cloudId → UUID 补）
        n.uid = o.optString("clientId", "");
        Data.ensureNoteUid(n);
        return n;
    }

    public static Data.Bill jsonToBill(JSONObject o) {
        Data.Bill b = new Data.Bill(o.optString("name", ""), o.optString("status", ""),
                o.optString("due", ""), o.optInt("day", 1), o.optString("method", ""));
        b.paid = o.optBoolean("paid", false);
        b.updatedAtMs = o.optLong("updatedAt", 0);
        b.cloudId = o.has("cloudId") && !o.isNull("cloudId") ? o.optString("cloudId", null) : null;
        return b;
    }

    public static Data.Reminder jsonToReminder(JSONObject o) {
        Data.Reminder r = new Data.Reminder(o.optString("title", ""), o.optString("note", ""),
                o.optString("when", ""), o.optString("repeat", ""), o.optInt("repeatIndex", 0));
        r.id = o.optInt("id", 0);
        r.repeatN = o.optInt("repeatN", 1);
        r.repeatUnit = o.optInt("repeatUnit", 3);
        r.aheadIdx = o.optInt("aheadIdx", -1);
        r.date = o.optString("date", "");
        r.time = o.optString("time", "");
        r.tail = o.optString("tail", "");
        r.member = o.optString("member", "");
        r.cloudId = o.has("cloudId") && !o.isNull("cloudId") ? o.optString("cloudId", null) : null;
        r.updatedAtMs = o.optLong("updatedAt", 0);
        // uid 是设备本地身份，云端不承载（catalog.py 不写也不回显）。这里只做「抄」，不生成：
        // 生成收敛在本地新建 / 老数据首次迁移 / 确实是新 cloudId 首次落地三处，见 FriendUid.resolve。
        String uid = o.optString("uid", "");
        if (!com.home.assistant.data.friend.FriendUid.isUid(uid)) {
            String cid = o.optString("clientId", "");
            uid = com.home.assistant.data.friend.FriendUid.isUid(cid) ? cid : "";
        }
        r.uid = uid;
        return r;
    }

    public static Data.Doc jsonToDoc(JSONObject o) {
        Data.Doc d = new Data.Doc(o.optString("id", ""), o.optString("name", ""),
                o.optString("note", ""), o.optString("date", ""), o.optLong("size", 0),
                o.optString("file", ""));
        JSONArray members = o.optJSONArray("members");
        if (members != null) {
            for (int i = 0; i < members.length(); i++) {
                d.members.add(members.optString(i, ""));
            }
        }
        d.updatedAtMs = o.optLong("updatedAt", 0);
        d.cloudId = o.has("cloudId") && !o.isNull("cloudId") ? o.optString("cloudId", null) : null;
        return d;
    }

    public static Data.WelfareCard jsonToWelfare(JSONObject o) {
        Data.WelfareCard w = new Data.WelfareCard(o.optString("name", ""), o.optString("link", ""),
                o.optString("cardNo", ""), o.optString("password", ""));
        w.updatedAtMs = o.optLong("updatedAt", 0);
        w.cloudId = o.has("cloudId") && !o.isNull("cloudId") ? o.optString("cloudId", null) : null;
        return w;
    }

    /* ---------------- 辅助 ---------------- */

    private static JSONArray docListToJson(List<Data.Doc> list) {
        JSONArray arr = new JSONArray();
        if (list != null) {
            for (Data.Doc d : list) {
                arr.put(docToJson(d));
            }
        }
        return arr;
    }

    private static List<Data.Doc> jsonToDocList(JSONArray arr) {
        List<Data.Doc> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) {
                    out.add(jsonToDoc(o));
                }
            }
        }
        return out;
    }
}
