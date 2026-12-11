package com.home.assistant.data.friend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 8 类记录的双向合并与冲突裁决（纯 JDK，可单机直测）。
 *
 * 规则（需求 §6.5）：
 * - updatedAtMs 大者胜；相等时 deviceId 字典序大者胜（两端同一规则 → 收敛）；
 * - 墓碑 deletedAt 新于记录 updatedAt 则删除，相等也删除（删除优先）；
 * - 墓碑比记录旧说明记录在删除后又重建过，墓碑作废；
 * - 对端时间戳超前本机 5 分钟按本机当前时间处理，避免未来时间永久压制。
 */
public final class FriendMerge {
    public static final long SKEW_LIMIT_MS = 5 * 60 * 1000L;

    private FriendMerge() {
    }

    /** 一轮合并的统计，直接用于清单页的「发送/接收/冲突」。 */
    public static final class Stats {
        public int localWon;
        public int remoteWon;
        public int conflicts;
        public int deleted;
        public int futureClamped;
        /** S39.1：同名合并的成员名单（去重、按发现顺序），供 preview 显示合并计数与名单。 */
        public final List<String> mergedMembers = new ArrayList<>();

        public Map<String, Object> toWire() {
            return FJson.obj("localWon", localWon, "remoteWon", remoteWon, "conflicts", conflicts,
                    "deleted", deleted, "futureClamped", futureClamped,
                    "mergedMembers", new ArrayList<Object>(mergedMembers));
        }
    }

    public static final class Result {
        public final List<FriendRecord> records = new ArrayList<>();
        public final List<FriendRecord> tombstones = new ArrayList<>();
        public final Stats stats = new Stats();
    }

    public static Result merge(List<FriendRecord> local, List<FriendRecord> localTombstones,
                               List<FriendRecord> remote, List<FriendRecord> remoteTombstones,
                               String localDeviceId, long nowMs) {
        Result out = new Result();
        long skewEdge = nowMs + SKEW_LIMIT_MS;

        // 本机记录统一打上本机 deviceId（本机持有的这一版由本机负责）
        List<FriendRecord> locals = new ArrayList<>();
        for (FriendRecord r : nullSafe(local)) {
            if (r == null || r.deleted()) {
                continue;
            }
            FriendRecord c = r.copy();
            if (c.deviceId == null || c.deviceId.isEmpty()) {
                c.deviceId = localDeviceId;
            }
            locals.add(c);
        }

        List<FriendRecord> merged = new ArrayList<>(locals);
        for (FriendRecord raw : nullSafe(remote)) {
            if (raw == null) {
                continue;
            }
            FriendRecord incoming = raw.copy();
            // 时钟偏移：对端未来时间按本机当前处理
            if (incoming.updatedAtMs > skewEdge) {
                incoming.updatedAtMs = nowMs;
                out.stats.futureClamped++;
            }
            if (incoming.deletedAtMs > 0) {
                if (incoming.deletedAtMs > skewEdge) {
                    incoming.deletedAtMs = nowMs;
                    out.stats.futureClamped++;
                }
                FriendRecord t = new FriendRecord(incoming.category, incoming.cloudId, incoming.clientId, 0);
                t.deviceId = incoming.deviceId;
                t.deletedAtMs = incoming.deletedAtMs;
                mergeTombstone(out, t);
                continue;
            }
            FriendRecord match = find(locals, incoming);
            if (match == null) {
                merged.add(incoming);
                out.stats.remoteWon++;
                continue;
            }
            adoptIdentity(incoming, match);
            if ("members".equals(incoming.category)) {
                addMember(out.stats, match, incoming);
            }
            if (pickRemote(match, incoming, localDeviceId)) {
                replace(merged, match, incoming);
                out.stats.remoteWon++;
                if (match.updatedAtMs != incoming.updatedAtMs
                        || !equalDevice(match.deviceId, incoming.deviceId)) {
                    out.stats.conflicts++;
                }
            } else {
                out.stats.localWon++;
            }
        }

        // 墓碑合并：按身份取最大 deletedAt
        for (FriendRecord t : nullSafe(localTombstones)) {
            if (t != null) {
                mergeTombstone(out, t);
            }
        }
        for (FriendRecord raw : nullSafe(remoteTombstones)) {
            if (raw == null || raw.deletedAtMs <= 0) {
                continue;
            }
            FriendRecord t = raw.copy();
            if (t.deletedAtMs > skewEdge) {
                t.deletedAtMs = nowMs;
                out.stats.futureClamped++;
            }
            FriendRecord match = findLocalTombstone(locals, t);
            if (match != null) {
                adoptIdentity(t, match);
            }
            mergeTombstone(out, t);
        }

        // 墓碑裁决
        List<FriendRecord> alive = new ArrayList<>();
        for (FriendRecord r : merged) {
            FriendRecord tomb = findTombstone(out.tombstones, r);
            if (tomb != null && tomb.deletedAtMs >= r.updatedAtMs) {
                out.stats.deleted++;
                continue;
            }
            if (tomb != null) {
                out.tombstones.remove(tomb); // 记录在删除后重建过，墓碑作废
            }
            alive.add(r);
        }
        out.records.addAll(dedupe(alive));
        return out;
    }

    /* ---------------- 裁决 ---------------- */

    /** true = 对端版本胜。时间戳相等时 deviceId 大者胜（同一 deviceId 视为同一版本，保留本机）。 */
    static boolean pickRemote(FriendRecord local, FriendRecord remote, String localDeviceId) {
        if (remote.updatedAtMs != local.updatedAtMs) {
            return remote.updatedAtMs > local.updatedAtMs;
        }
        String ld = local.deviceId == null ? localDeviceId : local.deviceId;
        String rd = remote.deviceId;
        if (ld == null) {
            ld = "";
        }
        if (rd == null) {
            rd = "";
        }
        return rd.compareTo(ld) > 0;
    }

    private static boolean equalDevice(String a, String b) {
        return a != null && a.equals(b);
    }

    private static void adoptIdentity(FriendRecord incoming, FriendRecord match) {
        if ((incoming.cloudId == null || incoming.cloudId.isEmpty())
                && match.cloudId != null && !match.cloudId.isEmpty()) {
            incoming.cloudId = match.cloudId;
        }
        if ((incoming.clientId == null || incoming.clientId.isEmpty())
                && match.clientId != null && !match.clientId.isEmpty()) {
            incoming.clientId = match.clientId;
        }
    }

    private static void replace(List<FriendRecord> list, FriendRecord old, FriendRecord now) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == old) {
                list.set(i, now);
                return;
            }
        }
        list.add(now);
    }

    private static void mergeTombstone(Result out, FriendRecord t) {
        for (int i = 0; i < out.tombstones.size(); i++) {
            FriendRecord has = out.tombstones.get(i);
            if (sameIdentity(has, t)) {
                if (t.deletedAtMs > has.deletedAtMs) {
                    out.tombstones.set(i, t);
                }
                return;
            }
        }
        out.tombstones.add(t);
    }

    private static boolean sameIdentity(FriendRecord a, FriendRecord b) {
        if (!eq(a.category, b.category)) {
            return false;
        }
        if (!empty(a.cloudId) && a.cloudId.equals(b.cloudId)) {
            return true;
        }
        return !empty(a.clientId) && a.clientId.equals(b.clientId);
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static boolean empty(String s) {
        return s == null || s.isEmpty();
    }

    /** 找本机同身份记录：先按 cloudId/clientId；对端没有任何身份时才按 title/name 回退。 */
    static FriendRecord find(List<FriendRecord> locals, FriendRecord remote) {
        for (FriendRecord l : locals) {
            if (!eq(l.category, remote.category)) {
                continue;
            }
            if (sameIdentity(l, remote)) {
                return l;
            }
        }
        if (!empty(remote.cloudId) || !empty(remote.clientId)) {
            return null;
        }
        // S39.2：提醒不再用 id/title 兜底；无 identity 的一律按新增
        if ("reminders".equals(remote.category)) {
            return null;
        }
        String title = titleOf(remote);
        if (title.isEmpty()) {
            return null;
        }
        for (FriendRecord l : locals) {
            if (eq(l.category, remote.category) && title.equals(titleOf(l))) {
                return l;
            }
        }
        return null;
    }

    private static FriendRecord findLocalTombstone(List<FriendRecord> locals, FriendRecord tomb) {
        if (empty(tomb.clientId) && empty(tomb.cloudId)) {
            return null;
        }
        for (FriendRecord l : locals) {
            if (eq(l.category, tomb.category) && sameIdentity(l, tomb)) {
                return l;
            }
        }
        return null;
    }

    private static FriendRecord findTombstone(List<FriendRecord> tombstones, FriendRecord r) {
        for (FriendRecord t : tombstones) {
            if (eq(t.category, r.category) && sameIdentity(r, t)) {
                return t;
            }
        }
        return null;
    }

    private static void addMember(Stats stats, FriendRecord local, FriendRecord remote) {
        String name = !empty(local.clientId) ? local.clientId : titleOf(remote);
        if (!name.isEmpty() && !stats.mergedMembers.contains(name)) {
            stats.mergedMembers.add(name);
        }
    }

    /** S39.1：按姓名（trim + 全角空格归一）找两端同名成员，返回合并名单。 */
    public static List<String> memberMerges(List<FriendRecord> local, List<FriendRecord> remote) {
        List<String> out = new ArrayList<>();
        java.util.Set<String> localNames = new java.util.HashSet<>();
        for (FriendRecord l : nullSafe(local)) {
            if ("members".equals(l.category)) {
                String n = !empty(l.clientId) ? l.clientId : titleOf(l);
                if (!n.isEmpty()) {
                    localNames.add(n);
                }
            }
        }
        for (FriendRecord r : nullSafe(remote)) {
            if (!"members".equals(r.category)) {
                continue;
            }
            String n = !empty(r.clientId) ? r.clientId : titleOf(r);
            if (!n.isEmpty() && localNames.contains(n) && !out.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }

    private static String titleOf(FriendRecord r) {
        if (r.payload == null) {
            return "";
        }
        String t = FJson.str(r.payload, "title");
        if (!t.isEmpty()) {
            return t;
        }
        return FJson.str(r.payload, "name");
    }

    private static List<FriendRecord> dedupe(List<FriendRecord> in) {
        List<FriendRecord> out = new ArrayList<>();
        for (FriendRecord r : in) {
            FriendRecord owner = null;
            for (FriendRecord o : out) {
                if (eq(o.category, r.category) && sameIdentity(o, r)) {
                    owner = o;
                    break;
                }
            }
            if (owner == null) {
                out.add(r);
            }
        }
        return out;
    }

    private static List<FriendRecord> nullSafe(List<FriendRecord> l) {
        return l == null ? new ArrayList<>() : l;
    }

    /** 清单预览：按本机 vs 对端身份表估算「发送/接收/冲突」。 */
    public static Map<String, Object> preview(List<FriendRecord> local, List<FriendRecord> remote,
                                              String localDeviceId) {
        int send = 0;
        int receive = 0;
        int conflicts = 0;
        Map<String, FriendRecord> byKey = new LinkedHashMap<>();
        for (FriendRecord l : nullSafe(local)) {
            for (String k : l.keys()) {
                byKey.put(l.category + "|" + k, l);
            }
        }
        java.util.Set<FriendRecord> matched = new java.util.HashSet<>();
        for (FriendRecord r : nullSafe(remote)) {
            FriendRecord hit = null;
            for (String k : r.keys()) {
                hit = byKey.get(r.category + "|" + k);
                if (hit != null) {
                    break;
                }
            }
            if (hit == null) {
                receive++;
            } else {
                matched.add(hit);
                if (pickRemote(hit, r, localDeviceId)) {
                    receive++;
                    conflicts++;
                }
            }
        }
        for (FriendRecord l : nullSafe(local)) {
            if (!matched.contains(l)) {
                send++;
            }
        }
        Map<String, Object> out = FJson.obj("send", send, "receive", receive, "conflicts", conflicts);
        out.put("memberMerges", new ArrayList<Object>(memberMerges(local, remote)));
        return out;
    }
}
