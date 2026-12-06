package com.home.assistant.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 验证方式（app_lock）：独立 SharedPreferences，不进 family.json、不进 ZIP、不被「清空数据」清掉。
 * mode 0 关闭 / 1 手机锁屏验证 / 2 六位密码；密码的哈希/校验委托给纯 Java 的 {@link Pbkdf2}，本类只做 prefs 持久化与失败计数/锁定。
 */
public final class AppLock {
    public static final int MODE_OFF = 0;
    public static final int MODE_KEYGUARD = 1;
    public static final int MODE_PIN = 2;

    private static final String PREFS = "app_lock";
    private static final String K_MODE = "mode";
    private static final String K_SALT = "salt";
    private static final String K_HASH = "hash";
    private static final String K_FAIL = "failCount";
    private static final String K_LOCK = "lockUntil";
    private static final int MAX_FAIL = 5;
    private static final long LOCK_MS = 30_000L;

    private AppLock() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 当前档位（0/1/2）。首次读取时从旧 fingerprint 迁移（true→锁屏、false→关闭），之后旧键不再读。 */
    public static int mode(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains(K_MODE)) {
            int m = Data.on("fingerprint", true) ? MODE_KEYGUARD : MODE_OFF;
            p.edit().putInt(K_MODE, m).apply();
            return m;
        }
        int m = p.getInt(K_MODE, MODE_OFF);
        return (m == MODE_OFF || m == MODE_KEYGUARD || m == MODE_PIN) ? m : MODE_OFF;
    }

    public static void setMode(Context c, int mode) {
        prefs(c).edit().putInt(K_MODE, mode).apply();
    }

    public static boolean hasPin(Context c) {
        return !prefs(c).getString(K_HASH, "").isEmpty();
    }

    /** 校验 6 位密码（常量时间比较）。 */
    public static boolean verify(Context c, String pin) {
        SharedPreferences p = prefs(c);
        return Pbkdf2.matches(pin, p.getString(K_SALT, ""), p.getString(K_HASH, ""));
    }

    /** 设置 6 位密码（生成新盐 + hash，清失败计数）。 */
    public static void setPin(Context c, String pin) {
        String salt = Pbkdf2.newSalt();
        prefs(c).edit()
                .putString(K_SALT, salt)
                .putString(K_HASH, Pbkdf2.hash(pin, salt))
                .putInt(K_FAIL, 0)
                .putLong(K_LOCK, 0)
                .apply();
    }

    /** 剩余可尝试次数（锁定期内为 0）。 */
    public static int remainingAttempts(Context c) {
        SharedPreferences p = prefs(c);
        if (System.currentTimeMillis() < p.getLong(K_LOCK, 0)) {
            return 0;
        }
        return Math.max(0, MAX_FAIL - p.getInt(K_FAIL, 0));
    }

    public static long lockUntil(Context c) {
        return prefs(c).getLong(K_LOCK, 0);
    }

    /** 记一次失败；累计满 5 次锁定 30 秒并清零计数。 */
    public static void recordFail(Context c) {
        SharedPreferences p = prefs(c);
        int fail = p.getInt(K_FAIL, 0) + 1;
        if (fail >= MAX_FAIL) {
            p.edit().putInt(K_FAIL, 0).putLong(K_LOCK, System.currentTimeMillis() + LOCK_MS).apply();
        } else {
            p.edit().putInt(K_FAIL, fail).apply();
        }
    }

    public static void resetFail(Context c) {
        prefs(c).edit().putInt(K_FAIL, 0).putLong(K_LOCK, 0).apply();
    }
}
