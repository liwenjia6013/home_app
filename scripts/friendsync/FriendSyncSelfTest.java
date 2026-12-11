import com.home.assistant.data.friend.FJson;
import com.home.assistant.data.friend.FriendCode;
import com.home.assistant.data.friend.FriendCrypto;
import com.home.assistant.data.friend.FriendMerge;
import com.home.assistant.data.friend.FriendProto;
import com.home.assistant.data.friend.FriendRecord;
import com.home.assistant.data.friend.FriendSession;
import com.home.assistant.data.friend.FriendText;
import com.home.assistant.data.friend.FriendIds;
import com.home.assistant.data.friend.FriendUid;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 好友同步 P1 的单机契约测试：协议编解码、冲突裁决、确认码、墓碑、会话幂等。
 * 纯 JDK，不依赖 Android / 模拟器；由 scripts/friend-sync-selftest.sh 编译运行。
 */
public final class FriendSyncSelfTest {
    private static int passed;
    private static int failed;

    public static void main(String[] args) throws Exception {
        testJson();
        testCode();
        testCrypto();
        testMergeBasics();
        testTombstones();
        testSkew();
        testPreview();
        testReminderUidIdentity();
        testMemberMergeText();
        testUidFormat();
        testUidStabilityOnPull();
        testUidSaveCounting();
        testProto();
        testEightCategories();
        testRollbackBeforeCommit();
        testCommitTimeout();
        testSessionConverges();
        testSessionReminderUid();
        testSessionIdempotent();
        testBadCode();
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /* ---------------- JSON ---------------- */

    private static void testJson() {
        Map<String, Object> m = FJson.obj("a", 1, "b", "中文 \"引号\" \\ 斜杠", "c", true,
                "list", FJson.arr(1L, "x", FJson.obj("k", "v")));
        String s = FJson.write(m);
        Map<String, Object> back = FJson.asObj(FJson.parse(s));
        check("json.roundtrip", FJson.num(back, "a") == 1
                && "中文 \"引号\" \\ 斜杠".equals(FJson.str(back, "b"))
                && FJson.bool(back, "c")
                && FJson.asList(back.get("list")).size() == 3);
        check("json.unicode-escaped", FJson.write("换行\n制表\t").contains("\\n"));
    }

    /* ---------------- 确认码 ---------------- */

    private static void testCode() {
        FriendCode c = FriendCode.of("123456", 1000L);
        check("code.ok", c.verify("123456", 2000L) == FriendCode.Verdict.OK);
        FriendCode d = FriendCode.of("123456", 1000L);
        check("code.wrong", d.verify("000000", 2000L) == FriendCode.Verdict.WRONG);
        d.verify("000000", 2000L);
        check("code.locked-after-3", d.verify("000000", 2000L) == FriendCode.Verdict.LOCKED);
        check("code.locked-even-right", d.verify("123456", 2000L) == FriendCode.Verdict.LOCKED);
        FriendCode e = FriendCode.of("123456", 1000L);
        check("code.expired", e.verify("123456", 1000L + FriendCode.TTL_MS + 1) == FriendCode.Verdict.EXPIRED);
        FriendCode g = FriendCode.generate(System.currentTimeMillis());
        check("code.generate-6-dig", g.code().matches("\\d{6}"));
    }

    /* ---------------- 加密 ---------------- */

    private static void testCrypto() throws Exception {
        String salt = FriendCrypto.newSalt();
        byte[] k1 = FriendCrypto.deriveKey("123456", salt);
        byte[] k2 = FriendCrypto.deriveKey("123456", salt);
        check("crypto.pbkdf2-deterministic", java.util.Arrays.equals(k1, k2) && k1.length == 32);
        FriendCrypto.Channel ch = new FriendCrypto.Channel(k1);
        String frame = ch.seal("{\"a\":1}");
        FriendCrypto.Channel peer = new FriendCrypto.Channel(k2);
        check("crypto.gcm-roundtrip", "{\"a\":1}".equals(peer.open(frame)));
        boolean replayBlocked = false;
        try {
            peer.open(frame);
        } catch (SecurityException ex) {
            replayBlocked = true;
        }
        check("crypto.replay-rejected", replayBlocked);
        boolean wrongKey = false;
        try {
            new FriendCrypto.Channel(FriendCrypto.deriveKey("000000", salt)).open(ch.seal("x"));
        } catch (SecurityException ex) {
            wrongKey = true;
        }
        check("crypto.wrong-key-rejected", wrongKey);
        check("crypto.hmac-proof",
                FriendCrypto.verifyProof(k1, "devA", "nonce1", FriendCrypto.proof(k1, "devA", "nonce1"))
                        && !FriendCrypto.verifyProof(k1, "devA", "nonce2", FriendCrypto.proof(k1, "devA", "nonce1")));
    }

    /* ---------------- 合并 ---------------- */

    private static FriendRecord rec(String cat, String id, String name, long at, String dev, String file) {
        FriendRecord r = new FriendRecord(cat, "", id, at);
        r.deviceId = dev;
        r.payload = FJson.obj("name", name, "title", name, "file", file == null ? "" : file);
        return r;
    }

    private static void testMergeBasics() {
        long now = System.currentTimeMillis();
        FriendRecord local = rec("members", "m1", "旧", 1000, "A", "");
        FriendRecord remote = rec("members", "m1", "新", 2000, "B", "");
        FriendMerge.Result r1 = FriendMerge.merge(list(local), list(), list(remote), list(), "A", now);
        check("merge.newer-wins", r1.records.size() == 1 && "新".equals(r1.records.get(0).payloadStr("name"))
                && r1.stats.conflicts == 1);

        FriendRecord a = rec("notes", "n1", "A版", 5000, "aaaa", "");
        FriendRecord b = rec("notes", "n1", "B版", 5000, "zzzz", "");
        FriendMerge.Result r2 = FriendMerge.merge(list(a), list(), list(b), list(), "aaaa", now);
        check("merge.tie-deviceid-bigger", "B版".equals(r2.records.get(0).payloadStr("name")));
        FriendMerge.Result r3 = FriendMerge.merge(list(b), list(), list(a), list(), "zzzz", now);
        check("merge.tie-converges-both-sides", "B版".equals(r3.records.get(0).payloadStr("name")));

        FriendMerge.Result r4 = FriendMerge.merge(list(local), list(), list(), list(), "A", now);
        check("merge.local-only-kept", r4.records.size() == 1);
    }

    private static void testTombstones() {
        long now = System.currentTimeMillis();
        FriendRecord local = rec("bills", "b1", "水费", 1000, "A", "");
        FriendRecord tomb = new FriendRecord("bills", "", "b1", 0);
        tomb.deletedAtMs = 2000;
        FriendMerge.Result r1 = FriendMerge.merge(list(local), list(), list(), list(tomb), "A", now);
        check("tombstone.newer-deletes", r1.records.isEmpty() && r1.tombstones.size() == 1);

        FriendRecord equal = rec("bills", "b2", "电费", 3000, "A", "");
        FriendRecord t2 = new FriendRecord("bills", "", "b2", 0);
        t2.deletedAtMs = 3000;
        FriendMerge.Result r2 = FriendMerge.merge(list(equal), list(), list(), list(t2), "A", now);
        check("tombstone.equal-delete-wins", r2.records.isEmpty());

        FriendRecord recreated = rec("bills", "b3", "气费", 5000, "A", "");
        FriendRecord t3 = new FriendRecord("bills", "", "b3", 0);
        t3.deletedAtMs = 4000;
        FriendMerge.Result r3 = FriendMerge.merge(list(recreated), list(), list(), list(t3), "A", now);
        check("tombstone.older-ignored", r3.records.size() == 1 && r3.tombstones.isEmpty());
    }

    private static void testSkew() {
        long now = 1_000_000L;
        FriendRecord local = rec("certs", "c1", "本机", now - 10_000, "A", "");
        FriendRecord future = rec("certs", "c1", "未来", now + 10 * 60_000L, "B", "");
        FriendMerge.Result r = FriendMerge.merge(list(local), list(), list(future), list(), "A", now);
        check("merge.future-clamped", r.records.get(0).updatedAtMs == now && r.stats.futureClamped == 1);
    }

    private static void testPreview() {
        FriendRecord a = rec("members", "m1", "甲", 1000, "A", "");
        FriendRecord b = rec("members", "m2", "乙", 1000, "A", "");
        FriendRecord c = rec("members", "m1", "甲新", 2000, "B", "");
        FriendRecord d = rec("members", "m3", "丙", 1000, "B", "");
        Map<String, Object> p = FriendMerge.preview(list(a, b), list(c, d), "A");
        check("preview.counts", FJson.num(p, "send") == 1 && FJson.num(p, "receive") == 2
                && FJson.num(p, "conflicts") == 1);
    }

    /* ---------------- 会话 ---------------- */

    /** S39.2：提醒身份 = uid，不走 id/title 回退。 */
    private static void testReminderUidIdentity() {
        long now = System.currentTimeMillis();
        FriendRecord a = rec("reminders", "aaaa1111aaaa1111aaaa1111aaaa1111", "交物业费", 1000, "A", "");
        FriendRecord b = rec("reminders", "bbbb2222bbbb2222bbbb2222bbbb2222", "交物业费", 1000, "B", "");
        FriendMerge.Result r1 = FriendMerge.merge(list(a), list(), list(b), list(), "A", now);
        check("s39.reminder-different-uid-kept", r1.records.size() == 2);

        FriendRecord c = rec("reminders", "sameuid-sameuid-sameuid-sameuid", "交物业费", 1000, "A", "");
        FriendRecord d = rec("reminders", "sameuid-sameuid-sameuid-sameuid", "交物业费", 1000, "B", "");
        FriendMerge.Result r2 = FriendMerge.merge(list(c), list(), list(d), list(), "A", now);
        check("s39.reminder-same-uid-one", r2.records.size() == 1);

        FriendRecord withUid = rec("reminders", "uidX-uidX-uidX-uidX-uidX-uidX-uid", "交物业费", 1000, "A", "");
        FriendRecord noUid = new FriendRecord("reminders", "", "", 1000);
        noUid.deviceId = "B";
        noUid.payload = FJson.obj("title", "交物业费");
        FriendMerge.Result r3 = FriendMerge.merge(list(withUid), list(), list(noUid), list(), "A", now);
        check("s39.reminder-no-uid-is-new", r3.records.size() == 2);
    }

    /** S39.1：同名合并文案与姓名归一（字符级）。 */
    private static void testMemberMergeText() {
        check("s39.text-1", "将合并 1 位同名成员：妈妈".equals(
                FriendText.memberMergeLine(listOf("妈妈"))));
        check("s39.text-3", "将合并 3 位同名成员：妈妈、张伟、小满".equals(
                FriendText.memberMergeLine(listOf("妈妈", "张伟", "小满"))));
        check("s39.text-5", "将合并 5 位同名成员：妈妈、张伟、小满 等 5 位".equals(
                FriendText.memberMergeLine(listOf("妈妈", "张伟", "小满", "李雷", "韩梅梅"))));
        check("s39.text-empty", "".equals(FriendText.memberMergeLine(listOf())));
        check("s39.name-normalize", "妈妈".equals(FriendText.normalizeName("　妈妈 ")));

        FriendRecord localMom = rec("members", "妈妈", "妈妈", 1000, "A", "");
        FriendRecord remoteMom = rec("members", "妈妈", "妈妈", 1000, "B", "");
        FriendMerge.Result r = FriendMerge.merge(list(localMom), list(), list(remoteMom), list(), "A",
                System.currentTimeMillis());
        check("s39.member-merged", r.records.size() == 1 && r.stats.mergedMembers.size() == 1
                && "妈妈".equals(r.stats.mergedMembers.get(0)));
        Map<String, Object> pv = FriendMerge.preview(list(localMom), list(remoteMom), "A");
        List<Object> merges = FJson.asList(pv.get("memberMerges"));
        check("s39.preview-member-line", merges.size() == 1
                && "将合并 1 位同名成员：妈妈".equals(
                FriendText.memberMergeLine(java.util.Collections.singletonList(String.valueOf(merges.get(0))))));
    }

    /** S39.2：uid 生成规则（32 hex、随机不重复）。 */
    private static void testUidFormat() {
        String a = FriendIds.newUid();
        String b = FriendIds.newUid();
        boolean hex32 = a.matches("[0-9a-f]{32}") && b.matches("[0-9a-f]{32}");
        java.util.Set<String> seen = new java.util.HashSet<>();
        boolean unique = true;
        for (int i = 0; i < 500; i++) {
            if (!seen.add(FriendIds.newUid())) {
                unique = false;
                break;
            }
        }
        check("s39.uid-format-32hex", hex32);
        check("s39.uid-unique", unique);
    }

    /** P2-2：云端不回显 uid 时，同一 cloudId 的反复拉取不能漂移。 */
    private static void testUidStabilityOnPull() {
        // 第 1 次拉取：本机没有该 cloudId → 生成一次
        String uid = FriendUid.resolve(null, "");
        check("uid.pull-first-generates", FriendUid.isUid(uid));
        // 第 2 次拉取同一记录（云端仍不带 uid）→ 按 cloudId 命中，保留本机 uid
        check("uid.pull-repeat-stable", uid.equals(FriendUid.resolve(uid, "")));
        // 云端的更新版本（同 cloudId）→ 仍然不变
        check("uid.pull-updated-version-stable", uid.equals(FriendUid.resolve(uid, null)));
        // 云端换了 cloudId（删后重建）→ 视为新记录，允许生成新 uid
        String other = FriendUid.resolve(null, "");
        check("uid.new-cloudid-new-uid", FriendUid.isUid(other) && !uid.equals(other));
        // 对端带了合法 uid 且本机没有 → 采用对端的（跨设备收敛）
        String remoteUid = FriendIds.newUid();
        check("uid.adopt-incoming", remoteUid.equals(FriendUid.resolve(null, remoteUid)));
        // 本机已有 uid 时不被对端覆盖
        check("uid.local-wins", uid.equals(FriendUid.resolve(uid, remoteUid)));
        check("uid.reject-legacy-format", !FriendUid.isUid("1:交物业费"));
    }

    /** P2：uid 计数只算「真的生成」，文件里每条已有 uid 时不能触发重写 family.json。 */
    private static void testUidSaveCounting() {
        String uid = FriendIds.newUid();
        boolean anyGenerated = false;
        String[] uids = new String[5];
        for (int i = 0; i < uids.length; i++) {
            uids[i] = FriendIds.newUid();
            anyGenerated |= FriendUid.isGenerated(uids[i], uids[i]);
        }
        check("uid.load-all-have-uid-no-save", !anyGenerated);

        int generated = 0;
        for (int i = 0; i < 5; i++) {
            if (FriendUid.isGenerated(null, "")) {
                generated++;
            }
        }
        // 一次 load 只会在结尾 save 一次；这里断言「生成计数>0 才需要 save」，而不是每条 save
        check("uid.load-no-uid-generates-once-per-record", generated == 5);

        check("uid.pull-keeps-local-no-save", !FriendUid.isGenerated(uid, ""));
        check("uid.legacy-value-counts", FriendUid.isGenerated("1:\u4ea4\u7269\u4e1a\u8d39", ""));

        // S39/P3 安全网：空 clientId 的墓碑不能误删任何提醒（reminderClientId 无 uid 时返回空串）
        FriendRecord local = rec("reminders", "uidA000000000000000000000000000", "交物业费", 1000, "A", "");
        FriendRecord tomb = new FriendRecord("reminders", "", "", 0);
        tomb.deletedAtMs = 5000;
        FriendMerge.Result r = FriendMerge.merge(list(local), list(tomb), list(), list(), "A",
                System.currentTimeMillis());
        check("uid.empty-clientid-tombstone-no-match", r.records.size() == 1);
    }

    /** 协议编解码：push/manifest 的 wire 形态能原样往返。 */
    private static void testProto() {
        FriendRecord r = rec("members", "m1", "爸爸", 1234, "DEV", "");
        FriendRecord t = new FriendRecord("notes", "", "n1", 0);
        t.deletedAtMs = 99;
        Map<String, Object> push = FriendProto.pushReq(list(r), list(t), true);
        Map<String, Object> back = FJson.asObj(FJson.parse(FJson.write(push)));
        check("proto.push-roundtrip", FJson.bool(back, "dry")
                && FJson.asList(back.get("records")).size() == 1
                && FJson.num(FJson.asObj(FJson.asList(back.get("deleted")).get(0)), "deletedAt") == 99);
        Map<String, Object> manifest = FriendProto.manifestBody(list(r), list(t));
        List<FriendRecord> parsed = FriendProto.records(manifest.get("records"));
        check("proto.manifest-identity", parsed.size() == 1 && "m1".equals(parsed.get(0).clientId)
                && parsed.get(0).updatedAtMs == 1234);
    }

    /** 8 类记录一次性双向合并：每类各有一条来自两端，合并后两端都是全量。 */
    private static void testEightCategories() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        String[] cats = {"members", "notes", "bills", "reminders", "contracts", "certs", "welfare_cards", "property"};
        for (String cat : cats) {
            hostData.put(rec(cat, "h-" + cat, "主机-" + cat, 1000, "HOST", ""));
            clientData.put(rec(cat, "c-" + cat, "客户端-" + cat, 1000, "CLIENT", ""));
        }
        runSession(hostData, clientData, "HOST", "CLIENT", null);
        check("session.eight-categories", hostData.records.size() == 16 && clientData.records.size() == 16);
        check("session.eight-categories-equal", hostData.records.size() == clientData.records.size());
    }

    /** 回滚用例：push 成功（host 已暂存）但 commit 前取消 → 本机内存与「磁盘」都不变。 */
    private static void testRollbackBeforeCommit() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        hostData.put(rec("members", "m1", "本机", 1000, "HOST", ""));
        clientData.put(rec("members", "m2", "对端", 1000, "CLIENT", ""));
        int hostBefore = hostData.records.size();
        String hostDiskBefore = FJson.write(dump(hostData));

        FriendCode code = FriendCode.of("123456", System.currentTimeMillis());
        FriendSession.Host host = new FriendSession.Host("HOST", "主机", code, hostData, null);
        FriendSession.Client client = new FriendSession.Client(transportTo(host), "CLIENT", "客户端",
                "123456", clientData, null);
        client.connect();
        client.pushRecords();
        check("rollback.staged-not-applied", hostData.records.size() == hostBefore
                && hostData.find("members", "m2") == null);
        client.cancel();
        check("rollback.cancel-keeps-memory", hostData.records.size() == hostBefore
                && hostData.find("members", "m2") == null);
        check("rollback.cancel-keeps-disk", hostDiskBefore.equals(FJson.write(dump(hostData))));
        check("rollback.client-unchanged", clientData.records.size() == 1
                && clientData.find("members", "m1") == null);
    }

    /** 超时用例：push 后对方一直不 commit，host 30s（测试压到 60ms）超时自动回滚。 */
    private static void testCommitTimeout() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        hostData.put(rec("bills", "b1", "本机账单", 1000, "HOST", ""));
        clientData.put(rec("bills", "b2", "对端账单", 1000, "CLIENT", ""));
        final List<String> closed = new ArrayList<>();
        FriendCode code = FriendCode.of("123456", System.currentTimeMillis());
        FriendSession.Host host = new FriendSession.Host("HOST", "主机", code, hostData,
                new FriendSession.HostListener() {
                    @Override
                    public void onAuthed(String peerName) {
                    }

                    @Override
                    public void onPreview(FriendMerge.Stats stats) {
                    }

                    @Override
                    public void onPushed(FriendMerge.Stats stats) {
                    }

                    @Override
                    public void onCommitted() {
                    }

                    @Override
                    public void onCancelled() {
                    }

                    @Override
                    public void onClosed(String reason) {
                        closed.add(reason);
                    }
                });
        host.setCommitTimeoutMs(60);
        FriendSession.Client client = new FriendSession.Client(transportTo(host), "CLIENT", "客户端",
                "123456", clientData, null);
        client.connect();
        client.pushRecords();
        Thread.sleep(300);
        check("rollback.commit-timeout", hostData.records.size() == 1
                && hostData.find("bills", "b2") == null && closed.contains("commit_timeout"));
    }

    private static FriendSession.Transport transportTo(FriendSession.Host host) {
        return new FriendSession.Transport() {
            @Override
            public String post(String path, String body) throws Exception {
                return host.handle("POST", path, body);
            }

            @Override
            public String get(String path) throws Exception {
                return host.handle("GET", path, "{}");
            }

            @Override
            public void close() {
            }
        };
    }

    /** 「磁盘」视图：把已提交的记录序列化出来，用于断言回滚后磁盘内容也没变。 */
    private static List<Object> dump(MemData data) {
        List<Object> out = new ArrayList<>();
        for (FriendRecord r : data.records) {
            out.add(r.toWire());
        }
        return out;
    }

    private static void testSessionConverges() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        hostData.put(rec("members", "m1", "爸爸", 1000, "HOST", ""));
        hostData.put(rec("members", "m2", "妈妈", 1000, "HOST", ""));
        clientData.put(rec("members", "m2", "妈妈改", 2000, "CLIENT", ""));
        clientData.put(rec("members", "m3", "孩子", 1500, "CLIENT", ""));
        FriendRecord ht = new FriendRecord("notes", "", "n9", 0);
        ht.deletedAtMs = 4000;
        hostData.tombstones.add(ht);
        clientData.put(rec("notes", "n9", "旧备忘", 3000, "CLIENT", ""));

        runSession(hostData, clientData, "HOST", "CLIENT", null);
        check("session.members-merged", hostData.find("members", "m1") != null
                && hostData.find("members", "m2") != null
                && "妈妈改".equals(hostData.find("members", "m2").payloadStr("name"))
                && hostData.find("members", "m3") != null
                && clientData.find("members", "m1") != null);
        check("session.tombstone-propagated", hostData.find("notes", "n9") == null
                && clientData.find("notes", "n9") == null);
    }

    /** S39-3/4：两端各自 id=1、同标题但 uid 不同 → 同步后 2 条；再同步仍 2 条。 */
    private static void testSessionReminderUid() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        hostData.put(rec("reminders", "hostuid0000000000000000000000000", "交物业费", 1000, "HOST", ""));
        clientData.put(rec("reminders", "clientuid000000000000000000000000", "交物业费", 1000, "CLIENT", ""));
        runSession(hostData, clientData, "HOST", "CLIENT", null);
        check("s39.session-reminders-two", hostData.records.size() == 2 && clientData.records.size() == 2);
        runSession(hostData, clientData, "HOST", "CLIENT", null);
        check("s39.session-reminders-idempotent", hostData.records.size() == 2
                && clientData.records.size() == 2);
    }

    private static void testSessionIdempotent() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        hostData.put(rec("bills", "b1", "水费", 1000, "HOST", ""));
        clientData.put(rec("welfare_cards", "w1", "购物卡", 1000, "CLIENT", ""));
        runSession(hostData, clientData, "HOST", "CLIENT", null);
        int hostCount = hostData.records.size();
        int clientCount = clientData.records.size();
        runSession(hostData, clientData, "HOST", "CLIENT", null);
        runSession(clientData, hostData, "CLIENT", "HOST", null);
        check("session.idempotent", hostData.records.size() == hostCount
                && clientData.records.size() == clientCount);
        check("session.both-sides-equal", hostData.records.size() == clientData.records.size());
    }

    private static void testBadCode() throws Exception {
        MemData hostData = new MemData();
        MemData clientData = new MemData();
        boolean rejected = false;
        try {
            runSession(hostData, clientData, "HOST", "CLIENT", "999999");
        } catch (FriendSession.SyncException ex) {
            rejected = "bad_code".equals(ex.code);
        }
        check("session.wrong-code-rejected", rejected);
        // 连错 3 次后作废
        FriendCode code = FriendCode.of("123456", System.currentTimeMillis());
        String salt = FriendCrypto.newSalt();
        FriendSession.Host host = new FriendSession.Host("HOST", "主机", code, hostData, null);
        for (int i = 0; i < 3; i++) {
            try {
                byte[] key = FriendCrypto.deriveKey("000000", salt);
                String nonce = "n" + i;
                host.handle("POST", FriendProto.P_HANDSHAKE,
                        FJson.write(FriendProto.auth("C", "客户端", nonce, FriendCrypto.proof(key, "C", nonce))));
            } catch (Exception ignore) {
            }
        }
        check("session.code-locked-after-3", code.locked());
    }

    /** 跑一次完整会话：host 侧起 Host，client 侧用内存 transport 打到它。 */
    private static void runSession(MemData hostData, MemData clientData, String hostId, String clientId,
                                   String wrongCode) throws Exception {
        long now = System.currentTimeMillis();
        FriendCode code = FriendCode.of("123456", now);
        FriendSession.Host host = new FriendSession.Host(hostId, "主机", code, hostData, null);
        FriendSession.Transport transport = new FriendSession.Transport() {
            @Override
            public String post(String path, String body) throws Exception {
                return host.handle("POST", path, body);
            }

            @Override
            public String get(String path) throws Exception {
                return host.handle("GET", path, "{}");
            }

            @Override
            public void close() {
            }
        };
        String codeText = wrongCode == null ? "123456" : wrongCode;
        FriendSession.Client client = new FriendSession.Client(transport, clientId, "客户端",
                codeText, clientData, null);
        client.connect();
        client.preview();
        client.sync();
    }

    /* ---------------- 内存数据 ---------------- */

    private static final class MemData implements FriendSession.Data {
        final List<FriendRecord> records = new ArrayList<>();
        final List<FriendRecord> tombstones = new ArrayList<>();
        // 暂存语义：replace 只写缓冲区，commit 才落到 records；rollback 直接丢弃
        private List<FriendRecord> pendingRecords;
        private List<FriendRecord> pendingTombstones;

        void put(FriendRecord r) {
            for (int i = 0; i < records.size(); i++) {
                if (records.get(i).category.equals(r.category)
                        && friendSame(records.get(i), r)) {
                    records.set(i, r);
                    return;
                }
            }
            records.add(r);
        }

        FriendRecord find(String cat, String id) {
            for (FriendRecord r : records) {
                if (r.category.equals(cat) && (id.equals(r.clientId) || id.equals(r.cloudId))) {
                    return r;
                }
            }
            return null;
        }

        @Override
        public List<FriendRecord> snapshot() {
            return new ArrayList<>(records);
        }

        @Override
        public List<FriendRecord> deleted() {
            return new ArrayList<>(tombstones);
        }

        @Override
        public void replace(List<FriendRecord> recs, List<FriendRecord> tombs) {
            pendingRecords = new ArrayList<>(recs);
            pendingTombstones = new ArrayList<>(tombs);
        }

        @Override
        public void commit() {
            if (pendingRecords != null) {
                records.clear();
                records.addAll(pendingRecords);
                tombstones.clear();
                tombstones.addAll(pendingTombstones == null ? new ArrayList<>() : pendingTombstones);
            }
            pendingRecords = null;
            pendingTombstones = null;
        }

        @Override
        public void rollback() {
            pendingRecords = null;
            pendingTombstones = null;
        }
    }

    private static boolean friendSame(FriendRecord a, FriendRecord b) {
        return (!a.cloudId.isEmpty() && a.cloudId.equals(b.cloudId))
                || (!a.clientId.isEmpty() && a.clientId.equals(b.clientId));
    }

    /* ---------------- 断言 ---------------- */

    private static List<String> listOf(String... ss) {
        List<String> l = new ArrayList<>();
        for (String s : ss) {
            l.add(s);
        }
        return l;
    }

    private static List<FriendRecord> list(FriendRecord... rs) {
        List<FriendRecord> l = new ArrayList<>();
        for (FriendRecord r : rs) {
            l.add(r);
        }
        return l;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("ok   " + name);
        } else {
            failed++;
            System.out.println("FAIL " + name);
        }
    }
}
