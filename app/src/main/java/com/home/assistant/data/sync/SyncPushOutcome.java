package com.home.assistant.data.sync;

import com.home.assistant.data.friend.FJson;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * /sync/push 结果解析（纯 JDK，可单机脚本直测）。
 *
 * 云侧最终契约（2026-12-11 实测）：
 * 1) upsert 部分失败 → HTTP 200，顶层 `partial:true` + `errors_count`，
 *    `data.errors[]` 每条形如
 *    {"category":"members","clientId":"坏","cloudId":"","reason":"fields 必须为对象","op":"upsert"}；
 * 2) delete 失败 → HTTP 409、`code:1003`，`data.errors[]` 里 `op:"delete"`（已完成的 upsert 已提交）；
 * 3) 全成功 → HTTP 200，无 errors 字段。
 *
 * 这里只回答两件事：结果文案是什么、这批墓碑能不能清（delete 有错就不清）。
 * 只做契约内的解析；没必要的兜底（顶层 errors、categories.<cat>.errors、deleted 回显扫描）已删除。
 */
public final class SyncPushOutcome {
    /** 单条失败记录（类别 + 身份 + 原因 + op）。 */
    public static final class Err {
        public String category = "";
        public String clientId = "";
        public String cloudId = "";
        public String reason = "";
        public boolean delete;

        public String key() {
            String id = clientId != null && !clientId.isEmpty() ? clientId : cloudId;
            return category + "|" + (id == null ? "" : id);
        }

        public String describe() {
            String id = clientId != null && !clientId.isEmpty() ? clientId : cloudId;
            return (category.isEmpty() ? "未知类别" : category)
                    + (id == null || id.isEmpty() ? "" : " · " + id)
                    + " · " + (reason == null || reason.isEmpty() ? "未知原因" : reason);
        }
    }

    public boolean partial;
    public int errorsCount;
    /** 服务端业务码：成功=0；部分失败/异常可能是非零（不能拿它当整批失败的判据）。 */
    public int code;
    public boolean deleteFailed;
    public final List<Err> errors = new ArrayList<>();

    /** 解析 200 响应（也用于 409 的响应体；结构一致，原因在 data.errors[]）。 */
    public static SyncPushOutcome parse(Map<String, Object> resp) {
        SyncPushOutcome o = new SyncPushOutcome();
        Map<String, Object> data = FJson.asObj(resp == null ? null : resp.get("data"));
        for (Object x : FJson.asList(data.get("errors"))) {
            o.errors.add(parseErr(x));
        }
        // 契约：partial / 错误计数 / 业务码都在顶层
        o.partial = FJson.bool(resp, "partial");
        o.code = (int) FJson.num(resp, "code", 0);
        o.errorsCount = (int) readCount(resp, o.errors.size());
        if (!o.errors.isEmpty()) {
            o.partial = true;                     // 有明细必然是部分失败（防止服务端漏字段）
        }
        if (o.errorsCount < o.errors.size()) {
            o.errorsCount = o.errors.size();
        }
        return o;
    }

    /** 非 2xx（含 delete 失败的 409）：墓碑一律保留；2xx-4xx 且本批有墓碑时标成删除失败。 */
    public static SyncPushOutcome fromHttpFailure(int code, Map<String, Object> body, boolean hadTombstones) {
        SyncPushOutcome o = parse(body);
        if (o.code == 0) {
            o.code = code;   // 409 时 HTTP 码即业务码（body 里的 code:1003 优先）
        }
        if (hadTombstones && code >= 400 && code < 500) {
            o.deleteFailed = true;
        }
        if (o.errorsCount <= 0) {
            o.errorsCount = o.errors.size();
        }
        return o;
    }

    /** push 请求失败且不打算解析响应体时用（保持旧行为：有墓碑就提示删除未同步）。 */
    public static SyncPushOutcome failure(boolean hadTombstones) {
        SyncPushOutcome o = new SyncPushOutcome();
        o.deleteFailed = hadTombstones;
        return o;
    }

    /** 错误条数：优先新契约 camelCase errorsCount，兼容旧键 errors_count（服务端保留一版别名）。 */
    private static long readCount(Map<String, Object> resp, int fallback) {
        if (resp == null) {
            return fallback;
        }
        Object camel = resp.get("errorsCount");
        if (camel instanceof Number) {
            return ((Number) camel).longValue();
        }
        Object snake = resp.get("errors_count");
        if (snake instanceof Number) {
            return ((Number) snake).longValue();
        }
        return fallback;
    }

    private static Err parseErr(Object x) {
        Map<String, Object> m = FJson.asObj(x);
        Err e = new Err();
        e.category = FJson.str(m, "category", FJson.str(m, "cat"));
        e.clientId = FJson.str(m, "clientId");
        e.cloudId = FJson.str(m, "cloudId");
        // 契约字段是 reason；message 只作为个别网关改写字段名时的兼容（保留原因）
        e.reason = FJson.str(m, "reason", FJson.str(m, "message"));
        // 契约用 op 区分 upsert / delete
        e.delete = "delete".equalsIgnoreCase(FJson.str(m, "op").toLowerCase(Locale.ROOT));
        return e;
    }

    public List<Err> deleteErrors() {
        List<Err> out = new ArrayList<>();
        for (Err e : errors) {
            if (e.delete) {
                out.add(e);
            }
        }
        return out;
    }

    public boolean hasDeleteError() {
        return deleteFailed || !deleteErrors().isEmpty();
    }

    /**
     * 全成功判定（严格）：code==0 且无 errors 且 partial!=true 且没有 delete 失败，才允许清墓碑。
     * 部分失败（哪怕 upsert-only）不清墓碑：宁可下轮重复提交删除（服务端幂等），也不丢删除。
     */
    public boolean canClearTombstones() {
        return code == 0 && errors.isEmpty() && !partial && !deleteFailed;
    }

    /** 第一条删除失败的原因（409 时用于提示文案）。 */
    public String deleteReason() {
        for (Err e : deleteErrors()) {
            if (e.reason != null && !e.reason.isEmpty()) {
                return e.reason;
            }
        }
        return "";
    }

    /** 结果文案：「同步完成」/「部分失败 N 条」/「部分失败 N 条 · 删除未同步，稍后重试」。 */
    public String message() {
        if (errorsCount <= 0 && !deleteFailed) {
            // 正常成功码=0；非零业务码却没有任何明细属于异常响应，不能谎报「同步完成」
            return code == 0 ? "同步完成" : "同步未完成（服务端返回 code " + code + "）";
        }
        StringBuilder sb = new StringBuilder("部分失败 ").append(Math.max(errorsCount, 1)).append(" 条");
        if (hasDeleteError()) {
            sb.append(" · 删除未同步，稍后重试");
        }
        return sb.toString();
    }

    public Map<String, Object> toJson() {
        List<Object> list = new ArrayList<>();
        for (Err e : errors) {
            list.add(FJson.obj("category", e.category, "clientId", e.clientId, "cloudId", e.cloudId,
                    "reason", e.reason, "delete", e.delete));
        }
        return FJson.obj("partial", partial, "count", errorsCount, "code", code,
                "deleteFailed", deleteFailed, "errors", list);
    }

    /** 失败条目的 key 集合（category|identity），用于给退避表记账。 */
    public List<String> failureKeys() {
        List<String> out = new ArrayList<>();
        for (Err e : errors) {
            out.add(e.key());
        }
        return out;
    }

    public String reasonFor(String key) {
        for (Err e : errors) {
            if (key.equals(e.key())) {
                return e.reason;
            }
        }
        return "";
    }

    /** 详情文案：每行「类别 · 身份 · 原因」，最多 max 条。 */
    public String detailText(int max) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Err e : errors) {
            if (n >= max) {
                sb.append("… 还有 ").append(errors.size() - max).append(" 条");
                break;
            }
            if (n > 0) {
                sb.append('\n');
            }
            sb.append("· ").append(e.describe());
            n++;
        }
        return sb.toString();
    }
}
