package com.home.assistant.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

public final class Store {
    private static final String TAG = "Store";
    private static final String PREFS = "family_data";
    private static final String KEY = "json";

    private Store() {
    }

    public static void save(Context context) {
        JSONObject root = new JSONObject();
        try {
            root.put("notes", notes());
            root.put("members", members());
            root.put("reminders", reminders());
            root.put("bills", bills());
        } catch (Exception e) {
            Log.w(TAG, "save failed", e);
            return;
        }
        prefs(context).edit().putString(KEY, root.toString()).apply();
    }

    public static void load(Context context) {
        String raw = prefs(context).getString(KEY, null);
        if (raw == null) {
            return;
        }
        try {
            JSONObject root = new JSONObject(raw);
            readNotes(root.optJSONArray("notes"));
            readMembers(root.optJSONArray("members"));
            readReminders(root.optJSONArray("reminders"));
            readBills(root.optJSONArray("bills"));
        } catch (Exception e) {
            Log.w(TAG, "load failed", e);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONArray notes() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Note n : Data.NOTES) {
            out.put(new JSONObject()
                    .put("title", n.title)
                    .put("body", n.body)
                    .put("author", n.author)
                    .put("time", n.time)
                    .put("pinned", n.pinned)
                    .put("attach", n.attach == null ? "" : n.attach));
        }
        return out;
    }

    private static JSONArray members() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Member m : Data.MEMBERS) {
            out.put(new JSONObject()
                    .put("name", m.name)
                    .put("role", m.role)
                    .put("birth", m.birth)
                    .put("id", m.id)
                    .put("note", m.note)
                    .put("phones", new JSONArray(m.phones)));
        }
        return out;
    }

    private static JSONArray reminders() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Reminder r : Data.REMINDERS) {
            out.put(new JSONObject()
                    .put("title", r.title)
                    .put("note", r.note)
                    .put("when", r.when)
                    .put("repeat", r.repeat)
                    .put("repeatIndex", r.repeatIndex));
        }
        return out;
    }

    private static JSONArray bills() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Bill b : Data.BILLS) {
            out.put(new JSONObject()
                    .put("name", b.name)
                    .put("status", b.status)
                    .put("due", b.due)
                    .put("day", b.day)
                    .put("method", b.method)
                    .put("paid", b.paid));
        }
        return out;
    }

    private static void readNotes(JSONArray array) throws Exception {
        if (array == null || array.length() == 0) {
            return;
        }
        Data.NOTES.clear();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            String attach = o.optString("attach");
            Data.NOTES.add(new Data.Note(o.getString("title"), o.getString("body"),
                    o.getString("author"), o.getString("time"), o.getBoolean("pinned"),
                    attach.isEmpty() ? null : attach));
        }
    }

    private static void readMembers(JSONArray array) throws Exception {
        if (array == null || array.length() == 0) {
            return;
        }
        Data.MEMBERS.clear();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            Data.Member m = new Data.Member(o.getString("name"), o.getString("role"),
                    o.getString("birth"), o.getString("id"));
            m.note = o.optString("note");
            JSONArray phones = o.optJSONArray("phones");
            for (int k = 0; phones != null && k < phones.length(); k++) {
                m.phones.add(phones.getString(k));
            }
            Data.MEMBERS.add(m);
        }
    }

    private static void readReminders(JSONArray array) throws Exception {
        if (array == null || array.length() == 0) {
            return;
        }
        Data.REMINDERS.clear();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            Data.REMINDERS.add(new Data.Reminder(o.getString("title"), o.getString("note"),
                    o.getString("when"), o.getString("repeat"), o.optInt("repeatIndex", 1)));
        }
    }

    private static void readBills(JSONArray array) throws Exception {
        if (array == null || array.length() == 0) {
            return;
        }
        Data.BILLS.clear();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            Data.Bill b = new Data.Bill(o.getString("name"), o.getString("status"),
                    o.getString("due"), o.getInt("day"), o.getString("method"));
            b.paid = o.getBoolean("paid");
            Data.BILLS.add(b);
        }
    }
}
