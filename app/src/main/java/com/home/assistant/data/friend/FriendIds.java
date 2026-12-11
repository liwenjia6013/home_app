package com.home.assistant.data.friend;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * 好友同步/提醒的稳定身份生成：32 位十六进制（16 字节 SecureRandom）。
 * 纯 JDK，便于单机断言格式与唯一性；Android 侧 Data.newUid() 直接委托这里。
 */
public final class FriendIds {
    private FriendIds() {
    }

    public static String newUid() {
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder(32);
        for (byte x : b) {
            sb.append(String.format(Locale.ROOT, "%02x", x));
        }
        return sb.toString();
    }
}
