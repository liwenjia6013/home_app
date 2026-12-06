package com.home.assistant.data;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** 6 位密码的 PBKDF2 哈希/校验：纯 Java、无 Android 依赖，便于数据侧离线直测。 */
public final class Pbkdf2 {
    public static final int ITERATIONS = 120000;
    public static final int KEY_BITS = 256;

    private Pbkdf2() {
    }

    /** 生成 16 字节随机盐，返回 Base64。 */
    public static String newSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    /** 用盐对密码做 PBKDF2WithHmacSHA256，返回 Base64 哈希。 */
    public static String hash(String pin, String saltB64) {
        try {
            byte[] salt = Base64.getDecoder().decode(saltB64);
            PBEKeySpec spec = new PBEKeySpec((pin == null ? "" : pin).toCharArray(), salt, ITERATIONS, KEY_BITS);
            byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(key);
        } catch (Exception e) {
            throw new RuntimeException("pbkdf2 failed", e);
        }
    }

    /** 常量时间比较密码与 Base64 盐/哈希。 */
    public static boolean matches(String pin, String saltB64, String hashB64) {
        if (saltB64 == null || hashB64 == null || saltB64.isEmpty() || hashB64.isEmpty()) {
            return false;
        }
        try {
            byte[] want = Base64.getDecoder().decode(hashB64);
            byte[] got = Base64.getDecoder().decode(hash(pin, saltB64));
            return MessageDigest.isEqual(want, got);
        } catch (Exception e) {
            return false;
        }
    }
}
