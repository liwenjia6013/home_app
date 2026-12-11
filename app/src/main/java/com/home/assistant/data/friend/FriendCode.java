package com.home.assistant.data.friend;

import java.security.SecureRandom;

/**
 * 好友同步的 6 位确认码：组主生成，5 分钟有效，最多错 3 次即作废。
 * 纯 JDK（不过手持久化），码与会话密钥都不落盘、不写日志。
 */
public final class FriendCode {
    public static final long TTL_MS = 5 * 60 * 1000L;
    public static final int MAX_TRIES = 3;

    public enum Verdict { OK, WRONG, EXPIRED, LOCKED }

    private final String code;
    private final long createdAtMs;
    private int fails;
    private boolean locked;

    private FriendCode(String code, long createdAtMs) {
        this.code = code;
        this.createdAtMs = createdAtMs;
    }

    /** 组主生成：SecureRandom 取 000000–999999，补零到 6 位。 */
    public static FriendCode generate(long nowMs) {
        int n = new SecureRandom().nextInt(1000000);
        return new FriendCode(String.format(java.util.Locale.ROOT, "%06d", n), nowMs);
    }

    /** 测试/恢复用的固定码（仅同包与测试可见，不参与生产路径）。 */
    public static FriendCode of(String code, long nowMs) {
        return new FriendCode(code, nowMs);
    }

    public String code() {
        return code;
    }

    public boolean expired(long nowMs) {
        return nowMs - createdAtMs > TTL_MS;
    }

    public int fails() {
        return fails;
    }

    public boolean locked() {
        return locked;
    }

    /** 组主侧用：不掌握对方输入，只在 HMAC 校验失败时记一次失败。 */
    public Verdict recordFailure(long nowMs) {
        if (locked) {
            return Verdict.LOCKED;
        }
        if (expired(nowMs)) {
            locked = true;
            return Verdict.EXPIRED;
        }
        fails++;
        if (fails >= MAX_TRIES) {
            locked = true;
            return Verdict.LOCKED;
        }
        return Verdict.WRONG;
    }

    /** 校验一次输入：错误累计到 3 次后锁定，之后即使输入正确也返回 LOCKED。 */
    public Verdict verify(String input, long nowMs) {
        if (locked) {
            return Verdict.LOCKED;
        }
        if (expired(nowMs)) {
            locked = true;
            return Verdict.EXPIRED;
        }
        if (input == null || !input.equals(code)) {
            fails++;
            if (fails >= MAX_TRIES) {
                locked = true;
                return Verdict.LOCKED;
            }
            return Verdict.WRONG;
        }
        return Verdict.OK;
    }
}
