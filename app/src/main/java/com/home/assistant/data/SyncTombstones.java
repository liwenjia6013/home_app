package com.home.assistant.data;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 同步删除墓碑：独立 SharedPreferences，不进 family.json（避免污染导入导出）。
 * <p>
 * 身份键 = 类别 + client_id + 删除时间（at）。带时间戳是因为删 A 后再新增同名 A′，两条墓碑的
 * client_id 相同但 at 不同，清理/匹配时按 at 区分，不会误删 A′。
 * <p>
 * 容量上限 {@link #MAX}：同步成功由调用方逐条 {@link #clear}，超上限时自动清最旧。
 */
public final class SyncTombstones {
    private static final String PREFS = "sync_tombstones";
    private static final String KEY = "items";
    /** 待删清单容量上限：超出清最旧（头部最旧，尾部最新）。 */
    public static final int MAX = 500;

    /** 同步类别键（与云端 catalog.py CATEGORIES key 一致）。 */
    public static final String CAT_MEMBERS = "members";
    public static final String CAT_NOTES = "notes";
    public static final String CAT_BILLS = "bills";
    public static final String CAT_REMINDERS = "reminders";
    public static final String CAT_CONTRACTS = "contracts";
    public static final String CAT_CERTS = "certs";
    public static final String CAT_WELFARE = "welfare_cards";

    private SyncTombstones() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 记一条删除墓碑（删除记录前调用）。cloudId 为 null 表示尚未同步过云端。 */
    public static void mark(Context c, String category, String clientId, String cloudId) {
        JSONArray arr = load(c);
        JSONObject o = new JSONObject();
        try {
            o.put("category", category == null ? "" : category);
            o.put("clientId", clientId == null ? "" : clientId);
            o.put("cloudId", cloudId == null ? JSONObject.NULL : cloudId);
            o.put("at", System.currentTimeMillis());
        } catch (org.json.JSONException ignore) {
            return;
        }
        arr.put(o);
        while (arr.length() > MAX) {
            arr.remove(0);
        }
        prefs(c).edit().putString(KEY, arr.toString()).apply();
    }

    /** 全部待同步墓碑（按记录顺序，最旧在前）。 */
    public static JSONArray pending(Context c) {
        return load(c);
    }

    /** 同步成功后清除某一条（按类别 + clientId + 删除时间 at，精确匹配，避免误清新墓碑 A′）。 */
    public static void clear(Context c, String category, String clientId, long at) {
        JSONArray arr = load(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null
                    && (category == null ? "" : category).equals(o.optString("category"))
                    && (clientId == null ? "" : clientId).equals(o.optString("clientId"))
                    && at == o.optLong("at", -1)) {
                continue;
            }
            out.put(o);
        }
        prefs(c).edit().putString(KEY, out.toString()).apply();
    }

    /** 清空全部墓碑（清空数据时连墓碑一起清，见 Store.clearAll）。 */
    public static void clearAll(Context c) {
        prefs(c).edit().remove(KEY).apply();
    }

    /** 整体替换（同步成功后按客户端返回逐条清时用）。 */
    public static void replaceAll(Context c, JSONArray arr) {
        prefs(c).edit().putString(KEY, arr == null ? new JSONArray().toString() : arr.toString()).apply();
    }

    private static JSONArray load(Context c) {
        String s = prefs(c).getString(KEY, null);
        if (s == null) {
            return new JSONArray();
        }
        try {
            return new JSONArray(s);
        } catch (org.json.JSONException e) {
            return new JSONArray();
        }
    }

    /* ---------------- client_id 计算（墓碑与同步共用同一规则） ---------------- */

    /** 提醒的旧身份口径（云端历史 clientId）："{本地自增 id}:{标题}"。只在兼容云端历史记录时用。 */
    public static String legacyReminderClientId(Data.Reminder r) {
        return r.id + ":" + (r.title == null ? "" : r.title);
    }

    /**
     * 提醒：好友同步/云端新记录的本地身份 = 持久化 uid；没有 uid 返回空串。
     * S39 口径：无 uid 一律按新增处理，不退回 id:title 兜底；
     * legacy 口径只在 {@link #legacyReminderClientId} 里留给云端历史 clientId 兼容。
     */
    public static String reminderClientId(Data.Reminder r) {
        return r.uid == null ? "" : r.uid;
    }

    /** 合同/证件/附件 Doc：本地身份 = Doc.id（8 位随机）。 */
    public static String docClientId(Data.Doc d) {
        return d.id == null ? "" : d.id;
    }

    /** 成员：本地身份 = 归一后的姓名（trim + 全角空格归一；同名即同一人，S39.1）。 */
    public static String memberClientId(Data.Member m) {
        return normalizeName(m.name);
    }

    /** 姓名归一：复用纯 Java 版（同一实现，单机测试可直接测 FriendText）。 */
    public static String normalizeName(String name) {
        return com.home.assistant.data.friend.FriendText.normalizeName(name);
    }

    /** 备忘：本地身份 = 稳定 uid（为空时回退 title，兼容老墓碑）。 */
    public static String noteClientId(Data.Note n) {
        if (n.uid != null && !n.uid.isEmpty()) {
            return n.uid;
        }
        return n.title == null ? "" : n.title;
    }

    /** 账单：本地身份 = 名称（唯一键）。 */
    public static String billClientId(Data.Bill b) {
        return b.name == null ? "" : b.name;
    }

    /** 福利卡：本地身份 = 名称（唯一键）。 */
    public static String welfareClientId(Data.WelfareCard w) {
        return w.name == null ? "" : w.name;
    }
}
