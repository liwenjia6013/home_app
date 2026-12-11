package com.home.assistant.data;

import android.content.Context;

import com.home.assistant.data.friend.FJson;
import com.home.assistant.data.friend.FriendRecord;
import com.home.assistant.data.friend.FriendSession;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 好友同步的 Android 数据适配：Data ↔ FriendRecord（8 类），合并结果回写 Data 并落盘。
 * 字段映射复用云同步的 SyncMapping，身份/墓碑复用 SyncTombstones，不引入第二套口径。
 * 本期（P1）不带文件：payload 里的 file 一律清空，回写时优先保留本机同 id 原文件路径。
 */
public final class FriendSyncAdapter implements FriendSession.Data {
    private final Context ctx;
    private final String deviceId;
    private final Map<String, String> localFiles = new HashMap<>();
    /**
     * 暂存缓冲：replace() 只写这里，commit() 才真正动全局 Data 与磁盘，rollback() 直接丢弃。
     * 这样中途崩溃 / 锁屏 / 断连时 HomeActivity.onPause 的 Store.save 不会把未确认的合并落盘。
     */
    private List<FriendRecord> stagedRecords;
    private List<FriendRecord> stagedTombstones;

    public FriendSyncAdapter(Context c) {
        this.ctx = c.getApplicationContext();
        this.deviceId = FriendPrefs.deviceId(ctx);
    }

    public String deviceId() {
        return deviceId;
    }

    /* ---------------- 导出 ---------------- */

    @Override
    public List<FriendRecord> snapshot() {
        List<FriendRecord> out = new ArrayList<>();
        for (Data.Member m : Data.MEMBERS) {
            out.add(rec("members", m.cloudId, SyncTombstones.memberClientId(m), m.updatedAtMs,
                    plain(SyncMapping.memberToJson(m))));
        }
        for (Data.Note n : Data.NOTES) {
            Map<String, Object> p = plain(SyncMapping.noteToJson(n));
            blankFiles(p.get("attachments"));
            out.add(rec("notes", n.cloudId, SyncTombstones.noteClientId(n), n.updatedAtMs, p));
        }
        for (Data.Bill b : Data.BILLS) {
            out.add(rec("bills", b.cloudId, SyncTombstones.billClientId(b), b.updatedAtMs,
                    plain(SyncMapping.billToJson(b))));
        }
        for (Data.Reminder r : Data.REMINDERS) {
            out.add(rec("reminders", r.cloudId, SyncTombstones.reminderClientId(r), r.updatedAtMs,
                    plain(SyncMapping.reminderToJson(r))));
        }
        for (Data.Doc d : Data.CONTRACTS) {
            Map<String, Object> p = plain(SyncMapping.docToJson(d));
            p.put("file", "");
            out.add(rec("contracts", d.cloudId, SyncTombstones.docClientId(d), d.updatedAtMs, p));
        }
        for (Data.Doc d : Data.CERTS) {
            Map<String, Object> p = plain(SyncMapping.docToJson(d));
            p.put("file", "");
            out.add(rec("certs", d.cloudId, SyncTombstones.docClientId(d), d.updatedAtMs, p));
        }
        for (Data.WelfareCard w : Data.WELFARE) {
            out.add(rec("welfare_cards", w.cloudId, SyncTombstones.welfareClientId(w), w.updatedAtMs,
                    plain(SyncMapping.welfareToJson(w))));
        }
        out.add(rec("property", null, "property", Data.PROPERTY.updatedAtMs,
                plain(SyncMapping.propertyToJson())));
        return out;
    }

    @Override
    public List<FriendRecord> deleted() {
        List<FriendRecord> out = new ArrayList<>();
        JSONArray arr = SyncTombstones.pending(ctx);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) {
                continue;
            }
            FriendRecord t = new FriendRecord(o.optString("category"), optNull(o, "cloudId"),
                    o.optString("clientId"), 0);
            t.deletedAtMs = o.optLong("at", 0);
            t.deviceId = deviceId;
            out.add(t);
        }
        return out;
    }

    /* ---------------- 回写 ---------------- */

    @Override
    public void replace(List<FriendRecord> records, List<FriendRecord> tombstones) {
        stagedRecords = new ArrayList<>(records == null ? new ArrayList<FriendRecord>() : records);
        stagedTombstones = new ArrayList<>(tombstones == null ? new ArrayList<FriendRecord>() : tombstones);
    }

    @Override
    public void commit() {
        if (stagedRecords == null && stagedTombstones == null) {
            return;
        }
        List<FriendRecord> records = stagedRecords == null ? new ArrayList<FriendRecord>() : stagedRecords;
        List<FriendRecord> tombstones = stagedTombstones == null ? new ArrayList<FriendRecord>() : stagedTombstones;
        stagedRecords = null;
        stagedTombstones = null;
        applyToData(records, tombstones);
        Store.save(ctx);
        FriendPrefs.markSynced(ctx);
        Notify.reschedule(ctx);
    }

    @Override
    public void rollback() {
        stagedRecords = null;
        stagedTombstones = null;
    }

    /** 真正的回写：只在 commit() 里调用；失败/取消路径一律不落盘。 */
    private void applyToData(List<FriendRecord> records, List<FriendRecord> tombstones) {
        rememberLocalFiles();
        Data.MEMBERS.clear();
        Data.NOTES.clear();
        Data.BILLS.clear();
        Data.REMINDERS.clear();
        Data.CONTRACTS.clear();
        Data.CERTS.clear();
        Data.WELFARE.clear();

        for (FriendRecord r : records) {
            String cat = r.category == null ? "" : r.category;
            JSONObject p = json(r.payload);
            try {
                switch (cat) {
                    case "members":
                        Data.MEMBERS.add(SyncMapping.jsonToMember(p));
                        break;
                    case "notes": {
                        Data.Note n = SyncMapping.jsonToNote(p);
                        restoreFiles(n.attachments);
                        Data.NOTES.add(n);
                        break;
                    }
                    case "bills":
                        Data.BILLS.add(SyncMapping.jsonToBill(p));
                        break;
                    case "reminders": {
                        Data.Reminder rem = SyncMapping.jsonToReminder(p);
                        rem.uid = com.home.assistant.data.friend.FriendUid.resolve(rem.uid, r.clientId);
                        Data.REMINDERS.add(rem);
                        break;
                    }
                    case "contracts": {
                        Data.Doc d = SyncMapping.jsonToDoc(p);
                        d.file = localFiles.containsKey(d.id) ? localFiles.get(d.id) : "";
                        Data.CONTRACTS.add(d);
                        break;
                    }
                    case "certs": {
                        Data.Doc d = SyncMapping.jsonToDoc(p);
                        d.file = localFiles.containsKey(d.id) ? localFiles.get(d.id) : "";
                        Data.CERTS.add(d);
                        break;
                    }
                    case "welfare_cards":
                        Data.WELFARE.add(SyncMapping.jsonToWelfare(p));
                        break;
                    case "property":
                        Data.PROPERTY.name = p.optString("name", Data.PROPERTY.name);
                        Data.PROPERTY.room = p.optString("room", Data.PROPERTY.room);
                        Data.PROPERTY.area = p.optString("area", Data.PROPERTY.area);
                        Data.PROPERTY.layout = p.optString("layout", Data.PROPERTY.layout);
                        Data.PROPERTY.address = p.optString("address", Data.PROPERTY.address);
                        Data.PROPERTY.updatedAtMs = p.optLong("updatedAt", Data.PROPERTY.updatedAtMs);
                        break;
                    default:
                        break;
                }
            } catch (Exception ignore) {
                // 单条坏数据不拖垮整次同步
            }
        }
        writeTombstones(tombstones);
    }

    /* ---------------- 内部 ---------------- */

    private FriendRecord rec(String category, String cloudId, String clientId, long at, Map<String, Object> payload) {
        FriendRecord r = new FriendRecord(category, cloudId, clientId, at);
        r.deviceId = deviceId;
        r.payload = payload;
        return r;
    }

    private void rememberLocalFiles() {
        localFiles.clear();
        for (Data.Doc d : Data.CONTRACTS) {
            if (d.id != null && d.file != null && !d.file.isEmpty()) {
                localFiles.put(d.id, d.file);
            }
        }
        for (Data.Doc d : Data.CERTS) {
            if (d.id != null && d.file != null && !d.file.isEmpty()) {
                localFiles.put(d.id, d.file);
            }
        }
        for (Data.Note n : Data.NOTES) {
            for (Data.Doc d : n.attachments) {
                if (d.id != null && d.file != null && !d.file.isEmpty()) {
                    localFiles.put(d.id, d.file);
                }
            }
        }
    }

    private void restoreFiles(List<Data.Doc> docs) {
        if (docs == null) {
            return;
        }
        for (Data.Doc d : docs) {
            if (d.id != null && localFiles.containsKey(d.id)) {
                d.file = localFiles.get(d.id);
            } else if (d.file != null && !d.file.isEmpty() && !localFiles.containsKey(d.id)) {
                d.file = "";
            }
        }
    }

    private void writeTombstones(List<FriendRecord> tombstones) {
        JSONArray arr = new JSONArray();
        for (FriendRecord t : tombstones) {
            try {
                JSONObject o = new JSONObject();
                o.put("category", t.category == null ? "" : t.category);
                o.put("clientId", t.clientId == null ? "" : t.clientId);
                o.put("cloudId", t.cloudId == null || t.cloudId.isEmpty() ? JSONObject.NULL : t.cloudId);
                o.put("at", t.deletedAtMs);
                arr.put(o);
            } catch (Exception ignore) {
            }
        }
        SyncTombstones.replaceAll(ctx, arr);
    }

    /** payload 里的 file 一律不带（P1 不带文件）。 */
    @SuppressWarnings("unchecked")
    private void blankFiles(Object attachments) {
        if (!(attachments instanceof List)) {
            return;
        }
        for (Object o : (List<Object>) attachments) {
            if (o instanceof Map) {
                ((Map<String, Object>) o).put("file", "");
            }
        }
    }

    private static String optNull(JSONObject o, String key) {
        return o.isNull(key) ? "" : o.optString(key, "");
    }

    /* ---------------- JSON ↔ Map ---------------- */

    static Map<String, Object> plain(JSONObject o) {
        Map<String, Object> m = new LinkedHashMap<>();
        Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            m.put(k, plainValue(o.opt(k)));
        }
        return m;
    }

    private static Object plainValue(Object v) {
        if (v instanceof JSONObject) {
            return plain((JSONObject) v);
        }
        if (v instanceof JSONArray) {
            List<Object> l = new ArrayList<>();
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) {
                l.add(plainValue(a.opt(i)));
            }
            return l;
        }
        if (v == JSONObject.NULL) {
            return null;
        }
        return v;
    }

    static JSONObject json(Map<String, Object> m) {
        JSONObject o = new JSONObject();
        if (m == null) {
            return o;
        }
        for (Map.Entry<String, Object> e : m.entrySet()) {
            try {
                o.put(e.getKey(), jsonValue(e.getValue()));
            } catch (Exception ignore) {
            }
        }
        return o;
    }

    private static Object jsonValue(Object v) {
        if (v instanceof Map) {
            return json(FJson.asObj(v));
        }
        if (v instanceof List) {
            JSONArray a = new JSONArray();
            for (Object o : (List<?>) v) {
                a.put(jsonValue(o));
            }
            return a;
        }
        return v;
    }
}
