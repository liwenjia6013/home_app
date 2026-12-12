package com.home.assistant.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.UUID;

/**
 * 好友同步的本机配置：设备 ID、设备名、上次同步时间、记住的对方设备名。
 * 只记身份，不存会话密钥/确认码（需求 §6.6：密钥与码都不落盘）。
 */
public final class FriendPrefs {
    private static final String PREFS = "friend_sync";
    private static final String K_DEVICE_ID = "deviceId";
    private static final String K_DEVICE_NAME = "deviceName";
    private static final String K_LAST_SYNC = "lastSyncAt";
    private static final String K_PEER = "peerName";

    private FriendPrefs() {
    }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 稳定设备 ID：首次生成 UUID 后固定；冲突裁决的字典序比较用它。 */
    /** 强制改用 Wi-Fi Direct（跳过局域网优先），默认关。 */
    public static boolean forceP2p(Context c) {
        return p(c).getBoolean("forceP2p", false);
    }

    public static void setForceP2p(Context c, boolean on) {
        p(c).edit().putBoolean("forceP2p", on).apply();
    }

    public static String deviceId(Context c) {
        String id = p(c).getString(K_DEVICE_ID, "");
        if (id == null || id.isEmpty()) {
            id = UUID.randomUUID().toString();
            p(c).edit().putString(K_DEVICE_ID, id).apply();
        }
        return id;
    }

    /** 设备名：优先用户改过的名字，否则用机型。 */
    public static String deviceName(Context c) {
        String n = p(c).getString(K_DEVICE_NAME, "");
        if (n == null || n.isEmpty()) {
            String model = Build.MODEL == null ? "Android" : Build.MODEL.trim();
            return model.isEmpty() ? "Android 手机" : model;
        }
        return n;
    }

    public static void setDeviceName(Context c, String name) {
        p(c).edit().putString(K_DEVICE_NAME, name == null ? "" : name).apply();
    }

    public static long lastSyncAt(Context c) {
        return p(c).getLong(K_LAST_SYNC, 0L);
    }

    public static void markSynced(Context c) {
        p(c).edit().putLong(K_LAST_SYNC, System.currentTimeMillis()).apply();
    }

    public static String peerName(Context c) {
        return p(c).getString(K_PEER, "");
    }

    public static void setPeerName(Context c, String name) {
        p(c).edit().putString(K_PEER, name == null ? "" : name).apply();
    }
}
