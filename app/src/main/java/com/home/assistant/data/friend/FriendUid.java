package com.home.assistant.data.friend;

/**
 * 提醒 uid 的解析规则（纯 JDK，便于单机断言「云端不回显 uid 时不漂移」）。
 *
 * uid 是**设备本地身份**：云端 catalog 不承载它（json_keys 里没有 uid，写入与拉取都会被丢掉），
 * 所以云端拉取时不能无条件重新生成，必须按 cloudId 命中本机记录并保留原 uid；
 * 只有本地新建、老数据首次迁移、以及确实是新 cloudId 的首次落地，才生成一次。
 * 好友同步跨设备匹配顺序：cloudId → uid → 新增。
 */
public final class FriendUid {
    private FriendUid() {
    }

    public static boolean isUid(String s) {
        return s != null && s.matches("[0-9a-f]{32}");
    }

    /** resolve 这一步是否「真的生成」了新 uid：本机与来方都没有合法 uid 才是。 */
    public static boolean isGenerated(String existingUid, String incomingUid) {
        return !isUid(existingUid) && !isUid(incomingUid);
    }

    /**
     * 拉取/合并时的 uid 决策：
     * 1) 本机已有合法 uid → 保留（云端不回显也不会漂移）；
     * 2) 对端/云端带来了合法 uid → 采用；
     * 3) 都没有（确实是新记录）→ 生成一次。
     */
    public static String resolve(String existingUid, String incomingUid) {
        if (isUid(existingUid)) {
            return existingUid;
        }
        if (isUid(incomingUid)) {
            return incomingUid;
        }
        return FriendIds.newUid();
    }
}
