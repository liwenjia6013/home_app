import com.home.assistant.data.friend.FJson;
import com.home.assistant.data.sync.SyncPushOutcome;
import com.home.assistant.data.sync.SyncQuarantine;

import java.util.Map;

/**
 * 云同步 push 结果处理的单机契约测试（按云侧 2026-12-11 实测契约）：
 * 全成功 200 / upsert 部分失败 200+errors[] / delete 失败 409+code:1003，以及坏记录退避表。
 * 纯 JDK，由 scripts/sync-push-selftest.sh 编译运行。
 */
public final class SyncPushSelfTest {
    private static int passed;
    private static int failed;

    /** 新契约样本：camelCase errorsCount + 非零业务 code + partial（HTTP 200，upsert 部分失败）。 */
    private static final String SAMPLE_PARTIAL_NEW = "{\"code\":1201,\"partial\":true,\"errorsCount\":1,"
            + "\"data\":{\"errors\":[{\"category\":\"members\",\"clientId\":\"坏\",\"cloudId\":\"\","
            + "\"reason\":\"fields 必须为对象\",\"op\":\"upsert\"}]}}";

    /** 旧契约样本：errors_count + code 0（保留一版兼容别名）。 */
    private static final String SAMPLE_PARTIAL_OLD = "{\"code\":0,\"partial\":true,\"errors_count\":1,"
            + "\"data\":{\"errors\":[{\"category\":\"members\",\"clientId\":\"坏\",\"cloudId\":\"\","
            + "\"reason\":\"fields 必须为对象\",\"op\":\"upsert\"}]}}";

    /** 云侧真实样本：delete 失败（HTTP 409，code 1003，已完成部分已提交）。 */
    private static final String SAMPLE_DELETE_409 = "{\"code\":1003,"
            + "\"data\":{\"errors\":[{\"category\":\"reminders\",\"clientId\":\"uid-reminder-1\","
            + "\"cloudId\":\"\",\"reason\":\"删除写入失败\",\"op\":\"delete\"}]}}";

    public static void main(String[] args) {
        testFullSuccess();
        testPartialNewContract();
        testPartialOldContract();
        testCountPreference();
        testDeleteConflict409();
        testQuarantine();
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** 分支 1：全成功（200，无 errors）——严格判定 code==0/无 errors/无 partial 才清墓碑。 */
    private static void testFullSuccess() {
        SyncPushOutcome withCode = SyncPushOutcome.parse(parse(
                "{\"code\":0,\"categories\":{\"members\":{\"upsert\":[{\"status\":\"accepted\"}]}}}"));
        check("success.code0", withCode.code == 0 && !withCode.partial && withCode.errors.isEmpty());
        check("success.can-clear-tombstones", withCode.canClearTombstones());
        check("success.message", "同步完成".equals(withCode.message()));

        // 服务端省略 code 时按 0 处理（老服务端/网关裁剪）
        SyncPushOutcome noCode = SyncPushOutcome.parse(parse(
                "{\"categories\":{\"members\":{\"upsert\":[{\"status\":\"accepted\"}]}}}"));
        check("success.no-code-defaults-0", noCode.code == 0 && noCode.canClearTombstones());

        // 非零 code 但没有任何 errors/partial：不能谎报完成，也不能清墓碑
        SyncPushOutcome oddCode = SyncPushOutcome.parse(parse("{\"code\":9,\"categories\":{}}"));
        check("success.nonzero-code-blocks-clear", !oddCode.canClearTombstones());
        check("success.nonzero-code-message", !"同步完成".equals(oddCode.message()));
    }

    /** 分支 2a：新契约（camelCase errorsCount + 非零 code + partial）——按部分失败处理，不整批失败。 */
    private static void testPartialNewContract() {
        SyncPushOutcome o = SyncPushOutcome.parse(parse(SAMPLE_PARTIAL_NEW));
        check("partialNew.flag", o.partial && o.errorsCount == 1 && o.code == 1201);
        check("partialNew.not-batch-failure", !o.hasDeleteError());
        check("partialNew.message", "部分失败 1 条".equals(o.message()));
        check("partialNew.strict-no-clear", !o.canClearTombstones());
        check("partialNew.detail", o.detailText(10).contains("members · 坏 · fields 必须为对象"));
    }

    /** 分支 2b：旧契约（errors_count + code 0）仍要解析，服务端去掉旧键后才切新键。 */
    private static void testPartialOldContract() {
        SyncPushOutcome o = SyncPushOutcome.parse(parse(SAMPLE_PARTIAL_OLD));
        check("partialOld.flag", o.partial && o.errorsCount == 1 && o.code == 0);
        check("partialOld.message", "部分失败 1 条".equals(o.message()));
        check("partialOld.strict-no-clear", !o.canClearTombstones());
    }

    /** 两个键同时出现时优先 camelCase。 */
    private static void testCountPreference() {
        String both = "{\"code\":0,\"partial\":true,\"errorsCount\":2,\"errors_count\":1,"
                + "\"data\":{\"errors\":[{\"category\":\"notes\",\"clientId\":\"n1\",\"reason\":\"a\",\"op\":\"upsert\"},"
                + "{\"category\":\"bills\",\"clientId\":\"b1\",\"reason\":\"b\",\"op\":\"upsert\"}]}}";
        SyncPushOutcome o = SyncPushOutcome.parse(parse(both));
        check("count.prefer-camel", o.errorsCount == 2 && o.errors.size() == 2);
    }

    /** 分支 3：delete 失败 409 + code 1003（data.errors[] op=delete）——墓碑保留、提示删除未同步。 */
    private static void testDeleteConflict409() {
        Map<String, Object> body = parse(SAMPLE_DELETE_409);
        SyncPushOutcome o = SyncPushOutcome.fromHttpFailure(409, body, true);
        check("delete409.delete-error", o.hasDeleteError() && o.deleteErrors().size() == 1 && o.code == 1003);
        check("delete409.cannot-clear-tombstones", !o.canClearTombstones());
        check("delete409.reason-from-server", "删除写入失败".equals(o.deleteReason()));
        check("delete409.detail", o.detailText(10).contains("reminders · uid-reminder-1 · 删除写入失败"));
        check("delete409.message", o.message().contains("删除未同步，稍后重试"));

        // 409 但本批没有墓碑：body 里明确 op=delete 时仍按删除失败处理
        SyncPushOutcome noTomb = SyncPushOutcome.fromHttpFailure(409, body, false);
        check("delete409.no-tomb-in-batch", noTomb.hasDeleteError() && !noTomb.canClearTombstones());

        // 409 无响应体 + 本批有墓碑：保持「删除未同步」，墓碑不清
        SyncPushOutcome emptyBody = SyncPushOutcome.fromHttpFailure(409, null, true);
        check("delete409.empty-body", emptyBody.hasDeleteError() && !emptyBody.canClearTombstones()
                && emptyBody.message().contains("删除未同步，稍后重试"));

        // 非 2xx 但没墓碑：不冒充删除失败（交给普通失败路径）
        SyncPushOutcome noTomb500 = SyncPushOutcome.fromHttpFailure(500, null, false);
        check("delete409.non-conflict-no-tomb", !noTomb500.hasDeleteError());
    }

    /** 分支 4：坏记录退避——连续失败 3 次后跳过，恢复后重新尝试。 */
    private static void testQuarantine() {
        SyncQuarantine q = new SyncQuarantine();
        check("quarantine.not-skip-at-first", !q.skip("members", "妈妈"));
        q.record("members", "妈妈", "字段缺失");
        q.record("members", "妈妈", "字段缺失");
        check("quarantine.skip-after-2-still-false", !q.skip("members", "妈妈"));
        q.record("members", "妈妈", "字段缺失");
        check("quarantine.skip-after-3", q.skip("members", "妈妈") && q.fails("members", "妈妈") == 3);
        check("quarantine.other-record-independent", !q.skip("members", "爸爸"));

        SyncQuarantine round = SyncQuarantine.parse(q.toJson());
        check("quarantine.roundtrip", round.skip("members", "妈妈") && round.size() == 1);
        round.clear("members", "妈妈");
        check("quarantine.clear", !round.skip("members", "妈妈") && round.size() == 0);

        SyncQuarantine keyed = SyncQuarantine.parse(
                "{\"items\":{\"members|妈妈\":{\"fails\":3,\"reason\":\"字段缺失\"}}}");
        check("quarantine.recordKey", keyed.skip("members", "妈妈"));
    }

    private static Map<String, Object> parse(String json) {
        return FJson.asObj(FJson.parse(json));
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
