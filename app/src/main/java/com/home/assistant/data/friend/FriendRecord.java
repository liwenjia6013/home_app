package com.home.assistant.data.friend;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 好友同步的记录信封：8 类记录统一用「类别 + 身份 + 时间戳 + 业务字段」表示，
 * 业务字段原样放在 payload（复用云同步 SyncMapping 的字段名）。
 *
 * 身份：cloudId 优先，其次 clientId（成员=姓名、备忘=uid、合同/证件=Doc.id、提醒=id:标题、福利卡=姓名）。
 * deviceId 是本版本内容的写入方，用于 updatedAt 相等时的稳定裁决（两端用同一字典序规则收敛）。
 */
public final class FriendRecord {
    public String category = "";
    public String cloudId = "";
    public String clientId = "";
    public String deviceId = "";
    public long updatedAtMs;
    /** >0 表示这是一条删除墓碑（deletedAt）。 */
    public long deletedAtMs;
    public Map<String, Object> payload;

    public FriendRecord() {
    }

    public FriendRecord(String category, String cloudId, String clientId, long updatedAtMs) {
        this.category = category == null ? "" : category;
        this.cloudId = cloudId == null ? "" : cloudId;
        this.clientId = clientId == null ? "" : clientId;
        this.updatedAtMs = updatedAtMs;
    }

    public boolean deleted() {
        return deletedAtMs > 0;
    }

    /** 主身份键：cloudId 优先，其次 clientId。 */
    public String identity() {
        if (cloudId != null && !cloudId.isEmpty()) {
            return "c:" + cloudId;
        }
        return "l:" + (clientId == null ? "" : clientId);
    }

    /** 这条记录可被哪些身份键命中（cloudId 与 clientId 都算，解决一端已上云一段没上云的匹配）。 */
    public Set<String> keys() {
        Set<String> s = new LinkedHashSet<>();
        if (cloudId != null && !cloudId.isEmpty()) {
            s.add("c:" + cloudId);
        }
        if (clientId != null && !clientId.isEmpty()) {
            s.add("l:" + clientId);
        }
        return s;
    }

    public String payloadStr(String key) {
        return FJson.str(payload, key);
    }

    public FriendRecord copy() {
        FriendRecord r = new FriendRecord(category, cloudId, clientId, updatedAtMs);
        r.deviceId = deviceId;
        r.deletedAtMs = deletedAtMs;
        r.payload = payload;
        return r;
    }

    public Map<String, Object> toWire() {
        Map<String, Object> m = FJson.obj(
                "category", category,
                "cloudId", cloudId,
                "clientId", clientId,
                "deviceId", deviceId,
                "updatedAt", updatedAtMs);
        if (deletedAtMs > 0) {
            m.put("deletedAt", deletedAtMs);
        }
        if (payload != null && !payload.isEmpty()) {
            m.put("payload", payload);
        }
        return m;
    }

    public static FriendRecord fromWire(Map<String, Object> m) {
        FriendRecord r = new FriendRecord(
                FJson.str(m, "category"),
                FJson.str(m, "cloudId"),
                FJson.str(m, "clientId"),
                FJson.num(m, "updatedAt"));
        r.deviceId = FJson.str(m, "deviceId");
        r.deletedAtMs = FJson.num(m, "deletedAt");
        Object p = m.get("payload");
        r.payload = p instanceof Map ? FJson.asObj(p) : null;
        return r;
    }

    @Override
    public String toString() {
        return category + "/" + identity() + " @" + updatedAtMs + (deleted() ? " (del " + deletedAtMs + ")" : "");
    }
}
