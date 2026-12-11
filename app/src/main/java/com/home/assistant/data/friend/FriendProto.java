package com.home.assistant.data.friend;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 好友同步 v1 协议的消息构造/解析（纯 JDK）。
 *
 * 明文只出现在 /v1/handshake 的 hello/auth 两跳（不含码本身）；其余端点的请求/响应
 * 都是 {"enc": "<AES-GCM 帧>"}，帧里才是 JSON。
 */
public final class FriendProto {
    public static final String V = "1";
    public static final String P_HANDSHAKE = "/v1/handshake";
    public static final String P_MANIFEST = "/v1/manifest";
    public static final String P_PULL = "/v1/pull";
    public static final String P_PUSH = "/v1/push";
    public static final String P_COMMIT = "/v1/commit";
    public static final String P_CANCEL = "/v1/cancel";

    private FriendProto() {
    }

    /* ---------------- handshake（明文） ---------------- */

    public static Map<String, Object> hello(String deviceId, String deviceName) {
        return FJson.obj("v", V, "phase", "hello", "deviceId", deviceId, "deviceName", deviceName);
    }

    public static Map<String, Object> helloOk(String deviceId, String deviceName, String salt, String nonce) {
        return FJson.obj("ok", true, "v", V, "deviceId", deviceId, "deviceName", deviceName,
                "salt", salt, "nonce", nonce);
    }

    public static Map<String, Object> auth(String deviceId, String deviceName, String nonce, String proof) {
        return FJson.obj("v", V, "phase", "auth", "deviceId", deviceId, "deviceName", deviceName,
                "nonce", nonce, "proof", proof);
    }

    public static Map<String, Object> authOk(String proof) {
        return FJson.obj("ok", true, "proof", proof);
    }

    public static Map<String, Object> err(String code, String message) {
        return FJson.obj("ok", false, "error", code == null ? "" : code,
                "message", message == null ? "" : message);
    }

    /* ---------------- 加密端点 ---------------- */

    public static String sealed(String frame) {
        return FJson.write(FJson.obj("enc", frame));
    }

    public static Map<String, Object> manifestBody(List<FriendRecord> records, List<FriendRecord> tombstones) {
        List<Object> list = new ArrayList<>();
        for (FriendRecord r : records) {
            list.add(identity(r));
        }
        List<Object> del = new ArrayList<>();
        for (FriendRecord t : tombstones) {
            del.add(identity(t));
        }
        return FJson.obj("records", list, "deleted", del);
    }

    public static Map<String, Object> identity(FriendRecord r) {
        Map<String, Object> m = FJson.obj(
                "category", r.category,
                "cloudId", r.cloudId,
                "clientId", r.clientId,
                "deviceId", r.deviceId,
                "updatedAt", r.updatedAtMs);
        if (r.deletedAtMs > 0) {
            m.put("deletedAt", r.deletedAtMs);
        }
        return m;
    }

    public static List<FriendRecord> records(Object arr) {
        List<FriendRecord> out = new ArrayList<>();
        for (Object o : FJson.asList(arr)) {
            out.add(FriendRecord.fromWire(FJson.asObj(o)));
        }
        return out;
    }

    public static Map<String, Object> pushReq(List<FriendRecord> records, List<FriendRecord> tombstones, boolean dry) {
        List<Object> list = new ArrayList<>();
        for (FriendRecord r : records) {
            list.add(r.toWire());
        }
        List<Object> del = new ArrayList<>();
        for (FriendRecord t : tombstones) {
            del.add(identity(t));
        }
        return FJson.obj("dry", dry, "records", list, "deleted", del);
    }

    public static Map<String, Object> pushResp(List<FriendRecord> records, List<FriendRecord> tombstones,
                                               FriendMerge.Stats stats) {
        List<Object> list = new ArrayList<>();
        for (FriendRecord r : records) {
            list.add(r.toWire());
        }
        List<Object> del = new ArrayList<>();
        for (FriendRecord t : tombstones) {
            del.add(FriendRecord.fromWire(FJson.obj(
                    "category", t.category, "cloudId", t.cloudId, "clientId", t.clientId,
                    "deviceId", t.deviceId, "deletedAt", t.deletedAtMs)).toWire());
        }
        return FJson.obj("records", list, "deleted", del, "stats", stats.toWire());
    }

    public static Map<String, Object> commitReq(Map<String, Object> stats) {
        return FJson.obj("stats", stats == null ? FJson.obj() : stats);
    }

    public static Map<String, Object> ok() {
        return FJson.obj("ok", true);
    }
}
