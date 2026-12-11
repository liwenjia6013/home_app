package com.home.assistant.data.sync;

import com.home.assistant.data.friend.FJson;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 坏记录退避表（纯 JDK，可单机脚本直测）：云端对同一条记录持续报错时，
 * 记录失败次数与原因，连续失败达到 {@link #MAX_FAILS} 次后不再每轮全量重推，
 * 并在同步结果详情里提示用户处理（改数据或删除）。
 *
 * 键 = "类别|身份"（身份优先 clientId，其次 cloudId/id）；持久化在 SyncPrefs 里。
 */
public final class SyncQuarantine {
    public static final int MAX_FAILS = 3;

    public static final class Entry {
        public int fails;
        public String reason = "";
    }

    private final Map<String, Entry> map = new LinkedHashMap<>();

    public static SyncQuarantine parse(String json) {
        SyncQuarantine q = new SyncQuarantine();
        if (json == null || json.isEmpty()) {
            return q;
        }
        try {
            Map<String, Object> root = FJson.asObj(FJson.parse(json));
            Map<String, Object> items = FJson.asObj(root.get("items"));
            for (Map.Entry<String, Object> e : items.entrySet()) {
                Map<String, Object> v = FJson.asObj(e.getValue());
                Entry entry = new Entry();
                entry.fails = (int) FJson.num(v, "fails");
                entry.reason = FJson.str(v, "reason");
                q.map.put(e.getKey(), entry);
            }
        } catch (Exception ignore) {
            // 坏 JSON 当作空表，不影响同步主流程
        }
        return q;
    }

    public String toJson() {
        Map<String, Object> items = new LinkedHashMap<>();
        for (Map.Entry<String, Entry> e : map.entrySet()) {
            items.put(e.getKey(), FJson.obj("fails", e.getValue().fails, "reason", e.getValue().reason));
        }
        return FJson.write(FJson.obj("items", items));
    }

    public static String key(String category, String identity) {
        return (category == null ? "" : category) + "|" + (identity == null ? "" : identity);
    }

    /** 连续失败达到上限：本轮跳过这条，避免日志与流量噪声。 */
    public boolean skip(String category, String identity) {
        Entry e = map.get(key(category, identity));
        return e != null && e.fails >= MAX_FAILS;
    }

    public void record(String category, String identity, String reason) {
        String k = key(category, identity);
        Entry e = map.get(k);
        if (e == null) {
            e = new Entry();
            map.put(k, e);
        }
        e.fails++;
        if (reason != null && !reason.isEmpty()) {
            e.reason = reason;
        }
    }

    public void recordKey(String key, String reason) {
        if (key == null || key.isEmpty()) {
            return;
        }
        int idx = key.indexOf('|');
        if (idx < 0) {
            return;
        }
        record(key.substring(0, idx), key.substring(idx + 1), reason);
    }

    public void clear(String category, String identity) {
        map.remove(key(category, identity));
    }

    public void clearKey(String key) {
        map.remove(key);
    }

    public void clearAll() {
        map.clear();
    }

    public int fails(String category, String identity) {
        Entry e = map.get(key(category, identity));
        return e == null ? 0 : e.fails;
    }

    public int size() {
        return map.size();
    }

    public Map<String, Entry> entries() {
        return map;
    }
}
