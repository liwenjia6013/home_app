package com.home.assistant.data.friend;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 好友同步的应用层加密：PBKDF2-HMAC-SHA256(code, salt, 100000) → 256-bit key；
 * AES-256-GCM 每消息随机 12 字节 nonce，序号写进 AAD 防重放；握手用 HMAC-SHA256 证明。
 * 纯 JDK，可在主机侧直接单测。
 */
public final class FriendCrypto {
    public static final int ITERATIONS = 100000;
    public static final int KEY_BITS = 256;
    private static final int NONCE_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RND = new SecureRandom();

    private FriendCrypto() {
    }

    public static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RND.nextBytes(b);
        return b;
    }

    public static String newSalt() {
        return b64(randomBytes(16));
    }

    public static String b64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    public static byte[] unb64(String s) {
        return Base64.getDecoder().decode(s);
    }

    /** PBKDF2-HMAC-SHA256(code, salt, 100000) → 32 字节会话密钥。 */
    public static byte[] deriveKey(String code, String saltB64) {
        try {
            PBEKeySpec spec = new PBEKeySpec((code == null ? "" : code).toCharArray(),
                    unb64(saltB64), ITERATIONS, KEY_BITS);
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            spec.clearPassword();
            return k;
        } catch (Exception e) {
            throw new IllegalStateException("derive key failed", e);
        }
    }

    /** 握手证明：HMAC-SHA256(key, "hello|deviceId|nonce")，Base64。 */
    public static String proof(byte[] key, String deviceId, String nonce) {
        return hmacB64(key, "hello|" + deviceId + "|" + nonce);
    }

    public static String hmacB64(byte[] key, String msg) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return b64(mac.doFinal(msg.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("hmac failed", e);
        }
    }

    public static boolean verifyProof(byte[] key, String deviceId, String nonce, String got) {
        if (got == null || got.isEmpty()) {
            return false;
        }
        try {
            return MessageDigest.isEqual(unb64(proof(key, deviceId, nonce)), unb64(got));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 单向加密通道：每条消息带自增序号（写进 AAD 并前置到明文帧），接收侧只接受更大的序号，
     * 重放/乱序直接抛 SecurityException。
     */
    public static final class Channel {
        private final byte[] key;
        private long sendSeq;
        private long recvSeq;

        public Channel(byte[] key) {
            this.key = key;
        }

        /** 加密一条 JSON：返回 Base64(seq(8) || nonce(12) || ciphertext+tag)。 */
        public String seal(String plain) {
            try {
                long seq = ++sendSeq;
                byte[] seqBytes = longBytes(seq);
                byte[] nonce = randomBytes(NONCE_LEN);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                        new GCMParameterSpec(TAG_BITS, nonce));
                c.updateAAD(seqBytes);
                byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
                byte[] out = new byte[8 + NONCE_LEN + ct.length];
                System.arraycopy(seqBytes, 0, out, 0, 8);
                System.arraycopy(nonce, 0, out, 8, NONCE_LEN);
                System.arraycopy(ct, 0, out, 8 + NONCE_LEN, ct.length);
                return b64(out);
            } catch (Exception e) {
                throw new IllegalStateException("seal failed", e);
            }
        }

        /** 解密一条消息；序号不大于已收到的最大序号时视为重放，抛 SecurityException。 */
        public String open(String b64Frame) throws SecurityException {
            try {
                byte[] frame = unb64(b64Frame);
                if (frame.length < 8 + NONCE_LEN + 16) {
                    throw new SecurityException("frame too short");
                }
                long seq = bytesLong(frame, 0);
                if (seq <= recvSeq) {
                    throw new SecurityException("replay seq " + seq);
                }
                byte[] seqBytes = new byte[8];
                System.arraycopy(frame, 0, seqBytes, 0, 8);
                byte[] nonce = new byte[NONCE_LEN];
                System.arraycopy(frame, 8, nonce, 0, NONCE_LEN);
                byte[] ct = new byte[frame.length - 8 - NONCE_LEN];
                System.arraycopy(frame, 8 + NONCE_LEN, ct, 0, ct.length);
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                        new GCMParameterSpec(TAG_BITS, nonce));
                c.updateAAD(seqBytes);
                String plain = new String(c.doFinal(ct), StandardCharsets.UTF_8);
                recvSeq = seq;
                return plain;
            } catch (SecurityException e) {
                throw e;
            } catch (Exception e) {
                throw new SecurityException("decrypt failed", e);
            }
        }
    }

    private static byte[] longBytes(long v) {
        byte[] b = new byte[8];
        for (int i = 7; i >= 0; i--) {
            b[i] = (byte) (v & 0xff);
            v >>>= 8;
        }
        return b;
    }

    private static long bytesLong(byte[] b, int off) {
        long v = 0;
        for (int i = 0; i < 8; i++) {
            v = (v << 8) | (b[off + i] & 0xffL);
        }
        return v;
    }
}
