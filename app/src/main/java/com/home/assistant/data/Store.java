package com.home.assistant.data;

import android.content.ContentResolver;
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
    private static final String BACKUP_TMP = "family-backup.tmp";
    private static final String PREFS = "family_backup";
    private static final String KEY_CLOUD = "cloud";
    private static final String KEY_CLOUD_NAME = "cloudName";
    private static final String KEY_CLOUD_AT = "cloudAt";
    private static final String KEY_CLOUD_ERR = "cloudErr";
    private static final String KEY_AUTO = "auto";
    private static final String KEY_TS_BACKFILLED = "tsBackfilled";
    private static final long AUTO_GAP = 6L * 3600 * 1000;
    private static final java.util.concurrent.Executor AUTO = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static final java.util.concurrent.atomic.AtomicBoolean BUSY = new java.util.concurrent.atomic.AtomicBoolean();
    /** 导入互斥：连点两次会两个线程同时解压同一份备份。 */
    private static final java.util.concurrent.atomic.AtomicBoolean IMPORTING = new java.util.concurrent.atomic.AtomicBoolean();
    private static final String LEGACY_PREFS = "family_data";
    private static final String LEGACY_KEY = "json";
    private static final String ZIP = "application/zip";

    private static String lastSaved = "";
    /** family.json 顶层 savedAt（ms）；存量迁移 updatedAtMs 时用它兜底。 */
    private static long lastSavedAtMs = 0;
    private static final long SAVE_ERR_GAP = 60_000L;
    private static volatile String saveError = "";
    private static volatile long saveErrorAt = 0;

    // ponytail: 退出登录后同一进程里不能再落盘，否则 onPause 会把内存数据写回去
    private static boolean wiped;

    private Store() {
    }

    public static String lastSaved() {
        return lastSaved;
    }

    /** family.json 顶层 savedAt（ms）；存量迁移 updatedAtMs 兜底用。 */
    public static long lastSavedAtMs() {
        return lastSavedAtMs;
    }

    /** 存量迁移：给所有 updatedAtMs==0 的记录补 fallbackMs（只补空值，不覆盖已有时间戳）。 */
    public static void backfillTimestamps(long fallbackMs) {
        if (fallbackMs <= 0) {
            return;
        }
        for (Data.Member m : Data.MEMBERS) {
            if (m.updatedAtMs == 0) {
                m.updatedAtMs = fallbackMs;
            }
        }
        for (Data.Note n : Data.NOTES) {
            if (n.updatedAtMs == 0) {
                n.updatedAtMs = fallbackMs;
            }
        }
        for (Data.Bill b : Data.BILLS) {
            if (b.updatedAtMs == 0) {
                b.updatedAtMs = fallbackMs;
            }
        }
        for (Data.Reminder r : Data.REMINDERS) {
            if (r.updatedAtMs == 0) {
                r.updatedAtMs = fallbackMs;
            }
        }
        for (Data.Doc d : Data.CONTRACTS) {
            if (d.updatedAtMs == 0) {
                d.updatedAtMs = fallbackMs;
            }
        }
        for (Data.Doc d : Data.CERTS) {
            if (d.updatedAtMs == 0) {
                d.updatedAtMs = fallbackMs;
            }
        }
        for (Data.WelfareCard w : Data.WELFARE) {
            if (w.updatedAtMs == 0) {
                w.updatedAtMs = fallbackMs;
            }
        }
        if (Data.PROPERTY.updatedAtMs == 0) {
            Data.PROPERTY.updatedAtMs = fallbackMs;
        }
        if (Data.ME.updatedAtMs == 0) {
            Data.ME.updatedAtMs = fallbackMs;
        }
    }

    /** 是否已做过 savedAt 兜底迁移（迁移一次后不再用 savedAt 兜底，避免旧记录被全局保存时间刷成假新）。 */
    public static boolean timestampsBackfilled(Context c) {
        return prefs(c).getBoolean(KEY_TS_BACKFILLED, false);
    }

    public static void markTimestampsBackfilled(Context c) {
        prefs(c).edit().putBoolean(KEY_TS_BACKFILLED, true).apply();
    }

    public static boolean save(Context context) {
        if (wiped) {
            return true;
        }
        JSONObject root = toJson();
        File target = doc(context);
        File tmp = new File(target.getParentFile(), FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
        } catch (Exception e) {
            noteSaveError(e);
            tmp.delete();
            return false;
        }
        if (!tmp.renameTo(target)) {
            noteSaveError(new IllegalStateException("rename failed"));
            tmp.delete();
            return false;
        }
        lastSaved = root.optString("savedAtText");
        lastSavedAtMs = root.optLong("savedAt", System.currentTimeMillis());
        saveError = "";
        autoBackup(context);
        // 数据变更后立即刷一次桌面小组件（新增/修改/删除提醒、生日立即可见，不必等次日）
        com.home.assistant.widget.ReminderWidgetProvider.broadcastRefresh(context);
        return true;
    }

    // 写盘失败要能被界面看到，而不是只写日志。
    // 原因留在内存里直到下一次成功写盘（失败本身可能间隔很短，一分钟内只记一次，避免刷屏）。
    private static void noteSaveError(Exception e) {
        Log.w(TAG, "save failed", e);
        long now = System.currentTimeMillis();
        if (saveError.isEmpty() || now - saveErrorAt >= SAVE_ERR_GAP) {
            saveError = "上次保存没成功（磁盘空间不足？），请先导出备份";
            saveErrorAt = now;
        }
    }

    public static String saveError() {
        return saveError;
    }

    public static long saveErrorAt() {
        return saveErrorAt;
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

    /** 清空数据（保留验证方式）：删 family.json/docs/头像、清云端配置与通知标记、清内存、写回空数据。 */
    public static void clearAll(Context context) {
        new File(context.getFilesDir(), FILE).delete();
        File[] docs = new File(context.getFilesDir(), "docs").listFiles();
        for (int i = 0; docs != null && i < docs.length; i++) {
            docs[i].delete();
        }
        new File(context.getFilesDir(), "avatar.jpg").delete();
        prefs(context).edit().clear().apply();
        Notify.clearAsked(context);
        SyncTombstones.clearAll(context);
        Data.clearAll();
        // 解除「进程内不再落盘」保护：否则后续编辑全部不保存
        wiped = false;
        save(context);
        // 清空后立即重排：取消已排的提醒/生日闹钟，别等它到点才发现无提醒
        Notify.reschedule(context);
    }

    private static void quarantine(File f) {
        if (f == null || !f.isFile()) {
            return;
        }
        File bad = new File(f.getParentFile(), FILE + ".bad");
        bad.delete();
        if (!f.renameTo(bad)) {
            Log.w(TAG, "quarantine failed");
        }
    }

    public static void load(Context context) {
        File f = doc(context);
        if (f.isFile()) {
            try (FileInputStream in = new FileInputStream(f)) {
                JSONObject root = new JSONObject(new String(readAll(in), StandardCharsets.UTF_8));
                apply(root);
                lastSaved = root.optString("savedAtText");
                lastSavedAtMs = root.optLong("savedAt", 0);
                Data.CORRUPT = false;
                boolean needSave = Data.fillBirthdays() > 0;
                // 存量迁移：升级后首次加载给无时间戳记录补 updatedAtMs（savedAt 兜底），迁移一次后不再兜底
                if (!timestampsBackfilled(context)) {
                    long fallback = lastSavedAtMs > 0 ? lastSavedAtMs : System.currentTimeMillis();
                    backfillTimestamps(fallback);
                    markTimestampsBackfilled(context);
                    needSave = true;
                }
                if (needSave) {
                    save(context);
                }
            } catch (Exception e) {
                Log.w(TAG, "load failed", e);
                // 解析失败时内存里只剩半份数据，界面必须提示「本机数据损坏、可云端恢复」；
                // 原文件改名留档，不直接覆盖也不删，用户还有恢复机会
                quarantine(f);
                Data.CORRUPT = true;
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
            Data.CORRUPT = false;
            Data.fillBirthdays();
            if (!timestampsBackfilled(context)) {
                backfillTimestamps(System.currentTimeMillis());
                markTimestampsBackfilled(context);
            }
            save(context);
            legacy.edit().remove(LEGACY_KEY).apply();
        } catch (Exception e) {
            Log.w(TAG, "migrate failed", e);
            Data.CORRUPT = true;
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
            p.put("address", Data.PROPERTY.address);
            if (Data.PROPERTY.updatedAtMs > 0) {
                p.put("updatedAtMs", Data.PROPERTY.updatedAtMs);
            }
            root.put("property", p);

            root.put("contracts", docs(Data.CONTRACTS));
            root.put("settings", Data.SETTINGS);
            root.put("certs", docs(Data.CERTS));
            root.put("updates", updates());
            root.put("notes", notes());
            root.put("members", members());
            root.put("reminders", reminders());
            root.put("bills", bills());
            root.put("me", me());
            root.put("welfare", welfare());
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
            Data.PROPERTY.address = p.optString("address");
            Data.PROPERTY.updatedAtMs = p.optLong("updatedAtMs", 0);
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
        readMe(root.optJSONObject("me"));
        readWelfare(root.optJSONArray("welfare"));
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
            Data.PROPERTY.address = pick(p, "address", Data.PROPERTY.address);
            Data.PROPERTY.updatedAtMs = Math.max(Data.PROPERTY.updatedAtMs, p.optLong("updatedAtMs", 0));
        }
        mergeDocs(root.optJSONArray("contracts"), Data.CONTRACTS);
        mergeDocs(root.optJSONArray("certs"), Data.CERTS);
        mergeUpdates(root.optJSONArray("updates"));
        mergeNotes(root.optJSONArray("notes"));
        mergeMembers(root.optJSONArray("members"));
        mergeReminders(root.optJSONArray("reminders"));
        mergeBills(root.optJSONArray("bills"));
        mergeWelfare(root.optJSONArray("welfare"));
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

    /** 一条笔记引用的全部文件：attachments + 正文 image/file 块（删除笔记/清理时一起删）。 */
    public static List<Data.Doc> noteFiles(Data.Note n) {
        List<Data.Doc> out = new ArrayList<>(n.attachments);
        for (Data.NoteBlock b : n.blocks) {
            if (b.doc != null) {
                out.add(b.doc);
            }
        }
        return out;
    }

    /** 文件路径是否还被某条笔记引用（删除单个文件前查，避免删掉被 attachment+block 重复引用的文件）。 */
    /** 全量「持有原文件」的 Doc 引用：合同 + 证件 + 笔记附件 + 笔记正文 image/file 块。 */
    public static List<Data.Doc> allDocRefs() {
        List<Data.Doc> out = new ArrayList<>(Data.CONTRACTS);
        out.addAll(Data.CERTS);
        for (Data.Note n : Data.NOTES) {
            out.addAll(n.attachments);
            for (Data.NoteBlock b : n.blocks) {
                if (b.doc != null) {
                    out.add(b.doc);
                }
            }
        }
        return out;
    }

    /** 原文件是否还被别处引用（删除前用它决定要不要删磁盘文件；调用前应先把待删记录移出集合）。 */
    public static boolean fileReferenced(String file) {
        if (file == null || file.isEmpty()) {
            return false;
        }
        for (Data.Doc d : allDocRefs()) {
            if (file.equals(d.file)) {
                return true;
            }
        }
        return false;
    }

    public static List<String> storedFiles(Context context) {
        // 按 rel 去重（LinkedHashSet 保持插入顺序）：老 attachFile 迁移生成的附件 file 与 attachFile 同值，
        // 不在此去重会在 exportZip 里写两次同 entry 抛 ZipException，且「存档文件 N 个」会重复计数。
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (Data.Doc d : allDocs()) {
            if (d.hasFile()) {
                out.add(d.file);
            }
        }
        for (Data.Note n : Data.NOTES) {
            if (n.attachFile != null && !n.attachFile.isEmpty()) {
                out.add(n.attachFile);
            }
            for (Data.Doc d : n.attachments) {
                if (d.hasFile()) {
                    out.add(d.file);
                }
            }
            // 正文 image/file 块引用的文件也计入（否则导出漏、导入 prune 当垃圾删、存档文件计数少算）；
            // 文件已丢失的块不计入（只计存在的文件）
            for (Data.NoteBlock b : n.blocks) {
                if (b.doc != null && b.doc.hasFile()) {
                    java.io.File f = new java.io.File(context.getFilesDir(), b.doc.file);
                    if (f.exists()) {
                        out.add(b.doc.file);
                    }
                }
            }
        }
        return new ArrayList<>(out);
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
            for (String rel : storedFiles(context)) {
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
        pruneCache(context);
        return out;
    }

    // 导入限制：先落盘再校验，超限整体失败，不让坏包把磁盘写满
    private static final int IMPORT_MAX_ENTRIES = 500;
    private static final long IMPORT_MAX_JSON = 10L * 1024 * 1024;
    private static final long IMPORT_MAX_FILE = 50L * 1024 * 1024;
    private static final long IMPORT_MAX_TOTAL = 200L * 1024 * 1024;
    private static final long CACHE_KEEP_MS = 24L * 3600 * 1000;

    public static int importZip(Context context, InputStream in, boolean merge) throws Exception {
        // 连点两次会两个线程同时解压、写同一份临时文件；这里互斥，后到的直接报错让用户重试。
        if (!IMPORTING.compareAndSet(false, true)) {
            throw new IllegalStateException("上一次导入还没完成，请稍候");
        }
        // written 要在 try 外，catch 里用它清理半成品
        List<File> written = new ArrayList<>();
        File zipFile = null;
        try {
            // 临时文件按时间戳唯一命名，避免并发时互相覆盖
            zipFile = new File(context.getCacheDir(), "import-" + System.nanoTime() + ".zip");
            // docsDir 可能抛「无法创建档案目录」：必须放在 try 内，否则 IMPORTING 永远不释放，
            // 之后导入/恢复全被「上一次导入还没完成」挡死到重启（小数用真 JDK 复现过）
            File docsDir = FileBox.docsDir(context);
            // 解压先写 .part 临时文件，全部成功后再原子改名落位：中途失败不会覆盖/删除本机已有的同名 docs
            List<File[]> moves = new ArrayList<>();
            // 第一遍：只把压缩包拷到临时文件，不碰 apps 目录
            try (OutputStream os = new FileOutputStream(zipFile)) {
                copy(in, os);
            }
            JSONObject root = readManifest(zipFile);
            if (root.optInt("schema", 1) > Data.SCHEMA) {
                throw new IllegalStateException("备份来自更新版本，请先升级 App");
            }
            // 第二遍：解压原文件，带数量 / 单文件 / 总量上限，任一条超限整体失败
            extractDocs(context, zipFile, docsDir, written, moves);
            for (int i = 0; i < moves.size(); i++) {
                File tmp = moves.get(i)[0];
                File dst = moves.get(i)[1];
                // 同一文件系统内的 rename 是原子替换：要么旧文件原样在，要么新文件整份在
                if (!tmp.renameTo(dst)) {
                    throw new IllegalStateException("无法保存档案文件");
                }
            }
            if (merge) {
                merge(root);
            } else {
                // 恢复（整份替换）：老备份没有 me 键时保留本机昵称，别重置成「我」
                String keepName = Data.ME.name;
                apply(root);
                if (root.optJSONObject("me") == null) {
                    Data.ME.name = keepName;
                }
            }
            Data.fillBirthdays();
            // 导入产生的记录补 updatedAtMs（只补空值，不覆盖备份里已有的时间戳），否则同步 push 时时间戳缺失会被云端判「很旧」
            backfillTimestamps(System.currentTimeMillis());
            // save() 是 boolean、失败不抛：磁盘满时必须按失败走，不能清错误态/prune 还报「已导入」
            if (!save(context)) {
                throw new IllegalStateException("导入完成但本机保存失败，请检查存储空间");
            }
            // P2-3：导入/云端恢复成功后数据已经好了，首页的「本机数据无法读取」警示条要能消失
            boolean recovering = Data.CORRUPT;
            Data.CORRUPT = false;
            // 恢复/导入成功也说明数据链路好了，别让「上次失败」留在状态卡上（与备份成功同口径）
            prefs(context).edit().putString(KEY_CLOUD_ERR, "").apply();
            // 缓存清理只在成功路径做：保存失败时不该动这里的任何状态（原来是放在 finally，失败也会跑）
            pruneCache(context);
            // 恢复路径（原来是损坏状态）跳过清理：老索引已经读不出来，未被新数据引用的 docs
            // 未必真是垃圾，删了就找不回来（原件只剩在 .bad 里）。宁可留着让用户自己处理。
            if (!recovering) {
                Set<String> keep = new HashSet<>();
                for (String rel : storedFiles(context)) {
                    keep.add(new File(rel).getName());
                }
                File[] files = docsDir.listFiles();
                for (int i = 0; files != null && i < files.length; i++) {
                    if (!keep.contains(files[i].getName())) {
                        files[i].delete();
                    }
                }
            }
            return allDocs().size();
        } catch (Exception e) {
            // 失败时清掉本次已写出的文件，避免留下半份档案
            for (int i = 0; i < written.size(); i++) {
                written.get(i).delete();
            }
            throw e;
        } finally {
            // 锁一定要放、临时包一定要删：这两件事与成败无关，留在 finally
            if (zipFile != null) {
                zipFile.delete();
            }
            IMPORTING.set(false);
        }
    }

    // 只读 family.json，先确认是自家备份、schema 不比本机新，再开始解压
    private static JSONObject readManifest(File zip) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (FILE.equals(entry.getName())) {
                    byte[] raw = readLimited(zis, IMPORT_MAX_JSON);
                    try {
                        return new JSONObject(new String(raw, StandardCharsets.UTF_8));
                    } catch (Exception e) {
                        throw new IllegalStateException("备份里的 family.json 已损坏");
                    }
                }
            }
        }
        throw new IllegalStateException("不是家庭档案备份文件");
    }

    private static void extractDocs(Context context, File zip, File docsDir, List<File> written, List<File[]> moves) throws Exception {
        String root = docsDir.getCanonicalPath() + File.separator;
        int entries = 0;
        long total = 0;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zip))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || !name.startsWith("docs/")) {
                    continue;
                }
                if (++entries > IMPORT_MAX_ENTRIES) {
                    throw new IllegalStateException("备份里的文件太多（上限 500 个）");
                }
                File f = new File(context.getFilesDir(), name);
                if (!f.getCanonicalPath().startsWith(root)) {
                    throw new IllegalStateException("备份包含非法路径");
                }
                File parent = f.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IllegalStateException("无法创建档案目录");
                }
                long size = 0;
                File tmp = new File(parent, f.getName() + ".part");
                // 先登记再写：写到一半超限/IO 失败时，失败清理才删得到这个半成品（原先只在写完后才登记）
                written.add(tmp);
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        size += n;
                        total += n;
                        if (size > IMPORT_MAX_FILE) {
                            throw new IllegalStateException("备份里有单个文件超过 50 MB");
                        }
                        if (total > IMPORT_MAX_TOTAL) {
                            throw new IllegalStateException("备份解压后超过 200 MB");
                        }
                        out.write(buf, 0, n);
                    }
                }
                moves.add(new File[]{tmp, f});
            }
        }
    }

    // 清 cacheDir/backup 下超过一天的旧包，保留最近一份；导入成功后也顺手清掉临时文件
    public static void pruneCache(Context context) {
        File[] files = new File(context.getCacheDir(), "backup").listFiles();
        if (files == null || files.length == 0) {
            return;
        }
        long cut = System.currentTimeMillis() - CACHE_KEEP_MS;
        File newest = null;
        for (int i = 0; i < files.length; i++) {
            if (newest == null || files[i].lastModified() > newest.lastModified()) {
                newest = files[i];
            }
        }
        for (int i = 0; i < files.length; i++) {
            if (files[i] != newest && files[i].lastModified() < cut) {
                files[i].delete();
            }
        }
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
        // 手动「立即备份」原来失败只弹 toast、不落状态，状态卡看不到「上次失败」；这里和自动备份对齐
        try {
            doBackupCloud(context);
        } catch (Exception e) {
            prefs(context).edit().putString(KEY_CLOUD_ERR, cloudReason(e)).apply();
            throw e;
        }
    }

    private static void doBackupCloud(Context context) throws Exception {
        ContentResolver cr = context.getContentResolver();
        Uri tree = cloudFolder(context);
        if (tree == null) {
            throw new IllegalStateException("还没设置云端备份位置");
        }
        File zip = exportZip(context);
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, rootId);
        // 先写临时文件，写成功了再换掉旧备份：任何一步失败都不会动到唯一一份备份
        Uri temp = DocumentsContract.createDocument(cr, parent, ZIP, BACKUP_TMP);
        if (temp == null) {
            throw new IllegalStateException("无法在云端目录新建文件");
        }
        boolean oldRemoved = false;
        try {
            try (InputStream in = new FileInputStream(zip);
                 OutputStream out = cr.openOutputStream(temp)) {
                if (out == null) {
                    throw new IllegalStateException("无法写入云端目录");
                }
                copy(in, out);
                out.flush();
            }
            Uri old = findCloud(context, BACKUP);
            if (old != null) {
                DocumentsContract.deleteDocument(cr, old);
                oldRemoved = true;
            }
            if (DocumentsContract.renameDocument(cr, temp, BACKUP) == null) {
                throw new IllegalStateException("云端备份改名失败，新包留在 " + BACKUP_TMP + "，请重试");
            }
        } catch (Exception e) {
            // 旧备份还在就删掉半成品；旧备份已删则保留临时文件（里面是完整新备份）
            if (!oldRemoved) {
                try {
                    DocumentsContract.deleteDocument(cr, temp);
                } catch (Exception ignore) {
                    Log.w(TAG, "drop temp cloud backup failed", ignore);
                }
            }
            throw e;
        }
        lastSaved = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date());
        prefs(context).edit().putLong(KEY_CLOUD_AT, System.currentTimeMillis()).putString(KEY_CLOUD_ERR, "").apply();
    }

    public static void restoreCloud(Context context) throws Exception {
        Uri source = findCloud(context, BACKUP);
        if (source == null) {
            throw new IllegalStateException("云端还没有备份");
        }
        try (InputStream in = context.getContentResolver().openInputStream(source)) {
            if (in == null) {
                throw new IllegalStateException("无法读取云端备份");
            }
            importZip(context, in, false);
        }
    }

    // 在云端目录里按文件名找文档，不新建、不删除
    private static Uri findCloud(Context context, String name) throws Exception {
        Uri tree = cloudFolder(context);
        if (tree == null) {
            throw new IllegalStateException("还没设置云端备份位置");
        }
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId);
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        try (Cursor cur = context.getContentResolver().query(children, cols, null, null, null)) {
            while (cur != null && cur.moveToNext()) {
                if (name.equals(cur.getString(1))) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0));
                }
            }
        }
        return null;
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
            JSONObject o = new JSONObject()
                    .put("id", d.id)
                    .put("name", d.name)
                    .put("note", d.note)
                    .put("date", d.date)
                    .put("size", d.size)
                    .put("file", d.file == null ? "" : d.file)
                    .put("members", names(d.members));
            if (d.updatedAtMs > 0) {
                o.put("updatedAtMs", d.updatedAtMs);
            }
            if (d.cloudId != null) {
                o.put("cloudId", d.cloudId);
            }
            out.put(o);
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
            JSONObject o = new JSONObject()
                    .put("title", n.title)
                    .put("body", n.body)
                    .put("author", n.author)
                    .put("time", n.time)
                    .put("attachments", docs(n.attachments));
            if (n.hasBlocks) {
                o.put("blocks", NoteBlocks.write(n.blocks));
            }
            if (n.updatedAtMs > 0) {
                o.put("updatedAtMs", n.updatedAtMs);
            }
            if (n.cloudId != null) {
                o.put("cloudId", n.cloudId);
            }
            if (n.uid != null && !n.uid.isEmpty()) {
                o.put("uid", n.uid);
            }
            out.put(o);
        }
        return out;
    }

    private static JSONArray members() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Member m : Data.MEMBERS) {
            JSONObject o = new JSONObject()
                    .put("name", m.name)
                    .put("role", m.role)
                    .put("birth", m.birth)
                    .put("birthCal", m.birthCal == null ? "" : m.birthCal)
                    .put("birthLunar", m.birthLunar == null ? "" : m.birthLunar)
                    .put("birthLeap", m.birthLeap == null ? "" : m.birthLeap)
                    .put("birthAheadIdx", m.birthAheadIdx)
                    .put("id", m.id)
                    .put("note", m.note)
                    .put("phones", new JSONArray(m.phones));
            if (m.updatedAtMs > 0) {
                o.put("updatedAtMs", m.updatedAtMs);
            }
            if (m.cloudId != null) {
                o.put("cloudId", m.cloudId);
            }
            out.put(o);
        }
        return out;
    }

    private static JSONArray reminders() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Reminder r : Data.REMINDERS) {
            JSONObject o = new JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("note", r.note)
                    .put("when", r.when)
                    .put("repeat", r.repeat)
                    .put("repeatIndex", r.repeatIndex)
                    .put("repeatN", r.repeatN)
                    .put("repeatUnit", r.repeatUnit)
                    .put("aheadIdx", r.aheadIdx)
                    .put("date", r.date == null ? "" : r.date)
                    .put("time", r.time == null ? "" : r.time)
                    .put("tail", r.tail == null ? "" : r.tail)
                    .put("member", r.member == null ? "" : r.member);
            if (r.cloudId != null) {
                o.put("cloudId", r.cloudId);
            }
            if (r.updatedAtMs > 0) {
                o.put("updatedAtMs", r.updatedAtMs);
            }
            out.put(o);
        }
        return out;
    }

    private static JSONArray bills() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.Bill b : Data.BILLS) {
            JSONObject o = new JSONObject()
                    .put("name", b.name)
                    .put("status", b.status)
                    .put("due", b.due)
                    .put("day", b.day)
                    .put("method", b.method)
                    .put("paid", b.paid);
            if (b.updatedAtMs > 0) {
                o.put("updatedAtMs", b.updatedAtMs);
            }
            if (b.cloudId != null) {
                o.put("cloudId", b.cloudId);
            }
            out.put(o);
        }
        return out;
    }

    /** 昵称落盘（family.json 顶层 me.name）。 */
    private static JSONObject me() throws Exception {
        JSONObject o = new JSONObject().put("name", Data.ME.name == null || Data.ME.name.isEmpty() ? "我" : Data.ME.name);
        if (Data.ME.updatedAtMs > 0) {
            o.put("updatedAtMs", Data.ME.updatedAtMs);
        }
        return o;
    }

    /** 读昵称：缺失/空按「我」。 */
    private static void readMe(JSONObject o) {
        if (o == null) {
            Data.ME.name = "我";
            Data.ME.updatedAtMs = 0;
            return;
        }
        String name = o.optString("name", "").trim();
        Data.ME.name = name.isEmpty() ? "我" : name;
        Data.ME.updatedAtMs = o.optLong("updatedAtMs", 0);
    }

    /** 福利卡列表 → JSONArray。 */
    private static JSONArray welfare() throws Exception {
        JSONArray out = new JSONArray();
        for (Data.WelfareCard w : Data.WELFARE) {
            JSONObject o = new JSONObject()
                    .put("name", w.name)
                    .put("link", w.link == null ? "" : w.link)
                    .put("cardNo", w.cardNo == null ? "" : w.cardNo)
                    .put("password", w.password == null ? "" : w.password);
            if (w.updatedAtMs > 0) {
                o.put("updatedAtMs", w.updatedAtMs);
            }
            if (w.cloudId != null) {
                o.put("cloudId", w.cloudId);
            }
            out.put(o);
        }
        return out;
    }

    /** 读福利卡（覆盖语义，load/恢复用）。 */
    private static void readWelfare(JSONArray array) {
        Data.WELFARE.clear();
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String name = o.optString("name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            Data.WelfareCard w = new Data.WelfareCard(name,
                    o.optString("link", "").trim(),
                    o.optString("cardNo", "").trim(),
                    o.optString("password", ""));
            w.updatedAtMs = o.optLong("updatedAtMs", 0);
            w.cloudId = o.optString("cloudId", null);
            Data.WELFARE.add(w);
        }
    }

    /** 合并导入福利卡：按 name，同名以后导入的为准；本机独有的保留。 */
    private static void mergeWelfare(JSONArray array) {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String name = o.optString("name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            Data.WelfareCard w = new Data.WelfareCard(name,
                    o.optString("link", "").trim(),
                    o.optString("cardNo", "").trim(),
                    o.optString("password", ""));
            int idx = -1;
            for (int k = 0; k < Data.WELFARE.size(); k++) {
                if (Data.WELFARE.get(k).name.equals(name)) {
                    idx = k;
                    break;
                }
            }
            Data.WelfareCard base = idx < 0 ? null : Data.WELFARE.get(idx);
            w.updatedAtMs = base != null && base.updatedAtMs > 0 ? base.updatedAtMs : o.optLong("updatedAtMs", 0);
            w.cloudId = base != null && base.cloudId != null ? base.cloudId : o.optString("cloudId", null);
            if (idx < 0) {
                Data.WELFARE.add(w);
            } else {
                Data.WELFARE.set(idx, w);
            }
        }
    }

    // 读备份统一走 has + opt*：字段缺失就沿用本机值（合并语义），老备份不会因为少一个键就整次导入失败
    private static boolean has(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key);
    }

    private static String str(JSONObject o, String key, String fallback) {
        return has(o, key) ? o.optString(key, fallback) : fallback;
    }

    private static int integer(JSONObject o, String key, int fallback) {
        return has(o, key) ? o.optInt(key, fallback) : fallback;
    }

    private static long number(JSONObject o, String key, long fallback) {
        return has(o, key) ? o.optLong(key, fallback) : fallback;
    }

    private static boolean bool(JSONObject o, String key, boolean fallback) {
        return has(o, key) ? o.optBoolean(key, fallback) : fallback;
    }

    /** 成员姓名列表 → JSONArray。 */
    private static JSONArray names(java.util.List<String> list) {
        JSONArray a = new JSONArray();
        for (String s : list) {
            if (s != null && !s.isEmpty()) {
                a.put(s);
            }
        }
        return a;
    }

    /** JSONArray → 成员姓名列表。 */
    private static java.util.List<String> readNames(JSONArray a) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) {
            String s = a.optString(i);
            if (s != null && !s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    /** 读一串 Doc（笔记附件用），解析失败返回空列表。 */
    private static java.util.List<Data.Doc> readDocList(JSONArray array) {
        java.util.List<Data.Doc> out = new java.util.ArrayList<>();
        try {
            mergeDocs(array, out);
        } catch (Exception ignore) {
            // 附件解析失败不影响主数据加载
        }
        return out;
    }

    private static void readDocs(JSONArray array, List<Data.Doc> into) throws Exception {
        into.clear();
        mergeDocs(array, into);
    }

    private static void mergeDocs(JSONArray array, List<Data.Doc> into) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String id = str(o, "id", "");
            Data.Doc base = null;
            for (int k = 0; k < into.size(); k++) {
                if (into.get(k).id.equals(id)) {
                    base = into.get(k);
                    break;
                }
            }
            String file = str(o, "file", base == null || base.file == null ? "" : base.file);
            Data.Doc d = new Data.Doc(id,
                    str(o, "name", base == null ? "" : base.name),
                    str(o, "note", base == null ? "" : base.note),
                    str(o, "date", base == null ? "" : base.date),
                    number(o, "size", base == null ? 0 : base.size),
                    file.isEmpty() ? null : file);
            if (has(o, "members")) {
                d.members = readNames(o.optJSONArray("members"));
            } else if (base != null) {
                // 老备份没有 members 字段 → 保留本机关联，避免合并清空
                d.members = new java.util.ArrayList<>(base.members);
            }
            d.updatedAtMs = base != null && base.updatedAtMs > 0 ? base.updatedAtMs : o.optLong("updatedAtMs", 0);
            d.cloudId = base != null && base.cloudId != null ? base.cloudId : o.optString("cloudId", null);
            if (base == null) {
                into.add(d);
            } else {
                into.set(into.indexOf(base), d);
            }
        }
    }

    private static void readNotes(JSONArray array) throws Exception {
        Data.NOTES.clear();
        mergeNotes(array);
    }

    private static void mergeNotes(JSONArray array) throws Exception {
        // 匹配前先给本机已有笔记惰性补 uid（只内存、不写盘），保证 uid 匹配可用
        for (Data.Note existing : Data.NOTES) {
            Data.ensureNoteUid(existing);
        }
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String title = str(o, "title", "");
            String cloudId = o.optString("cloudId", null);
            String uid = str(o, "uid", "");
            // 空标题不再跳过（Web 来源可空，显示「无标题」）；只跳过「标题/正文/块/附件全空」的废记录
            boolean empty = title.isEmpty() && str(o, "body", "").isEmpty()
                    && !has(o, "blocks") && !has(o, "attachments") && !has(o, "attach");
            if (empty) {
                continue;
            }
            // 匹配顺序：cloudId → uid；title 回退仅限「老备份既无 cloudId 又无 uid」的兼容。
            // 带了任意一个身份（cloudId/uid）但本机匹配不到 → 当新笔记插入，绝不按 title 合并（否则同名丢数据）。
            Data.Note base = null;
            if (cloudId != null && !cloudId.isEmpty()) {
                base = findNoteByCloudId(cloudId);
            }
            if (base == null && !uid.isEmpty()) {
                base = findNoteByUid(uid);
            }
            if (base == null && (cloudId == null || cloudId.isEmpty()) && uid.isEmpty()) {
                for (Data.Note nn : Data.NOTES) {
                    if (nn.title != null && nn.title.equals(title)) {
                        base = nn;
                        break;
                    }
                }
            }
            String attach = str(o, "attach", base == null || base.attach == null ? "" : base.attach);
            Data.Note n = new Data.Note(title,
                    str(o, "body", base == null ? "" : base.body),
                    str(o, "author", base == null ? Data.ME.name : base.author),
                    str(o, "time", base == null ? "" : base.time),
                    false,
                    attach.isEmpty() ? null : attach);
            // uid：匹配到本机则保留本机 uid；新笔记取备份 uid，缺失时由 ensureNoteUid 补（cloudId 或 UUID）
            n.uid = base != null && !base.uid.isEmpty() ? base.uid : uid;
            n.attachFile = str(o, "attachFile", base == null ? "" : base.attachFile);
            if (has(o, "attachments")) {
                n.attachments = readDocList(o.optJSONArray("attachments"));
            } else if (base != null) {
                // 老备份没有 attachments 字段 → 保留本机（否则合并导入会把本机附件清空、后续清理段还会删原件）
                n.attachments = new java.util.ArrayList<>(base.attachments);
            } else {
                n.attachments = new java.util.ArrayList<>();
            }
            // 旧数据迁移只在「本机没有这条笔记」时发生（base == null）：attach + attachFile 转 1 份附件
            if (base == null && n.attachments.isEmpty() && !attach.isEmpty()) {
                n.attachments.add(new Data.Doc(attach, attach, attach, n.time, 0L,
                        n.attachFile == null || n.attachFile.isEmpty() ? null : n.attachFile));
            }
            // 有 blocks 就读块、以块为准重算 body；老备份无 blocks 保留本机 blocks（同 attachments 口径），
            // 内存重算 body、不写盘；blocks:[] 空数组按无块处理、走保留本机分支
            JSONArray arr = has(o, "blocks") ? o.optJSONArray("blocks") : null;
            if (arr != null && arr.length() > 0) {
                NoteBlocks.read(n, arr);
                n.hasBlocks = true;
                n.body = NoteBlocks.body(n.blocks);
            } else if (base != null && base.hasBlocks) {
                n.blocks = new java.util.ArrayList<>(base.blocks);
                n.hasBlocks = true;
                n.body = NoteBlocks.body(n.blocks);
            }
            n.updatedAtMs = base != null && base.updatedAtMs > 0 ? base.updatedAtMs : o.optLong("updatedAtMs", 0);
            n.cloudId = base != null && base.cloudId != null ? base.cloudId : o.optString("cloudId", null);
            Data.ensureNoteUid(n);  // uid 仍空则 cloudId → UUID（只内存，下次保存落盘）
            if (base == null) {
                Data.NOTES.add(n);
            } else {
                Data.NOTES.set(Data.NOTES.indexOf(base), n);
            }
        }
    }

    private static Data.Note findNoteByCloudId(String cloudId) {
        if (cloudId == null || cloudId.isEmpty()) {
            return null;
        }
        for (Data.Note n : Data.NOTES) {
            if (cloudId.equals(n.cloudId)) {
                return n;
            }
        }
        return null;
    }

    private static Data.Note findNoteByUid(String uid) {
        if (uid == null || uid.isEmpty()) {
            return null;
        }
        for (Data.Note n : Data.NOTES) {
            if (uid.equals(n.uid)) {
                return n;
            }
        }
        return null;
    }

    private static void readMembers(JSONArray array) throws Exception {
        Data.MEMBERS.clear();
        mergeMembers(array);
    }

    private static void mergeMembers(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String name = str(o, "name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            Data.Member base = null;
            for (int k = 0; k < Data.MEMBERS.size(); k++) {
                if (Data.MEMBERS.get(k).name.equals(name)) {
                    base = Data.MEMBERS.get(k);
                    break;
                }
            }
            Data.Member m = new Data.Member(name,
                    str(o, "role", base == null ? "家属" : base.role),
                    str(o, "birth", base == null ? "" : base.birth),
                    str(o, "id", base == null ? name : base.id));
            m.note = str(o, "note", base == null ? "" : base.note);
            // 只加不改：老 json 没有这三个字段 → 空 → 按公历处理（不做迁移、不提示）
            m.birthCal = str(o, "birthCal", base == null ? "" : base.birthCal);
            m.birthLunar = str(o, "birthLunar", base == null ? "" : base.birthLunar);
            m.birthLeap = str(o, "birthLeap", base == null ? "" : base.birthLeap);
            if (has(o, "birthAheadIdx")) {
                m.birthAheadIdx = integer(o, "birthAheadIdx", -1);
            } else if (base != null) {
                m.birthAheadIdx = base.birthAheadIdx;
            } else {
                // 老成员无 birthAheadIdx：沿用旧全局 ahead（下标 0/1/2/3 → 0/1/3/7 天，「当天」0 天按不提醒 -1）
                int idx = Data.num("ahead", 2);
                int days = idx == 1 ? 1 : (idx == 2 ? 3 : (idx == 3 ? 7 : 0));
                m.birthAheadIdx = days == 0 ? -1 : days;
            }
            JSONArray phones = o.optJSONArray("phones");
            if (phones != null) {
                for (int k = 0; k < phones.length(); k++) {
                    String p = phones.optString(k, "");
                    if (!p.trim().isEmpty()) {
                        m.phones.add(p);
                    }
                }
            } else if (base != null) {
                m.phones.addAll(base.phones);
            }
            m.updatedAtMs = base != null && base.updatedAtMs > 0 ? base.updatedAtMs : o.optLong("updatedAtMs", 0);
            m.cloudId = base != null && base.cloudId != null ? base.cloudId : o.optString("cloudId", null);
            if (base == null) {
                Data.MEMBERS.add(m);
            } else {
                Data.MEMBERS.set(Data.MEMBERS.indexOf(base), m);
            }
        }
    }

    private static void readReminders(JSONArray array) throws Exception {
        Data.REMINDERS.clear();
        mergeReminders(array);
    }

    private static void mergeReminders(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String title = str(o, "title", "").trim();
            if (title.isEmpty()) {
                continue;
            }
            int incomingId = integer(o, "id", 0);
            Data.Reminder base = null;
            for (int k = 0; k < Data.REMINDERS.size(); k++) {
                Data.Reminder cur = Data.REMINDERS.get(k);
                // 同一条 = 提醒 id 相同**且**标题相同：只比 id 的话，退出登录后 id 从 1 重发，
                // 重新合并旧备份会静默替换本机别的提醒（弹窗承诺的是「本机独有的内容保留」）。
                // 老备份没有 id 时才退回按标题认。
                boolean hit = incomingId > 0
                        ? cur.id == incomingId && cur.title.equals(title)
                        : cur.id > 0 && cur.title.equals(title);
                if (hit) {
                    base = cur;
                    break;
                }
            }
            // 重复规则：新格式有 repeatN/repeatUnit；老格式只有 repeatIndex（0 不重复 / 1 每年 / 2 每月 / 3 自定义每 1 年）。
            int repeatIndex, repeatN, repeatUnit;
            if (has(o, "repeatN") || has(o, "repeatUnit")) {
                repeatIndex = integer(o, "repeatIndex", base == null ? 0 : base.repeatIndex);
                repeatN = integer(o, "repeatN", base == null ? 1 : base.repeatN);
                repeatUnit = integer(o, "repeatUnit", base == null ? 3 : base.repeatUnit);
            } else if (base != null) {
                // 旧备份没带新字段、本机已有：沿用本机（本机独有保留，别拿旧备份的老 repeatIndex 覆盖新格式）
                repeatIndex = base.repeatIndex;
                repeatN = base.repeatN;
                repeatUnit = base.repeatUnit;
            } else {
                int old = integer(o, "repeatIndex", 0);
                switch (old) {
                    case 1: repeatIndex = Data.REPEAT_CUSTOM; repeatN = 1; repeatUnit = Data.UNIT_YEAR; break;   // 每年
                    case 2: repeatIndex = Data.REPEAT_CUSTOM; repeatN = 1; repeatUnit = Data.UNIT_MONTH; break;  // 每月
                    case 3: repeatIndex = Data.REPEAT_CUSTOM; repeatN = 1; repeatUnit = Data.UNIT_YEAR; break;   // 自定义每 1 年
                    default: repeatIndex = Data.REPEAT_ONCE; repeatN = 1; repeatUnit = Data.UNIT_YEAR; break;    // 不重复
                }
            }
            Data.Reminder r = new Data.Reminder(title,
                    str(o, "note", base == null ? "" : base.note),
                    str(o, "when", base == null ? "" : base.when),
                    str(o, "repeat", base == null ? "不重复" : base.repeat),
                    repeatIndex);
            r.repeatN = repeatN;
            r.repeatUnit = repeatUnit;
            r.aheadIdx = integer(o, "aheadIdx", base == null ? -1 : base.aheadIdx);
            r.repeat = Data.repeatText(r);
            r.date = str(o, "date", base == null ? r.date : base.date);
            r.time = str(o, "time", base == null ? r.time : base.time);
            r.tail = str(o, "tail", base == null ? "" : base.tail);
            r.member = str(o, "member", base == null ? "" : base.member);
            r.id = incomingId > 0 ? incomingId : (base == null ? 0 : base.id);
            // cloudId：本机已有值保留，不被老备份 null/缺失清空（否则下次同步当新记录重复建）
            String incomingCloud = o.optString("cloudId", null);
            r.cloudId = base != null && base.cloudId != null ? base.cloudId : incomingCloud;
            r.updatedAtMs = base != null && base.updatedAtMs > 0 ? base.updatedAtMs : o.optLong("updatedAtMs", 0);
            if (base == null) {
                Data.REMINDERS.add(r);
            } else {
                Data.REMINDERS.set(Data.REMINDERS.indexOf(base), r);
            }
        }
        Data.ensureReminderIds();
    }

    private static void readBills(JSONArray array) throws Exception {
        Data.BILLS.clear();
        mergeBills(array);
    }

    private static void mergeBills(JSONArray array) throws Exception {
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject o = array.optJSONObject(i);
            if (o == null) {
                continue;
            }
            String name = str(o, "name", "").trim();
            if (name.isEmpty()) {
                continue;
            }
            Data.Bill base = null;
            for (int k = 0; k < Data.BILLS.size(); k++) {
                if (Data.BILLS.get(k).name.equals(name)) {
                    base = Data.BILLS.get(k);
                    break;
                }
            }
            Data.Bill b = new Data.Bill(name,
                    str(o, "status", base == null ? "" : base.status),
                    str(o, "due", base == null ? "" : base.due),
                    integer(o, "day", base == null ? 1 : base.day),
                    str(o, "method", base == null ? "" : base.method));
            b.paid = bool(o, "paid", base != null && base.paid);
            b.updatedAtMs = base != null && base.updatedAtMs > 0 ? base.updatedAtMs : o.optLong("updatedAtMs", 0);
            b.cloudId = base != null && base.cloudId != null ? base.cloudId : o.optString("cloudId", null);
            if (base == null) {
                Data.BILLS.add(b);
            } else {
                Data.BILLS.set(Data.BILLS.indexOf(base), b);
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

    // 读清单时带上限，不只依赖 ZipEntry 里可伪造的 size
    private static byte[] readLimited(InputStream in, long limit) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > limit) {
                throw new IllegalStateException("备份里的 family.json 过大");
            }
            out.write(buf, 0, n);
        }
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
