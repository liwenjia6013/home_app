package com.home.assistant.data;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class Store {
    private static final String TAG = "Store";
    private static final String FILE = "family.json";
    private static final String BACKUP = "family-backup.zip";
    private static final String PREFS = "family_backup";
    private static final String KEY_CLOUD = "cloud";
    private static final String KEY_CLOUD_NAME = "cloudName";
    private static final String KEY_CLOUD_AT = "cloudAt";
    private static final String KEY_CLOUD_ERR = "cloudErr";
    private static final String KEY_AUTO = "auto";
    private static final long AUTO_GAP = 6L * 3600 * 1000;
    private static final java.util.concurrent.Executor AUTO = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.atomic.AtomicBoolean BUSY = new java.util.concurrent.atomic.AtomicBoolean();
    private static final String LEGACY_PREFS = "family_data";
    private static final String LEGACY_KEY = "json";
    private static final String ZIP = "application/zip";

    private static String lastSaved = "";

    // ponytail: 退出登录后同一进程里不能再落盘，否则 onPause 会把内存数据写回去
    private static boolean wiped;

    private Store() {
    }

    public static String lastSaved() {
        return lastSaved;
    }

    public static void save(Context context) {
        if (wiped) {
            return;
        }
        JSONObject root = toJson();
        File target = doc(context);
        File tmp = new File(target.getParentFile(), FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "save failed", e);
            return;
        }
        if (!tmp.renameTo(target)) {
            Log.w(TAG, "save failed: rename");
            return;
        }
        lastSaved = root.optString("savedAtText");
        autoBackup(context);
    }

    public static void wipe(Context context) {
        new File(context.getFilesDir(), FILE).delete();
        File[] docs = new File(context.getFilesDir(), "docs").listFiles();
        for (int i = 0; docs != null && i < docs.length; i++) {
            docs[i].delete();
        }
        new File(context.getFilesDir(), "avatar.jpg").delete();
        prefs(context).edit().clear().apply();
        wiped = true;
    }

    public static void load(Context context) {
        File f = doc(context);
        if (f.isFile()) {
            try (FileInputStream in = new FileInputStream(f)) {
                JSONObject root = new JSONObject(new String(readAll(in), StandardCharsets.UTF_8));
                apply(root);
                lastSaved = root.optString("savedAtText");
                if (Data.fillBirthdays() > 0) {
                    save(context);
                }
            } catch (Exception e) {
                Log.w(TAG, "load failed", e);
            }
            return;
        }
        SharedPreferences legacy = context.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE);
        String raw = legacy.getString(LEGACY_KEY, null);
        if (raw == null) {
            return;
        }
        try {
            apply(new JSONObject(raw));
            Data.fillBirthdays();
            save(context);
            legacy.edit().remove(LEGACY_KEY).apply();
        } catch (Exception e) {
            Log.w(TAG, "migrate failed", e);
        }
    }

    public static JSONObject toJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("schema", Data.SCHEMA);
            root.put("app", Data.APP);
            root.put("savedAt", System.currentTimeMillis());
            root.put("savedAtText", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date()));

            JSONObject p = new JSONObject();
            p.put("name", Data.PROPERTY.name);
            p.put("room", Data.PROPERTY.room);
            p.put("area", Data.PROPERTY.area);
            p.put("layout", Data.PROPERTY.layout);
            p.put("deliver", Data.PROPERTY.deliver);
            p.put("certNo", Data.PROPERTY.certNo);
            p.put("address", Data.PROPERTY.address);
            root.put("property", p);

            root.put("contracts", docs(Data.CONTRACTS));
            root.put("settings", Data.SETTINGS);
            root.put("certs", docs(Data.CERTS));
            root.put("updates", updates());
            root.put("notes", notes());
            root.put("members", members());
            root.put("reminders", reminders());
            root.put("bills", bills());
        } catch (Exception e) {
            Log.w(TAG, "toJson failed", e);
        }
        return root;
    }

    public static void apply(JSONObject root) throws Exception {
        JSONObject p = root.optJSONObject("property");
        if (p != null) {
            Data.PROPERTY.name = p.optString("name");
            Data.PROPERTY.room = p.optString("room");
            Data.PROPERTY.area = p.optString("area");
            Data.PROPERTY.layout = p.optString("layout");
            Data.PROPERTY.deliver = p.optString("deliver");
            Data.PROPERTY.certNo = p.optString("certNo");
            Data.PROPERTY.address = p.optString("address");
        }
        JSONArray contracts = root.optJSONArray("contracts");
        if (contracts != null) {
            readDocs(contracts, Data.CONTRACTS);
        }
        JSONArray certs = root.optJSONArray("certs");
        if (certs != null) {
            readDocs(certs, Data.CERTS);
        }
        JSONArray updates = root.optJSONArray("updates");
        if (updates != null) {
            Data.UPDATES.clear();
            for (int i = 0; i < updates.length(); i++) {
                JSONObject o = updates.getJSONObject(i);
                Data.UPDATES.add(new Data.Update(o.optString("who"), o.optString("what"), o.optString("when"), o.optLong("at")));
            }
        }
        JSONObject settings = root.optJSONObject("settings");
        Data.clearSettings();
        if (settings != null) {
            java.util.Iterator<String> keys = settings.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                Data.SETTINGS.put(k, settings.get(k));
            }
        }
        readNotes(root.optJSONArray("notes"));
        readMembers(root.optJSONArray("members"));
        readReminders(root.optJSONArray("reminders"));
        readBills(root.optJSONArray("bills"));
    }

    public static void merge(JSONObject root) throws Exception {
        JSONObject settings = root.optJSONObject("settings");
        if (settings != null) {
            java.util.Iterator<String> keys = settings.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                if (!Data.SETTINGS.has(k)) {
                    Data.SETTINGS.put(k, settings.get(k));
                }
            }
        }
        JSONObject p = root.optJSONObject("property");
        if (p != null) {
            Data.PROPERTY.name = pick(p, "name", Data.PROPERTY.name);
            Data.PROPERTY.room = pick(p, "room", Data.PROPERTY.room);
            Data.PROPERTY.area = pick(p, "area", Data.PROPERTY.area);
            Data.PROPERTY.layout = pick(p, "layout", Data.PROPERTY.layout);
            Data.PROPERTY.deliver = pick(p, "deliver", Data.PROPERTY.deliver);
            Data.PROPERTY.certNo = pick(p, "certNo", Data.PROPERTY.certNo);
            Data.PROPERTY.address = pick(p, "address", Data.PROPERTY.address);
        }
        mergeDocs(root.optJSONArray("contracts"), Data.CONTRACTS);
        mergeDocs(root.optJSONArray("certs"), Data.CERTS);
        mergeUpdates(root.optJSONArray("updates"));
        mergeNotes(root.optJSONArray("notes"));
        mergeMembers(root.optJSONArray("members"));
        mergeReminders(root.optJSONArray("reminders"));
        mergeBills(root.optJSONArray("bills"));
    }

    private static String pick(JSONObject o, String key, String fallback) {
        String v = o.optString(key);
        return v.isEmpty() ? fallback : v;
    }

    public static List<Data.Doc> allDocs() {
        List<Data.Doc> out = new ArrayList<>(Data.CONTRACTS);
        out.addAll(Data.CERTS);
        return out;
    }

    public static List<String> storedFiles() {
        List<String> out = new ArrayList<>();
        for (Data.Doc d : allDocs()) {
            if (d.hasFile()) {
                out.add(d.file);
            }
        }
        for (Data.Note n : Data.NOTES) {
            if (n.attachFile != null && !n.attachFile.isEmpty()) {
                out.add(n.attachFile);
            }
        }
        return out;
    }

    public static void exportTo(Context context, Uri target) throws Exception {
        File zip = exportZip(context);
        try (InputStream in = new FileInputStream(zip);
             OutputStream out = context.getContentResolver().openOutputStream(target)) {
            if (out == null) {
                throw new IllegalStateException("无法写入目标文件");
            }
            copy(in, out);
        }
    }

    public static File exportZip(Context context) throws Exception {
        File out = new File(context.getCacheDir(), "backup/" + BACKUP);
        File dir = out.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("无法创建临时目录");
        }
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
            zip.putNextEntry(new ZipEntry(FILE));
            zip.write(toJson().toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (String rel : storedFiles()) {
                File f = FileBox.file(context, rel);
                if (f == null || !f.isFile()) {
                    continue;
                }
                zip.putNextEntry(new ZipEntry(rel));
                try (InputStream in = new FileInputStream(f)) {
                    copy(in, zip);
                }
                zip.closeEntry();
            }
        }
        return out;
    }

    public static int importZip(Context context, InputStream in, boolean merge) throws Exception {
        JSONObject root = null;
        File docsDir = FileBox.docsDir(context);
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (FILE.equals(name)) {
                    root = new JSONObject(new String(readAll(zip), StandardCharsets.UTF_8));
                } else if (name.startsWith("docs/") && !name.contains("..")) {
                    File f = new File(context.getFilesDir(), name);
                    File parent = f.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        throw new IllegalStateException("无法创建档案目录");
                    }
                    try (FileOutputStream out = new FileOutputStream(f)) {
                        copy(zip, out);
                    }
                }
            }
        }
        if (root == null) {
            throw new IllegalStateException("不是家庭档案备份文件");
        }
        if (root.optInt("schema", 1) > Data.SCHEMA) {
            throw new IllegalStateException("备份来自更新版本，请先升级 App");
        }
        if (merge) {
            merge(root);
        } else {
            apply(root);
        }
        Data.fillBirthdays();
        save(context);
        Set<String> keep = new HashSet<>();
        for (String rel : storedFiles()) {
            keep.add(new File(rel).getName());
        }
        File[] files = docsDir.listFiles();
        for (int i = 0; files != null && i < files.length; i++) {
            if (!keep.contains(files[i].getName())) {
                files[i].delete();
            }
        }
        return allDocs().size();
    }

    public static Uri cloudFolder(Context context) {
        String raw = prefs(context).getString(KEY_CLOUD, null);
        return raw == null ? null : Uri.parse(raw);
    }

    public static String cloudName(Context context) {
        return prefs(context).getString(KEY_CLOUD_NAME, "未设置");
    }

    public static void setCloudFolder(Context context, Uri tree) {
        try {
            context.getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) {
            Log.w(TAG, "persist cloud folder failed", e);
        }
        prefs(context).edit().putString(KEY_CLOUD, tree.toString()).putString(KEY_CLOUD_NAME, cloudLabel(context, tree))
                .putString(KEY_CLOUD_ERR, "").apply();
    }

    public static boolean autoOn(Context context) {
        return prefs(context).getBoolean(KEY_AUTO, false);
    }

    public static void setAuto(Context context, boolean on) {
        prefs(context).edit().putBoolean(KEY_AUTO, on).apply();
        if (on) {
            autoBackup(context);
        }
    }

    public static String lastCloud(Context context) {
        long at = prefs(context).getLong(KEY_CLOUD_AT, 0);
        return at == 0 ? "还没备份过" : "上次备份 " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(at));
    }

    public static String cloudError(Context context) {
        return prefs(context).getString(KEY_CLOUD_ERR, "");
    }

    private static void autoBackup(Context context) {
        if (!autoOn(context) || cloudFolder(context) == null) {
            return;
        }
        long gap = System.currentTimeMillis() - prefs(context).getLong(KEY_CLOUD_AT, 0);
        if (gap < AUTO_GAP || !BUSY.compareAndSet(false, true)) {
            return;
        }
        final Context app = context.getApplicationContext();
        AUTO.execute(() -> {
            try {
                backupCloud(app);
            } catch (Exception e) {
                Log.w(TAG, "auto backup failed", e);
                prefs(app).edit().putString(KEY_CLOUD_ERR, cloudReason(e)).apply();
            } finally {
                BUSY.set(false);
            }
        });
    }

    public static String reason(Exception e) {
        return cloudReason(e);
    }

    private static String cloudReason(Exception e) {
        String m = e.getMessage() == null ? "" : e.getMessage();
        String low = m.toLowerCase(Locale.CHINA);
        if (low.contains("missing file")) {
            return "云端备份文件夹被删了，重新选一个位置";
        }
        if (low.contains("permission") || low.contains("unable to resolve")) {
            return "云端目录权限没了，重新选一个位置";
        }
        if (low.contains("no space") || low.contains("enospc")) {
            return "云端空间不足";
        }
        return m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    public static void backupCloud(Context context) throws Exception {
        File zip = exportZip(context);
        Uri target = cloudFile(context, true);
        try (InputStream in = new FileInputStream(zip);
             OutputStream out = context.getContentResolver().openOutputStream(target)) {
            if (out == null) {
                throw new IllegalStateException("无法写入云端目录");
            }
            copy(in, out);
        }
        lastSaved = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date());
        prefs(context).edit().putLong(KEY_CLOUD_AT, System.currentTimeMillis()).putString(KEY_CLOUD_ERR, "").apply();
    }

    public static void restoreCloud(Context context) throws Exception {
        Uri source = cloudFile(context, false);
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            if (in == null) {
                throw new IllegalStateException("无法读取云端备份");
            }
            importZip(context, in, false);
        }
    }

    private static Uri cloudFile(Context context, boolean create) throws Exception {
        Uri tree = cloudFolder(context);
        if (tree == null) {
            throw new IllegalStateException("还没设置云端备份位置");
        }
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId);
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        Uri found = null;
        try (Cursor cur = context.getContentResolver().query(children, cols, null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                if (BACKUP.equals(cur.getString(1))) {
                    found = DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0));
                    break;
                }
            }
        }
        if (found != null) {
            if (!create) {
                return found;
            }
            DocumentsContract.deleteDocument(context.getContentResolver(), found);
        }
        if (!create) {
            throw new IllegalStateException("云端还没有备份");
        }
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootId);
        Uri made = DocumentsContract.createDocument(context.getContentResolver(), parent, ZIP, BACKUP);
        if (made == null) {
            throw new IllegalStateException("无法在云端目录新建文件");
        }
        return made;
    }

    private static String cloudLabel(Context context, Uri tree) {
        try {
            Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            try (Cursor cur = context.getContentResolver().query(doc,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (cur != null && cur.moveToFirst()) {
                    return cur.getString(0);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "cloud label failed", e);
        }
        return tree.getLastPathSegment() == null ? "已选择文件夹" : tree.getLastPathSegment();
    }

    private static File doc(Context context) {
        return new File(context.getFilesDir(), FILE);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static JSONArray docs(List<Data.Doc> list) throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Doc d : list) {
            out.put(new JSONObject()
                    .put("id", d.id)
                    .put("name", d.name)
                    .put("note", d.note)
                    .put("date", d.date)
                    .put("size", d.size)
                    .put("file", d.file == null ? "" : d.file)
                    .put("remind", d.remind));
        }
        return out;
    }

    private static JSONArray updates() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Update u : Data.UPDATES) {
            out.put(new JSONObject()
                    .put("who", u.who)
                    .put("what", u.what)
                    .put("when", u.when)
                    .put("at", u.at));
        }
        return out;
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
                    .put("attach", n.attach == null ? "" : n.attach)
                    .put("attachFile", n.attachFile));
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
                    .put("repeatIndex", r.repeatIndex)
                    .put("date", r.date == null ? "" : r.date)
                    .put("time", r.time == null ? "" : r.time)
                    .put("tail", r.tail == null ? "" : r.tail));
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

    private static void readDocs(JSONArray array, List<Data.Doc> into) throws Exception {
        into.clear();
        mergeDocs(array, into);
    }

    private static void mergeDocs(JSONArray array, List<Data.Doc> into) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            String file = o.optString("file");
            Data.Doc d = new Data.Doc(o.optString("id"), o.optString("name"), o.optString("note"),
                    o.optString("date"), o.optLong("size"), file.isEmpty() ? null : file);
            d.remind = o.optBoolean("remind");
            int at = -1;
            for (int k = 0; k < into.size(); k++) {
                if (into.get(k).id.equals(d.id)) {
                    at = k;
                    break;
                }
            }
            if (at < 0) {
                into.add(d);
            } else {
                into.set(at, d);
            }
        }
    }

    private static void readNotes(JSONArray array) throws Exception {
        Data.NOTES.clear();
        mergeNotes(array);
    }

    private static void mergeNotes(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            String attach = o.optString("attach");
            String title = o.getString("title");
            Data.Note n = new Data.Note(title, o.getString("body"), o.getString("author"),
                    o.getString("time"), o.getBoolean("pinned"), attach.isEmpty() ? null : attach);
            n.attachFile = o.optString("attachFile");
            int at = -1;
            for (int k = 0; k < Data.NOTES.size(); k++) {
                if (Data.NOTES.get(k).title.equals(title)) {
                    at = k;
                    break;
                }
            }
            if (at < 0) {
                Data.NOTES.add(n);
            } else {
                Data.NOTES.set(at, n);
            }
        }
    }

    private static void readMembers(JSONArray array) throws Exception {
        Data.MEMBERS.clear();
        mergeMembers(array);
    }

    private static void mergeMembers(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            Data.Member m = new Data.Member(o.getString("name"), o.getString("role"),
                    o.getString("birth"), o.getString("id"));
            m.note = o.optString("note");
            JSONArray phones = o.optJSONArray("phones");
            for (int k = 0; phones != null && k < phones.length(); k++) {
                m.phones.add(phones.getString(k));
            }
            int at = -1;
            for (int k = 0; k < Data.MEMBERS.size(); k++) {
                if (Data.MEMBERS.get(k).name.equals(m.name)) {
                    at = k;
                    break;
                }
            }
            if (at < 0) {
                Data.MEMBERS.add(m);
            } else {
                Data.MEMBERS.set(at, m);
            }
        }
    }

    private static void readReminders(JSONArray array) throws Exception {
        Data.REMINDERS.clear();
        mergeReminders(array);
    }

    private static void mergeReminders(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            String title = o.getString("title");
            Data.Reminder r = new Data.Reminder(title, o.getString("note"), o.getString("when"),
                    o.getString("repeat"), o.optInt("repeatIndex", 1));
            r.date = o.optString("date", "");
            r.time = o.optString("time", "");
            r.tail = o.optString("tail", "");
            int at = -1;
            for (int k = 0; k < Data.REMINDERS.size(); k++) {
                if (Data.REMINDERS.get(k).title.equals(title)) {
                    at = k;
                    break;
                }
            }
            if (at < 0) {
                Data.REMINDERS.add(r);
            } else {
                Data.REMINDERS.set(at, r);
            }
        }
    }

    private static void readBills(JSONArray array) throws Exception {
        Data.BILLS.clear();
        mergeBills(array);
    }

    private static void mergeBills(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            String name = o.getString("name");
            Data.Bill b = new Data.Bill(name, o.getString("status"), o.getString("due"),
                    o.getInt("day"), o.getString("method"));
            b.paid = o.getBoolean("paid");
            int at = -1;
            for (int k = 0; k < Data.BILLS.size(); k++) {
                if (Data.BILLS.get(k).name.equals(name)) {
                    at = k;
                    break;
                }
            }
            if (at < 0) {
                Data.BILLS.add(b);
            } else {
                Data.BILLS.set(at, b);
            }
        }
    }

    private static void mergeUpdates(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            Data.Update u = new Data.Update(o.optString("who"), o.optString("what"), o.optString("when"), o.optLong("at"));
            boolean has = false;
            for (Data.Update x : Data.UPDATES) {
                has |= x.who.equals(u.who) && x.what.equals(u.what);
            }
            if (!has) {
                Data.UPDATES.add(u);
            }
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        copy(in, out);
        return out.toByteArray();
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }
}
