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

    /** 云侧给的真实样本 1：upsert 部分失败（HTTP 200）。 */
    private static final String SAMPLE_PARTIAL_200 = "{\"partial\":true,\"errors_count\":1,"
            + "\"data\":{\"errors\":[{\"category\":\"members\",\"clientId\":\"坏\",\"cloudId\":\"\","
            + "\"reason\":\"fields 必须为对象\",\"op\":\"upsert\"}]}}";

    /** 云侧给的真实样本 2：delete 失败（HTTP 409，code 1003，已完成部分已提交）。 */
    private static final String SAMPLE_DELETE_409 = "{\"code\":1003,"
            + "\"data\":{\"errors\":[{\"category\":\"reminders\",\"clientId\":\"uid-reminder-1\","
            + "\"cloudId\":\"\",\"reason\":\"删除写入失败\",\"op\":\"delete\"}]}}";

    public static void main(String[] args) {
        testFullSuccess();
        testUpsertPartial200();
        testDeleteConflict409();
        testQuarantine();
        System.out.println();
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** 分支 1：全成功（200，无 errors 字段）——「同步完成」、墓碑可清。 */
    private static void testFullSuccess() {
        Map<String, Object> resp = parse("{\"categories\":{\"members\":{\"upsert\":[{\"status\":\"accepted\"}]}}}");
        SyncPushOutcome o = SyncPushOutcome.parse(resp);
        check("success.not-partial", !o.partial && o.errorsCount == 0 && o.errors.isEmpty());
        check("success.can-clear-tombstones", o.canClearTombstones());
        check("success.message", "同步完成".equals(o.message()));
    }

    /** 分支 2：200 + 顶层 partial/errors_count + data.errors[]（op=upsert）——部分失败、删除照清。 */
    private static void testUpsertPartial200() {
        SyncPushOutcome o = SyncPushOutcome.parse(parse(SAMPLE_PARTIAL_200));
        check("partial200.flag", o.partial && o.errorsCount == 1);
        check("partial200.error-fields", o.errors.size() == 1
                && "members".equals(o.errors.get(0).category)
                && "坏".equals(o.errors.get(0).clientId)
                && "fields 必须为对象".equals(o.errors.get(0).reason)
                && !o.errors.get(0).delete);
        check("partial200.no-delete-error", !o.hasDeleteError() && o.canClearTombstones());
        check("partial200.message", "部分失败 1 条".equals(o.message()));
        check("partial200.detail", o.detailText(10).contains("members · 坏 · fields 必须为对象"));
        check("partial200.failure-key", o.failureKeys().contains("members|坏")
                && "fields 必须为对象".equals(o.reasonFor("members|坏")));
    }

    /** 分支 3：delete 失败 409 + code 1003（data.errors[] op=delete）——墓碑保留、提示删除未同步。 */
    private static void testDeleteConflict409() {
        Map<String, Object> body = parse(SAMPLE_DELETE_409);
        SyncPushOutcome o = SyncPushOutcome.fromHttpFailure(409, body, true);
        check("delete409.delete-error", o.hasDeleteError() && o.deleteErrors().size() == 1);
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
