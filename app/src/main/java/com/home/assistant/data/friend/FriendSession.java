package com.home.assistant.data.friend;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 好友同步会话：握手 → 清单 → 双向合并（push）→ commit。传输层可注入（{@link Transport}），
 * 数据层可注入（{@link Data}），所以两端都能在主机上用内存实现跑完整契约测试，不依赖 Wi-Fi Direct。
 */
public final class FriendSession {
    private FriendSession() {
    }

    /** 传输抽象：真机用 HttpURLConnection；单机测试用内存管道。 */
    public interface Transport {
        String post(String path, String body) throws Exception;

        String get(String path) throws Exception;

        void close();
    }

    /** 数据抽象：Android 侧由 FriendSyncAdapter 实现，测试用内存 List。 */
    public interface Data {
        List<FriendRecord> snapshot();

        List<FriendRecord> deleted();

        void replace(List<FriendRecord> records, List<FriendRecord> tombstones);

        void commit();

        void rollback();
    }

    public interface Progress {
        void stage(String text);
    }

    public static final class Outcome {
        public int send;
        public int receive;
        public int conflicts;
        public int deleted;
        public String peerName = "";
    }

    public static final class SyncException extends Exception {
        public final String code;

        public SyncException(String code, String message) {
            super(message == null ? code : message);
            this.code = code;
        }
    }

    /* ==================== 客户端（加入方） ==================== */

    public static final class Client {
        private final Transport t;
        private final String deviceId;
        private final String deviceName;
        private final String code;
        private final Data data;
        private final Progress progress;
        private FriendCrypto.Channel ch;
        private String peerName = "";
        private Map<String, Object> preview;

        public Client(Transport t, String deviceId, String deviceName, String code, Data data, Progress progress) {
            this.t = t;
            this.deviceId = deviceId;
            this.deviceName = deviceName;
            this.code = code;
            this.data = data;
            this.progress = progress;
        }

        /** 握手：拿 salt → 派生密钥 → HMAC 证明 → 校验对方证明。 */
        public void connect() throws Exception {
            stage("正在建立加密连接…");
            Map<String, Object> hello = postPlain(FriendProto.P_HANDSHAKE,
                    FJson.write(FriendProto.hello(deviceId, deviceName)));
            if (!FJson.bool(hello, "ok")) {
                throw new SyncException("hello", FJson.str(hello, "message", "对方拒绝了连接"));
            }
            String salt = FJson.str(hello, "salt");
            String hostNonce = FJson.str(hello, "nonce");
            String hostId = FJson.str(hello, "deviceId");
            peerName = FJson.str(hello, "deviceName", "另一台手机");
            byte[] key = FriendCrypto.deriveKey(code, salt);
            String myNonce = FriendCrypto.b64(FriendCrypto.randomBytes(16));
            String proof = FriendCrypto.proof(key, deviceId, myNonce);
            Map<String, Object> auth = postPlain(FriendProto.P_HANDSHAKE,
                    FJson.write(FriendProto.auth(deviceId, deviceName, myNonce, proof)));
            if (!FJson.bool(auth, "ok")) {
                String err = FJson.str(auth, "error");
                if ("code_locked".equals(err)) {
                    throw new SyncException("code_locked", "确认码错误次数过多，本次已作废");
                }
                throw new SyncException("bad_code", "确认码不对，请重新输入");
            }
            if (!FriendCrypto.verifyProof(key, hostId, hostNonce, FJson.str(auth, "proof"))) {
                throw new SyncException("bad_proof", "对方身份校验失败，请重试");
            }
            ch = new FriendCrypto.Channel(key);
        }

        /** 预览：拉对方清单算「发送/接收/冲突」，并做一次 dry push 让对方也能看到清单。 */
        public Map<String, Object> preview() throws Exception {
            stage("正在比对清单…");
            Map<String, Object> mf = send(FriendProto.P_MANIFEST, FJson.obj());
            List<FriendRecord> remote = FriendProto.records(mf.get("records"));
            preview = FriendMerge.preview(data.snapshot(), remote, deviceId);
            Map<String, Object> dry = send(FriendProto.P_PUSH,
                    FriendProto.pushReq(data.snapshot(), data.deleted(), true));
            Map<String, Object> stats = FJson.asObj(dry.get("stats"));
            preview.put("peerLocalWon", FJson.num(stats, "localWon"));
            preview.put("peerRemoteWon", FJson.num(stats, "remoteWon"));
            return preview;
        }

        /** 提交前的一步：把本机全量（含墓碑）推给组主并拿回合并结果（此时两端都还没落盘）。 */
        public Map<String, Object> pushRecords() throws Exception {
            return send(FriendProto.P_PUSH,
                    FriendProto.pushReq(data.snapshot(), data.deleted(), false));
        }

        /** 真正执行：push 本机全量（含墓碑）→ 应用合并结果 → commit。 */
        public Outcome sync() throws Exception {
            stage("正在同步记录…");
            Map<String, Object> resp = pushRecords();
            List<FriendRecord> records = FriendProto.records(resp.get("records"));
            List<FriendRecord> deleted = FriendProto.records(resp.get("deleted"));
            data.replace(records, deleted);
            stage("正在落盘…");
            send(FriendProto.P_COMMIT, FriendProto.commitReq(FJson.asObj(resp.get("stats"))));
            data.commit();
            Outcome o = new Outcome();
            o.peerName = peerName;
            if (preview != null) {
                o.send = (int) FJson.num(preview, "send");
                o.receive = (int) FJson.num(preview, "receive");
                o.conflicts = (int) FJson.num(preview, "conflicts");
            }
            o.deleted = (int) FJson.num(FJson.asObj(resp.get("stats")), "deleted");
            return o;
        }

        public void cancel() {
            try {
                if (ch != null) {
                    send(FriendProto.P_CANCEL, FJson.obj());
                }
            } catch (Exception ignore) {
            }
            try {
                data.rollback();
            } catch (Exception ignore) {
            }
            t.close();
        }

        public void close() {
            t.close();
        }

        private Map<String, Object> send(String path, Map<String, Object> inner) throws Exception {
            String frame = ch.seal(FJson.write(inner));
            Map<String, Object> outer = FJson.asObj(FJson.parse(t.post(path, FriendProto.sealed(frame))));
            return open(outer);
        }

        private Map<String, Object> open(Map<String, Object> outer) throws Exception {
            if (outer.containsKey("err")) {
                throw new SyncException(FJson.str(outer, "err"), FJson.str(outer, "message", "传输失败"));
            }
            return FJson.asObj(FJson.parse(ch.open(FJson.str(outer, "enc"))));
        }

        private Map<String, Object> postPlain(String path, String body) throws Exception {
            return FJson.asObj(FJson.parse(t.post(path, body)));
        }

        private void stage(String s) {
            if (progress != null) {
                progress.stage(s);
            }
        }
    }

    /* ==================== 服务端（发起方） ==================== */

    public interface HostListener {
        void onAuthed(String peerName);

        void onPreview(FriendMerge.Stats stats);

        void onPushed(FriendMerge.Stats stats);

        void onCommitted();

        void onCancelled();

        void onClosed(String reason);
    }

    public static final class Host {
        private final String deviceId;
        private final String deviceName;
        private final FriendCode code;
        private final Data data;
        private final HostListener listener;
        private final String salt = FriendCrypto.newSalt();
        private final String hostNonce = FriendCrypto.b64(FriendCrypto.randomBytes(16));
        public volatile String peerName = "";
        private FriendCrypto.Channel ch;
        private boolean closed;
        private long commitTimeoutMs = 30_000L;
        private java.util.Timer commitTimer;
        private volatile boolean commitPending;

        public Host(String deviceId, String deviceName, FriendCode code, Data data, HostListener listener) {
            this.deviceId = deviceId;
            this.deviceName = deviceName;
            this.code = code;
            this.data = data;
            this.listener = listener;
        }

        public String codeText() {
            return code.code();
        }

        public boolean authed() {
            return ch != null;
        }

        /** 处理一次 HTTP 请求；抛异常由服务端转成 4xx。 */
        public String handle(String method, String path, String body) throws Exception {
            if (FriendProto.P_HANDSHAKE.equals(path)) {
                return handshake(body);
            }
            if (closed) {
                throw new SyncException("closed", "会话已结束（超时/取消），请重新发起");
            }
            if (ch == null) {
                throw new SyncException("no_session", "还没完成握手");
            }
            Map<String, Object> outer = FJson.asObj(FJson.parse(body == null || body.isEmpty() ? "{}" : body));
            Map<String, Object> inner = FJson.asObj(FJson.parse(ch.open(FJson.str(outer, "enc"))));
            Map<String, Object> reply;
            if (FriendProto.P_MANIFEST.equals(path)) {
                reply = FriendProto.manifestBody(data.snapshot(), data.deleted());
            } else if (FriendProto.P_PUSH.equals(path)) {
                List<FriendRecord> records = FriendProto.records(inner.get("records"));
                List<FriendRecord> deleted = FriendProto.records(inner.get("deleted"));
                boolean dry = FJson.bool(inner, "dry");
                FriendMerge.Result merged = FriendMerge.merge(data.snapshot(), data.deleted(),
                        records, deleted, deviceId, System.currentTimeMillis());
                if (dry) {
                    if (listener != null) {
                        listener.onPreview(merged.stats);
                    }
                    reply = FJson.obj("stats", merged.stats.toWire());
                } else {
                    // 只写暂存；对方 /v1/commit 之前不落盘。超时（默认 30s）自动回滚并关会话。
                    data.replace(merged.records, merged.tombstones);
                    armCommitTimeout();
                    if (listener != null) {
                        listener.onPushed(merged.stats);
                    }
                    reply = FriendProto.pushResp(merged.records, merged.tombstones, merged.stats);
                }
            } else if (FriendProto.P_PULL.equals(path)) {
                reply = pull(inner);
            } else if (FriendProto.P_COMMIT.equals(path)) {
                cancelCommitTimer();
                data.commit();
                closed = true;
                if (listener != null) {
                    listener.onCommitted();
                }
                reply = FriendProto.ok();
            } else if (FriendProto.P_CANCEL.equals(path)) {
                cancelCommitTimer();
                data.rollback();
                closed = true;
                if (listener != null) {
                    listener.onCancelled();
                }
                reply = FriendProto.ok();
            } else if (path.startsWith("/v1/file/")) {
                throw new SyncException("no_files", "本期不带文件");
            } else {
                throw new SyncException("not_found", "未知接口");
            }
            return FriendProto.sealed(ch.seal(FJson.write(reply)));
        }

        private String handshake(String body) throws Exception {
            Map<String, Object> req = FJson.asObj(FJson.parse(body));
            String phase = FJson.str(req, "phase");
            if ("hello".equals(phase)) {
                return FJson.write(FriendProto.helloOk(deviceId, deviceName, salt, hostNonce));
            }
            if (!"auth".equals(phase)) {
                return FJson.write(FriendProto.err("bad_phase", "未知握手阶段"));
            }
            String peerId = FJson.str(req, "deviceId");
            String peerNonce = FJson.str(req, "nonce");
            String proof = FJson.str(req, "proof");
            byte[] key = FriendCrypto.deriveKey(code.code(), salt);
            if (!FriendCrypto.verifyProof(key, peerId, peerNonce, proof)) {
                FriendCode.Verdict v = code.recordFailure(System.currentTimeMillis());
                if (v == FriendCode.Verdict.LOCKED || v == FriendCode.Verdict.EXPIRED) {
                    closed = true;
                    if (listener != null) {
                        listener.onClosed("code_locked");
                    }
                    return FJson.write(FriendProto.err("code_locked", "确认码错误次数过多，本次已作废"));
                }
                return FJson.write(FriendProto.err("bad_code", "确认码不对（还可再试）"));
            }
            ch = new FriendCrypto.Channel(key);
            peerName = FJson.str(req, "deviceName", "另一台手机");
            if (listener != null) {
                listener.onAuthed(peerName);
            }
            return FJson.write(FriendProto.authOk(FriendCrypto.proof(key, deviceId, hostNonce)));
        }

        private Map<String, Object> pull(Map<String, Object> inner) {
            List<FriendRecord> all = data.snapshot();
            List<FriendRecord> want = FriendProto.records(inner.get("records"));
            List<FriendRecord> out = new ArrayList<>();
            for (FriendRecord w : want) {
                for (FriendRecord r : all) {
                    if (r.category.equals(w.category) && sharesIdentity(r, w)) {
                        out.add(r);
                        break;
                    }
                }
            }
            return FriendProto.manifestBody(out, new ArrayList<>());
        }

        private static boolean sharesIdentity(FriendRecord a, FriendRecord b) {
            if (a.cloudId != null && !a.cloudId.isEmpty() && a.cloudId.equals(b.cloudId)) {
                return true;
            }
            return a.clientId != null && !a.clientId.isEmpty() && a.clientId.equals(b.clientId);
        }

        /** 测试/微调用：push 之后等对方 commit 的最长时间。 */
        public void setCommitTimeoutMs(long ms) {
            commitTimeoutMs = ms <= 0 ? 30_000L : ms;
        }

        private void armCommitTimeout() {
            cancelCommitTimer();
            commitPending = true;
            commitTimer = new java.util.Timer(true);
            commitTimer.schedule(new java.util.TimerTask() {
                @Override
                public void run() {
                    if (commitPending && !closed) {
                        commitPending = false;
                        try {
                            data.rollback();
                        } catch (Exception ignore) {
                        }
                        closed = true;
                        if (listener != null) {
                            listener.onClosed("commit_timeout");
                        }
                    }
                }
            }, commitTimeoutMs);
        }

        private void cancelCommitTimer() {
            commitPending = false;
            if (commitTimer != null) {
                commitTimer.cancel();
                commitTimer = null;
            }
        }

        public void close() {
            cancelCommitTimer();
            if (!closed) {
                closed = true;
                if (listener != null) {
                    listener.onClosed("会话结束");
                }
            }
        }
    }
}
