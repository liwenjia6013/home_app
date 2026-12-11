package com.home.assistant.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 同步配置持久化（独立 SharedPreferences，不进 family.json）：
 * 服务器地址、token、账号、各类别游标（last_synced_at）、文件 sha256 映射、类别勾选、上次同步时间。
 */
public final class SyncPrefs {
    private static final String PREFS = "sync_prefs";
    private static final String K_SERVER = "server";
    private static final String K_TOKEN = "token";
    private static final String K_USER = "username";
    private static final String K_LAST_SYNC = "lastSyncAt";
    private static final String K_CURSOR = "cursor_";
    private static final String K_ENABLED = "sync_";
    private static final String K_FILE_HASH = "filehash_";
    private static final String K_AUTO = "autoSync";
    private static final String K_WIFI_ONLY = "wifiOnly";
    private static final String K_AUTO_ATTEMPT = "autoAttempt";
    private static final String K_QUARANTINE = "quarantine";
    private static final String K_PUSH_ERR = "pushErrors";
    private static final String K_PUSH_ERR_COUNT = "pushErrCount";
    private static final String K_PUSH_ERR_AT = "pushErrAt";

    private SyncPrefs() {
    }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String server(Context c) {
        return p(c).getString(K_SERVER, "");
    }

    public static void setServer(Context c, String v) {
        p(c).edit().putString(K_SERVER, v == null ? "" : v).apply();
    }

    public static String token(Context c) {
        return p(c).getString(K_TOKEN, "");
    }

    public static void setToken(Context c, String v) {
        p(c).edit().putString(K_TOKEN, v == null ? "" : v).apply();
    }

    public static String username(Context c) {
        return p(c).getString(K_USER, "");
    }

    public static void setUsername(Context c, String v) {
        p(c).edit().putString(K_USER, v == null ? "" : v).apply();
    }

    /** 自动同步最近一次的行内状态文案 + 时间（供同步设置页显示，空串=正常）。 */
    public static void setAutoState(Context c, String msg, long at) {
        p(c).edit().putString("autoState", msg == null ? "" : msg).putLong("autoStateAt", at).apply();
    }

    public static String autoState(Context c) {
        return p(c).getString("autoState", "");
    }

    /** 坏记录退避表（JSON）：连续失败到上限的记录先不再重推。 */
    public static String quarantine(Context c) {
        return p(c).getString(K_QUARANTINE, "");
    }

    public static void setQuarantine(Context c, String json) {
        p(c).edit().putString(K_QUARANTINE, json == null ? "" : json).apply();
    }

    /** 上次 push 的失败详情（errors[] 原样解析后的 JSON）+ 条数 + 时间。 */
    public static void setPushErrors(Context c, String json, int count, long at) {
        p(c).edit().putString(K_PUSH_ERR, json == null ? "" : json)
                .putInt(K_PUSH_ERR_COUNT, Math.max(0, count))
                .putLong(K_PUSH_ERR_AT, at).apply();
    }

    public static String pushErrors(Context c) {
        return p(c).getString(K_PUSH_ERR, "");
    }

    public static int pushErrorCount(Context c) {
        return p(c).getInt(K_PUSH_ERR_COUNT, 0);
    }

    public static long pushErrorAt(Context c) {
        return p(c).getLong(K_PUSH_ERR_AT, 0L);
    }

    /** 自动同步总开关（默认关）。 */
    public static boolean autoSync(Context c) {
        return p(c).getBoolean(K_AUTO, false);
    }

    public static void setAutoSync(Context c, boolean on) {
        p(c).edit().putBoolean(K_AUTO, on).apply();
    }

    /** 仅 Wi-Fi 自动同步（默认开）。 */
    public static boolean wifiOnly(Context c) {
        return p(c).getBoolean(K_WIFI_ONLY, true);
    }

    public static void setWifiOnly(Context c, boolean on) {
        p(c).edit().putBoolean(K_WIFI_ONLY, on).apply();
    }

    public static long lastSyncAt(Context c) {
        return p(c).getLong(K_LAST_SYNC, 0);
    }

    public static void setLastSyncAt(Context c, long v) {
        p(c).edit().putLong(K_LAST_SYNC, v).apply();
    }

    /** 游标语义版本：1=旧的时间戳游标，2=服务端 seq 游标。旧版本升级时一次性清零，避免时间戳与 seq 混比。 */
    public static void ensureCursorVersion(Context c) {
        int v = p(c).getInt("cursorVer", 1);
        if (v >= 2) {
            return;
        }
        android.content.SharedPreferences.Editor e = p(c).edit();
        for (String k : p(c).getAll().keySet()) {
            if (k.startsWith(K_CURSOR)) {
                e.remove(k);  // 旧时间戳游标作废：首轮按 since=0 全量拉一次
            }
        }
        e.putInt("cursorVer", 2).apply();
    }

    public static long cursor(Context c, String cat) {
        return p(c).getLong(K_CURSOR + cat, 0);
    }

    public static void setCursor(Context c, String cat, long v) {
        p(c).edit().putLong(K_CURSOR + cat, v).apply();
    }

    /** 类别是否参与同步（默认全开；updates 无此键）。 */
    public static boolean enabled(Context c, String cat) {
        return p(c).getBoolean(K_ENABLED + cat, true);
    }

    public static void setEnabled(Context c, String cat, boolean v) {
        p(c).edit().putBoolean(K_ENABLED + cat, v).apply();
    }

    /** docs/ 相对路径 → 云端 sha256（同时写反向映射 sha256 → rel）。 */
    public static String fileHash(Context c, String rel) {
        return p(c).getString(K_FILE_HASH + rel, "");
    }

    public static void setFileHash(Context c, String rel, String sha256) {
        String s = sha256 == null ? "" : sha256;
        p(c).edit().putString(K_FILE_HASH + rel, s)
                .putString(K_FILE_HASH + "rev_" + s, rel)  // 反向：sha256 → rel
                .apply();
    }

    public static void removeFileHash(Context c, String rel) {
        String s = p(c).getString(K_FILE_HASH + rel, "");
        p(c).edit().remove(K_FILE_HASH + rel).apply();
        if (!s.isEmpty()) {
            p(c).edit().remove(K_FILE_HASH + "rev_" + s).apply();
        }
    }

    /** 云端 sha256 → 本机 docs/ 相对路径（无则空）。 */
    public static String relOf(Context c, String sha256) {
        if (sha256 == null || sha256.isEmpty()) {
            return "";
        }
        return p(c).getString(K_FILE_HASH + "rev_" + sha256, "");
    }

    /** 记录「待下载」文件：sha256 → 原文件名（点开时按需下载）。 */
    public static void markPendingDownload(Context c, String sha256, String filename) {
        p(c).edit().putString("pending_" + sha256, filename == null ? "" : filename).apply();
    }

    public static String pendingFilename(Context c, String sha256) {
        return p(c).getString("pending_" + sha256, "");
    }

    public static void clearPendingDownload(Context c, String sha256) {
        p(c).edit().remove("pending_" + sha256).apply();
    }

    /** Doc.id → 待下载的 sha256（拉取后 file 置空，点开 DocDetail 时按此下载）。 */
    public static void markPendingDoc(Context c, String docId, String sha256) {
        p(c).edit().putString("pendingdoc_" + docId, sha256 == null ? "" : sha256).apply();
    }

    public static String pendingDocSha(Context c, String docId) {
        return p(c).getString("pendingdoc_" + docId, "");
    }

    public static void clearPendingDoc(Context c, String docId) {
        p(c).edit().remove("pendingdoc_" + docId).apply();
    }

    /** 退出登录：清 token/账号，保留服务器地址与类别勾选。 */
    public static void logout(Context c) {
        p(c).edit().remove(K_TOKEN).remove(K_USER).apply();
    }
}
