package com.home.assistant.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 同步引擎：push（本机变更 + 墓碑）→ pull（云端 upsert/deleted）→ 冲突解决 → 游标 → 文件 sha256 映射。
 * 在后台线程执行，结果回主线程。
 */
public final class SyncEngine {
    public interface Callback {
        void onResult(boolean ok, String message);
    }

    /** 同步类别键（与云端 catalog.py CATEGORIES key 一致；settings 只同步 upcomingMode）。 */
    public static final String[] CATEGORIES = {
            "members", "notes", "bills", "reminders", "contracts", "certs", "welfare_cards",
            "property"
    };
    // 昵称（me.name）与本机设置（settings，含 upcomingMode）都不同步：本机偏好不该被另一台设备/云端覆盖。

    private SyncEngine() {
    }

    /** 登录并保存 token/账号。 */
    public static void login(final Context c, final String server, final String username,
                             final String password, final Callback cb) {
        new Thread(() -> {
            try {
                String token = SyncClient.login(server, username, password);
                if (token == null || token.isEmpty()) {
                    post(cb, false, "登录失败：服务器未返回 token");
                    return;
                }
                SyncPrefs.setServer(c, server);
                SyncPrefs.setToken(c, token);
                SyncPrefs.setUsername(c, username);
                post(cb, true, "登录成功");
            } catch (Exception e) {
                post(cb, false, "登录失败：" + friendly(e));
            }
        }).start();
    }

    public static void logout(Context c) {
        SyncPrefs.logout(c);
    }

    /** 全量同步（后台线程）。 */
    public static void sync(final Context c, final Callback cb) {
        new Thread(() -> {
            try {
                if (FriendSyncManager.active()) {
                    post(cb, false, "好友同步进行中，等它结束再同步云端");
                    return;
                }
                String server = SyncPrefs.server(c);
                String token = SyncPrefs.token(c);
                if (server.isEmpty() || token.isEmpty()) {
                    post(cb, false, "未登录，请先配置服务器并登录");
                    return;
                }
                String msg = doSync(c, server, token);
                post(cb, true, msg);
            } catch (SyncClient.SyncException e) {
                if (e.code == 401) {
                    post(cb, false, "登录已失效，请重新登录");
                } else {
                    post(cb, false, "同步失败：" + e.getMessage());
                }
            } catch (Exception e) {
                post(cb, false, "同步失败：" + friendly(e));
            }
        }).start();
    }

    private static String doSync(Context c, String server, String token) throws Exception {
        // 1. push
        JSONObject pushBody = new JSONObject();
        JSONObject pushCats = new JSONObject();
        // 本轮发送的墓碑清单（类别 + clientId + at）：只有 2xx 且 deleted 全部成功才清
        java.util.List<Object[]> sentTombstones = new java.util.ArrayList<>();
        // 本轮推送过的记录身份：成功则清退避计数，失败则累计
        java.util.List<String[]> pushedKeys = new java.util.ArrayList<>();
        com.home.assistant.data.sync.SyncQuarantine quarantine =
                com.home.assistant.data.sync.SyncQuarantine.parse(SyncPrefs.quarantine(c));
        com.home.assistant.data.sync.SyncPushOutcome outcome =
                new com.home.assistant.data.sync.SyncPushOutcome();
        SyncPrefs.ensureCursorVersion(c);  // 旧时间戳游标一次性作废（游标语义已改为服务端 seq）
        for (String cat : CATEGORIES) {
            if (!SyncPrefs.enabled(c, cat)) {
                continue;
            }
            JSONObject catPayload = buildPush(c, cat, sentTombstones, quarantine, pushedKeys);
            if (catPayload != null) {
                pushCats.put(cat, catPayload);
            }
        }
        if (pushCats.length() > 0) {
            JSONObject pushResp;
            try {
                pushResp = SyncClient.push(server, token, new JSONObject().put("categories", pushCats));
            } catch (SyncClient.SyncException e) {
                // 云侧契约：delete 失败返回 409 + code:1003，原因在 data.errors[].reason。
                // 墓碑一律保留；能解析到 body 就把失败明细落库并在页面上可见。
                boolean hadTombstones = !sentTombstones.isEmpty();
                com.home.assistant.data.sync.SyncPushOutcome fail =
                        com.home.assistant.data.sync.SyncPushOutcome.fromHttpFailure(e.code,
                                e.body == null ? null : FriendSyncAdapter.plain(e.body), hadTombstones);
                if (fail.errorsCount > 0 || fail.hasDeleteError()) {
                    SyncPrefs.setPushErrors(c,
                            com.home.assistant.data.friend.FJson.write(fail.toJson()),
                            fail.errorsCount, System.currentTimeMillis());
                }
                if (fail.hasDeleteError() && e.code >= 400 && e.code < 500) {
                    String reason = fail.deleteReason();
                    throw new SyncClient.SyncException(
                            reason.isEmpty() ? "删除未同步，稍后重试" : "删除未同步，稍后重试 · " + reason,
                            e.code, e.body);
                }
                throw e;
            }
            outcome = com.home.assistant.data.sync.SyncPushOutcome.parse(
                    FriendSyncAdapter.plain(pushResp));
            applyPush(c, pushResp);
            // 退避记账：本轮失败过的记录累加次数，成功的清掉
            java.util.Set<String> failed = new java.util.HashSet<>(outcome.failureKeys());
            for (String[] k : pushedKeys) {
                String key = com.home.assistant.data.sync.SyncQuarantine.key(k[0], k[1]);
                if (failed.contains(key)) {
                    quarantine.recordKey(key, outcome.reasonFor(key));
                } else {
                    quarantine.clearKey(key);
                }
            }
            SyncPrefs.setQuarantine(c, quarantine.toJson());
            SyncPrefs.setPushErrors(c,
                    com.home.assistant.data.friend.FJson.write(outcome.toJson()),
                    outcome.errorsCount, System.currentTimeMillis());
            // 墓碑：只有 2xx 且没有任何 delete 相关错误才清
            if (outcome.canClearTombstones()) {
                for (Object[] t : sentTombstones) {
                    SyncTombstones.clear(c, (String) t[0], (String) t[1], (Long) t[2]);
                }
            }
        } else {
            SyncPrefs.setPushErrors(c, "", 0, System.currentTimeMillis());
        }

        // 2. pull
        JSONObject pullBody = new JSONObject();
        JSONObject pullCats = new JSONObject();
        for (String cat : CATEGORIES) {
            if (!SyncPrefs.enabled(c, cat)) {
                continue;
            }
            pullCats.put(cat, new JSONObject().put("since", SyncPrefs.cursor(c, cat)));
        }
        if (pullCats.length() > 0) {
            JSONObject pullResp = SyncClient.pull(server, token, new JSONObject().put("categories", pullCats));
            applyPull(c, pullResp);
        }

        // 3. 落盘
        Store.save(c);
        SyncPrefs.setLastSyncAt(c, System.currentTimeMillis());
        return outcome.message();
    }

    /* ---------------- push ---------------- */

    private static JSONObject buildPush(Context c, String cat, java.util.List<Object[]> sentTombstones,
                                       com.home.assistant.data.sync.SyncQuarantine quarantine,
                                       java.util.List<String[]> pushedKeys) throws Exception {
        JSONObject payload = new JSONObject();
        JSONArray upsert = new JSONArray();
        switch (cat) {
            case "members":
                for (Data.Member m : Data.MEMBERS) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, SyncMapping.memberToJson(m), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "notes":
                for (Data.Note n : Data.NOTES) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, SyncMapping.noteToJson(n), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "bills":
                for (Data.Bill b : Data.BILLS) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, SyncMapping.billToJson(b), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "reminders":
                for (Data.Reminder r : Data.REMINDERS) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, SyncMapping.reminderToJson(r), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "contracts":
                for (Data.Doc d : Data.CONTRACTS) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, docWithHash(c, d), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "certs":
                for (Data.Doc d : Data.CERTS) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, docWithHash(c, d), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "welfare_cards":
                for (Data.WelfareCard w : Data.WELFARE) {
                if (true) {  // 游标改为服务端 seq（与本地时间戳不可比）：推全部，服务端按 updated_at 去重
                        pushRecord(upsert, SyncMapping.welfareToJson(w), cat, quarantine, pushedKeys);
                    }
                }
                break;
            case "property":
                // 同上一律推全量（服务端按 updated_at 去重）；property 只有一条
                pushRecord(upsert, SyncMapping.propertyToJson(), cat, quarantine, pushedKeys);
                break;
            default:
                return null;
        }
        JSONArray deleted = buildDeleted(c, cat, sentTombstones);
        if (upsert.length() == 0 && deleted.length() == 0) {
            return null;
        }
        payload.put("upsert", upsert);
        payload.put("deleted", deleted);
        return payload;
    }

    /** 推一条记录；连续失败达上限的先跳过，避免每轮全量重推坏记录。 */
    private static void pushRecord(JSONArray upsert, JSONObject o, String cat,
                                   com.home.assistant.data.sync.SyncQuarantine quarantine,
                                   java.util.List<String[]> pushedKeys) throws Exception {
        String cid = o.optString("clientId", "");
        if (cid.isEmpty()) {
            cid = o.optString("id", "");
        }
        if (cid.isEmpty()) {
            cid = "property";
        }
        if (quarantine.skip(cat, cid)) {
            return;
        }
        pushedKeys.add(new String[]{cat, cid});
        upsert.put(o);
    }

    private static JSONObject docWithHash(Context c, Data.Doc d) throws Exception {
        JSONObject o = SyncMapping.docToJson(d);
        if (d.file != null && !d.file.isEmpty()) {
            String hash = SyncPrefs.fileHash(c, d.file);
            if (hash.isEmpty()) {
                // 无映射：上传文件拿 sha256，存映射；file 字段传 sha256
                File f = FileBox.file(c, d.file);
                if (f != null && f.isFile()) {
                    hash = SyncClient.uploadFile(SyncPrefs.server(c), SyncPrefs.token(c), f, d.name);
                    if (!hash.isEmpty()) {
                        SyncPrefs.setFileHash(c, d.file, hash);
                    }
                }
            }
            if (!hash.isEmpty()) {
                o.put("file", hash);
            }
        }
        return o;
    }

    private static JSONArray buildDeleted(Context c, String cat, java.util.List<Object[]> sentTombstones) {
        JSONArray out = new JSONArray();
        JSONArray pending = SyncTombstones.pending(c);
        for (int i = 0; i < pending.length(); i++) {
            JSONObject t = pending.optJSONObject(i);
            if (t == null || !cat.equals(t.optString("category"))) {
                continue;
            }
            JSONObject del = new JSONObject();
            try {
                del.put("clientId", t.optString("clientId"));
                if (!t.isNull("cloudId")) {
                    del.put("cloudId", t.optString("cloudId"));
                }
            } catch (Exception ignore) {
            }
            out.put(del);
            // 记下本轮发送的墓碑（类别 + clientId + at），push 成功后按此清
            sentTombstones.add(new Object[]{cat, t.optString("clientId"), t.optLong("at", 0)});
        }
        return out;
    }

    private static void applyPush(Context c, JSONObject resp) {
        JSONObject data = resp == null ? null : resp.optJSONObject("data");
        JSONObject cats = data == null ? null : data.optJSONObject("categories");
        if (cats == null) {
            return;
        }
        java.util.Iterator<String> it = cats.keys();
        while (it.hasNext()) {
            String cat = it.next();
            JSONObject catResp = cats.optJSONObject(cat);
            if (catResp == null) {
                continue;
            }
            JSONArray upserts = catResp.optJSONArray("upsert");
            applyPushUpserts(c, cat, upserts);
        }
    }

    private static void applyPushUpserts(Context c, String cat, JSONArray upserts) {
        if (upserts == null) {
            return;
        }
        for (int i = 0; i < upserts.length(); i++) {
            JSONObject r = upserts.optJSONObject(i);
            if (r == null) {
                continue;
            }
            if ("conflict".equals(r.optString("status"))) {
                // 云端新（或相等云端优先）：采纳云端值
                JSONObject d = r.optJSONObject("data");
                if (d != null) {
                    applyRemoteRecord(c, cat, d);
                }
            }
            // accepted：reminder 的 cloudId 由 pull 统一回填（push 响应无法按顺序精确对应）
        }
    }

    /* ---------------- pull ---------------- */

    private static void applyPull(Context c, JSONObject resp) {
        JSONObject data = resp == null ? null : resp.optJSONObject("data");
        JSONObject cats = data == null ? null : data.optJSONObject("categories");
        if (cats == null) {
            return;
        }
        java.util.Iterator<String> it = cats.keys();
        while (it.hasNext()) {
            String cat = it.next();
            JSONObject catResp = cats.optJSONObject(cat);
            if (catResp == null) {
                continue;
            }
            JSONArray upserts = catResp.optJSONArray("upsert");
            if (upserts != null) {
                for (int i = 0; i < upserts.length(); i++) {
                    JSONObject rec = upserts.optJSONObject(i);
                    if (rec != null) {
                        applyRemoteRecord(c, cat, rec);
                    }
                }
            }
            JSONArray deleteds = catResp.optJSONArray("deleted");
            if (deleteds != null) {
                for (int i = 0; i < deleteds.length(); i++) {
                    JSONObject rec = deleteds.optJSONObject(i);
                    if (rec != null) {
                        applyRemoteDelete(c, cat, rec);
                    }
                }
            }
            long cursor = catResp.optLong("cursor", 0);
            if (cursor > SyncPrefs.cursor(c, cat)) {
                SyncPrefs.setCursor(c, cat, cursor);
            }
        }
    }

    /** 云端记录应用本机：cloudId 优先匹配（稳定身份，改名不变），无 cloudId 才用 clientId；云端 updatedAt 新才覆盖（相等云端优先）。 */
    private static void applyRemoteRecord(Context c, String cat, JSONObject rec) {
        long remoteAt = rec.optLong("updatedAt", 0);
        switch (cat) {
            case "members": {
                String cloudId = rec.optString("cloudId", "");
                String clientId = rec.optString("clientId", rec.optString("name", ""));
                Data.Member local = findMemberByCloudId(cloudId);
                if (local == null) {
                    local = findMember(clientId);
                }
                if (local == null) {
                    Data.MEMBERS.add(SyncMapping.jsonToMember(rec));
                } else if (remoteAt >= local.updatedAtMs) {
                    // 传入本机记录做字段级保护：远端 medical 为 null/缺失时保留本机病史
                    int at = Data.MEMBERS.indexOf(local);
                    Data.MEMBERS.set(at, SyncMapping.jsonToMember(rec, local));
                } else if (!cloudId.isEmpty() && local.cloudId == null) {
                    local.cloudId = cloudId;
                }
                break;
            }
            case "notes": {
                String cloudId = rec.optString("cloudId", "");
                String clientId = rec.optString("clientId", "");
                Data.Note local = findNoteByCloudId(cloudId);
                if (local == null) {
                    local = findNote(clientId);
                }
                if (local == null) {
                    Data.NOTES.add(SyncMapping.jsonToNote(rec));
                } else if (remoteAt >= local.updatedAtMs) {
                    Data.Note updated = SyncMapping.jsonToNote(rec);
                    // 保留本机稳定 uid（uid 永不改变；线上旧记录的 clientId 是旧 title，不能覆盖本机 uid）
                    if (local.uid != null && !local.uid.isEmpty()) {
                        updated.uid = local.uid;
                    }
                    Data.NOTES.set(Data.NOTES.indexOf(local), updated);
                } else if (!cloudId.isEmpty() && local.cloudId == null) {
                    local.cloudId = cloudId;
                }
                break;
            }
            case "bills": {
                String cloudId = rec.optString("cloudId", "");
                String clientId = rec.optString("clientId", rec.optString("name", ""));
                Data.Bill local = findBillByCloudId(cloudId);
                if (local == null) {
                    local = findBill(clientId);
                }
                if (local == null) {
                    Data.BILLS.add(SyncMapping.jsonToBill(rec));
                } else if (remoteAt >= local.updatedAtMs) {
                    Data.BILLS.set(Data.BILLS.indexOf(local), SyncMapping.jsonToBill(rec));
                } else if (!cloudId.isEmpty() && local.cloudId == null) {
                    local.cloudId = cloudId;
                }
                break;
            }
            case "reminders": {
                String cloudId = rec.optString("cloudId", "");
                String clientId = rec.optString("clientId", "");
                Data.Reminder local = findReminder(cloudId, clientId);
                if (local == null) {
                    Data.Reminder r = SyncMapping.jsonToReminder(rec);
                    // 拉取时 id 一律本机重派（源设备 id 会撞号，通知身份/idOf/deliveredAt 会互相覆盖）
                    r.id = Data.nextReminderId();
                    // 云端不回显 uid：首次落地这条云端记录时生成一次（此后按 cloudId 命中不再变）
                    r.uid = com.home.assistant.data.friend.FriendUid.resolve(null, r.uid);
                    Data.REMINDERS.add(r);
                } else if (remoteAt >= local.updatedAtMs) {
                    Data.Reminder r = SyncMapping.jsonToReminder(rec);
                    // 覆盖时保留本机 id 与本机 uid（通知身份、好友同步身份都稳定）
                    r.id = local.id;
                    r.uid = com.home.assistant.data.friend.FriendUid.resolve(local.uid, r.uid);
                    Data.REMINDERS.set(Data.REMINDERS.indexOf(local), r);
                } else {
                    // 本机新：保留本机，但记录云端 cloudId 以便下次 push 对齐
                    if (!cloudId.isEmpty() && local.cloudId == null) {
                        local.cloudId = cloudId;
                    }
                }
                break;
            }
            case "contracts":
                applyRemoteDoc(c, cat, rec, Data.CONTRACTS);
                break;
            case "certs":
                applyRemoteDoc(c, cat, rec, Data.CERTS);
                break;
            case "welfare_cards": {
                String cloudId = rec.optString("cloudId", "");
                String clientId = rec.optString("clientId", rec.optString("name", ""));
                Data.WelfareCard local = findWelfareByCloudId(cloudId);
                if (local == null) {
                    local = findWelfare(clientId);
                }
                if (local == null) {
                    Data.WELFARE.add(SyncMapping.jsonToWelfare(rec));
                } else if (remoteAt >= local.updatedAtMs) {
                    Data.WELFARE.set(Data.WELFARE.indexOf(local), SyncMapping.jsonToWelfare(rec));
                } else if (!cloudId.isEmpty() && local.cloudId == null) {
                    local.cloudId = cloudId;
                }
                break;
            }
            case "property":
                if (remoteAt >= Data.PROPERTY.updatedAtMs) {
                    Data.PROPERTY.name = rec.optString("name", Data.PROPERTY.name);
                    Data.PROPERTY.room = rec.optString("room", Data.PROPERTY.room);
                    Data.PROPERTY.area = rec.optString("area", Data.PROPERTY.area);
                    Data.PROPERTY.layout = rec.optString("layout", Data.PROPERTY.layout);
                    Data.PROPERTY.address = rec.optString("address", Data.PROPERTY.address);
                    Data.PROPERTY.updatedAtMs = remoteAt;
                }
                break;
            default:
                break;
        }
    }

    private static void applyRemoteDoc(Context c, String cat, JSONObject rec, List<Data.Doc> into) {
        long remoteAt = rec.optLong("updatedAt", 0);
        String cloudId = rec.optString("cloudId", "");
        String key = rec.optString("clientId", rec.optString("id", ""));
        Data.Doc local = findDocByCloudId(into, cloudId);
        if (local == null) {
            for (Data.Doc d : into) {
                if (key.equals(d.id)) {
                    local = d;
                    break;
                }
            }
        }
        Data.Doc incoming = SyncMapping.jsonToDoc(rec);
        resolveDocFile(c, incoming);
        if (local == null) {
            into.add(incoming);
        } else if (remoteAt >= local.updatedAtMs) {
            into.set(into.indexOf(local), incoming);
        } else if (!cloudId.isEmpty() && local.cloudId == null) {
            local.cloudId = cloudId;
        }
    }

    /** 拉取的 Doc.file 是云端 sha256（file_ref）：映射回本机 docs/ 相对路径；无文件则标记待下载、file 置空。绝不把 sha256 当 docs/ 路径。 */
    private static void resolveDocFile(Context c, Data.Doc d) {
        String file = d.file;
        if (file == null || file.isEmpty() || file.startsWith("docs/")) {
            return;  // 已是相对路径或空
        }
        String rel = SyncPrefs.relOf(c, file);
        if (!rel.isEmpty()) {
            d.file = rel;
            return;
        }
        // 本机无此 sha256 文件：标记待下载，file 置空（点开时按 pending 下载）。用 cloudId 做键（稳定且必填，避免 docId 为空撞键）
        SyncPrefs.markPendingDownload(c, file, d.name);
        SyncPrefs.markPendingDoc(c, d.cloudId == null || d.cloudId.isEmpty() ? file : d.cloudId, file);
        d.file = "";
    }

    private static void applyRemoteDelete(Context c, String cat, JSONObject rec) {
        String clientId = rec.optString("clientId", "");
        String cloudId = rec.optString("cloudId", "");
        long deletedAt = rec.optLong("deletedAt", 0);
        switch (cat) {
            case "members": {
                Data.Member target = findMemberByCloudId(cloudId);
                if (target == null) {
                    target = findMember(clientId);
                }
                if (localNewer(target, deletedAt)) {
                    break;  // 本机在云端删除后又编辑过，保留本机（下次 push 上传）
                }
                if (target != null) {
                    Data.MEMBERS.remove(target);
                    Data.dropBirthday(target.name);
                }
                break;
            }
            case "notes": {
                Data.Note target = findNoteByCloudId(cloudId);
                if (target == null) {
                    target = findNote(clientId);
                }
                if (localNewer(target, deletedAt)) {
                    break;
                }
                if (target != null) {
                    Data.NOTES.remove(target);
                }
                break;
            }
            case "bills": {
                Data.Bill target = findBillByCloudId(cloudId);
                if (target == null) {
                    target = findBill(clientId);
                }
                if (localNewer(target, deletedAt)) {
                    break;
                }
                if (target != null) {
                    Data.BILLS.remove(target);
                }
                break;
            }
            case "reminders": {
                Data.Reminder target = findReminder(cloudId, clientId);
                if (localNewer(target, deletedAt)) {
                    break;
                }
                if (target != null) {
                    Data.REMINDERS.remove(target);
                }
                break;
            }
            case "contracts":
                removeRemoteDoc(c, cloudId, clientId, deletedAt, Data.CONTRACTS);
                break;
            case "certs":
                removeRemoteDoc(c, cloudId, clientId, deletedAt, Data.CERTS);
                break;
            case "welfare_cards": {
                Data.WelfareCard target = findWelfareByCloudId(cloudId);
                if (target == null) {
                    target = findWelfare(clientId);
                }
                if (localNewer(target, deletedAt)) {
                    break;
                }
                if (target != null) {
                    Data.WELFARE.remove(target);
                }
                break;
            }
            default:
                break;
        }
    }

    /** 本机记录在云端删除时刻之后又编辑过（updatedAtMs > deletedAt）→ 本机较新，保留。 */
    private static boolean localNewer(Data.Member m, long deletedAt) {
        return m != null && deletedAt > 0 && m.updatedAtMs > deletedAt;
    }

    private static boolean localNewer(Data.Note n, long deletedAt) {
        return n != null && deletedAt > 0 && n.updatedAtMs > deletedAt;
    }

    private static boolean localNewer(Data.Bill b, long deletedAt) {
        return b != null && deletedAt > 0 && b.updatedAtMs > deletedAt;
    }

    private static boolean localNewer(Data.Reminder r, long deletedAt) {
        return r != null && deletedAt > 0 && r.updatedAtMs > deletedAt;
    }

    private static boolean localNewer(Data.WelfareCard w, long deletedAt) {
        return w != null && deletedAt > 0 && w.updatedAtMs > deletedAt;
    }

    private static void removeRemoteDoc(Context c, String cloudId, String id, long deletedAt, List<Data.Doc> into) {
        Data.Doc local = findDocByCloudId(into, cloudId);
        if (local == null) {
            for (Data.Doc d : into) {
                if (id.equals(d.id)) {
                    local = d;
                    break;
                }
            }
        }
        if (local != null && deletedAt > 0 && local.updatedAtMs > deletedAt) {
            return;  // 本机较新，保留
        }
        if (local != null) {
            into.remove(local);
            if (!Store.fileReferenced(local.file)) {
                FileBox.delete(c, local);
            }
        }
    }

    /* ---------------- 查找/删除辅助 ---------------- */

    private static Data.Member findMemberByCloudId(String cloudId) {
        if (cloudId == null || cloudId.isEmpty()) {
            return null;
        }
        for (Data.Member m : Data.MEMBERS) {
            if (cloudId.equals(m.cloudId)) {
                return m;
            }
        }
        return null;
    }

    private static Data.Member findMember(String name) {
        for (Data.Member m : Data.MEMBERS) {
            if (name.equals(m.name)) {
                return m;
            }
        }
        return null;
    }

    private static Data.Note findNoteByCloudId(String cloudId) {
        if (cloudId == null || cloudId.isEmpty()) {
            return null;
        }
        for (Data.Note n : Data.NOTES) {
            if (cloudId.equals(n.cloudId)) {
                return n;
            }
        }
        return null;
    }

    private static Data.Note findNote(String uid) {
        for (Data.Note n : Data.NOTES) {
            if (uid.equals(n.uid)) {
                return n;
            }
        }
        return null;
    }

    private static Data.Bill findBillByCloudId(String cloudId) {
        if (cloudId == null || cloudId.isEmpty()) {
            return null;
        }
        for (Data.Bill b : Data.BILLS) {
            if (cloudId.equals(b.cloudId)) {
                return b;
            }
        }
        return null;
    }

    private static Data.Bill findBill(String name) {
        for (Data.Bill b : Data.BILLS) {
            if (name.equals(b.name)) {
                return b;
            }
        }
        return null;
    }

    private static Data.Reminder findReminder(String cloudId, String clientId) {
        for (Data.Reminder r : Data.REMINDERS) {
            if (cloudId != null && !cloudId.isEmpty() && cloudId.equals(r.cloudId)) {
                return r;
            }
        }
        for (Data.Reminder r : Data.REMINDERS) {
            if (clientId != null && !clientId.isEmpty() && clientId.equals(SyncTombstones.reminderClientId(r))) {
                return r;
            }
        }
        return null;
    }

    private static Data.WelfareCard findWelfareByCloudId(String cloudId) {
        if (cloudId == null || cloudId.isEmpty()) {
            return null;
        }
        for (Data.WelfareCard w : Data.WELFARE) {
            if (cloudId.equals(w.cloudId)) {
                return w;
            }
        }
        return null;
    }

    private static Data.WelfareCard findWelfare(String name) {
        for (Data.WelfareCard w : Data.WELFARE) {
            if (name.equals(w.name)) {
                return w;
            }
        }
        return null;
    }

    private static Data.Doc findDocByCloudId(List<Data.Doc> into, String cloudId) {
        if (cloudId == null || cloudId.isEmpty()) {
            return null;
        }
        for (Data.Doc d : into) {
            if (cloudId.equals(d.cloudId)) {
                return d;
            }
        }
        return null;
    }

    private static String friendly(Exception e) {
        // SyncException 的 message 已是中文（「账号或密码错误」/「登录已失效」），直接返回
        if (e instanceof SyncClient.SyncException) {
            String m = e.getMessage();
            return m == null || m.isEmpty() ? "同步失败，请稍后重试" : m;
        }
        if (e instanceof java.net.SocketTimeoutException) {
            return "连接超时，请重试";
        }
        if (e instanceof java.net.ConnectException || e instanceof java.net.UnknownHostException
                || e instanceof java.io.IOException) {
            return "无法连接服务器，请检查地址与网络";
        }
        return "同步失败，请稍后重试";
    }

    private static void post(final Callback cb, final boolean ok, final String msg) {
        if (cb == null) {
            return;
        }
        cb.onResult(ok, msg);
    }
}
