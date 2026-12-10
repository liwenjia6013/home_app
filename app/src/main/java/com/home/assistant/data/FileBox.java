package com.home.assistant.data;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

public final class FileBox {
    public static final long LIMIT = 20L * 1024 * 1024;

    private FileBox() {
    }

    public static File docsDir(Context c) {
        File dir = new File(c.getFilesDir(), "docs");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IllegalStateException("无法创建档案目录");
        }
        return dir;
    }

    public static File file(Context c, Data.Doc d) {
        return d == null || !d.hasFile() ? null : file(c, d.file);
    }

    public static File file(Context c, String rel) {
        return rel == null || rel.isEmpty() ? null : new File(c.getFilesDir(), rel);
    }

    public static long size(Context c, String rel) {
        File f = file(c, rel);
        return f != null && f.isFile() ? f.length() : 0L;
    }

    public static String saveAvatar(Context c, Uri uri) throws Exception {
        File out = new File(c.getFilesDir(), "avatar.jpg");
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             FileOutputStream os = new FileOutputStream(out)) {
            if (in == null) {
                throw new IllegalStateException("读不到这张图片");
            }
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
            }
        }
        return out.getName();
    }

    public static Data.Doc add(Context c, Uri uri, boolean cert) throws Exception {
        String name = displayName(c, uri);
        File out = new File(docsDir(c), UUID.randomUUID().toString().substring(0, 8) + ext(name));
        long total = 0;
        ContentResolver cr = c.getContentResolver();
        try (InputStream in = cr.openInputStream(uri); FileOutputStream os = new FileOutputStream(out)) {
            if (in == null) {
                throw new IllegalStateException("读不到这个文件");
            }
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > LIMIT) {
                    throw new IllegalStateException("文件超过 20 MB");
                }
                os.write(buf, 0, n);
            }
        } catch (Exception e) {
            out.delete();
            throw e;
        }
        String date = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date());
        Data.Doc d = new Data.Doc(out.getName().substring(0, 8), name,
                "添加于 " + date + " · " + Data.sizeText(total), date, total, "docs/" + out.getName());
        return d;
    }

    public static void delete(Context c, Data.Doc d) {
        delete(c, d == null ? "" : d.file);
    }

    public static void delete(Context c, String rel) {
        File f = file(c, rel);
        if (f != null) {
            f.delete();
        }
    }

    public static boolean isPdf(String name) {
        return ".pdf".equals(ext(name));
    }

    public static Bitmap image(Context c, Data.Doc d, int maxPx) {
        return d == null ? null : image(c, d.file, d.name, maxPx);
    }

    public static Bitmap image(Context c, String rel, String name, int maxPx) {
        File f = file(c, rel);
        if (f == null || !f.isFile()) {
            return null;
        }
        if (isPdf(name)) {
            return firstPage(f, maxPx);
        }
        BitmapFactory.Options probe = new BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), probe);
        if (probe.outWidth <= 0 || probe.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        while (Math.max(probe.outWidth, probe.outHeight) / sample > maxPx) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
    }

    private static Bitmap firstPage(File f, int maxPx) {
        PdfPage p = pdfPage(f, 0, maxPx);
        return p == null ? null : p.bitmap;
    }

    /** PDF 某一页的渲染结果：bitmap=该页位图，pageCount=总页数。 */
    public static final class PdfPage {
        public final Bitmap bitmap;
        public final int pageCount;

        PdfPage(Bitmap bitmap, int pageCount) {
            this.bitmap = bitmap;
            this.pageCount = pageCount;
        }
    }

    /** 渲染 PDF 任意一页（系统 PdfRenderer，无第三方库）；页号越界钳到合法范围。 */
    public static PdfPage pdfPage(File f, int pageIndex, int maxPx) {
        if (f == null || !f.isFile()) {
            return null;
        }
        try (android.os.ParcelFileDescriptor pfd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
             android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(pfd)) {
            int count = r.getPageCount();
            if (count < 1) {
                return null;
            }
            int idx = Math.max(0, Math.min(count - 1, pageIndex));
            try (android.graphics.pdf.PdfRenderer.Page page = r.openPage(idx)) {
                float scale = Math.min(1f, (float) maxPx / Math.max(page.getWidth(), page.getHeight()));
                Bitmap bmp = Bitmap.createBitmap(Math.max(1, (int) (page.getWidth() * scale)),
                        Math.max(1, (int) (page.getHeight() * scale)), Bitmap.Config.ARGB_8888);
                bmp.eraseColor(0xFFFFFFFF);
                page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return new PdfPage(bmp, count);
            }
        } catch (Exception e) {
            android.util.Log.w("FileBox", "pdf page failed", e);
            return null;
        }
    }

    // 「下载」改成另存为（SAF）：由页面发起 ACTION_CREATE_DOCUMENT，拿到用户选的目标 Uri 后调这里。
    // 不再依赖 MediaStore.Downloads（那个接口 API 29 才有，8/9 上导出直接不可用）。
    public static void exportTo(Context c, Data.Doc d, Uri target) throws Exception {
        File f = file(c, d);
        if (f == null || !f.isFile()) {
            throw new IllegalStateException("这份档案没有原文件，重新上传后才能导出");
        }
        ContentResolver cr = c.getContentResolver();
        try (InputStream in = new java.io.FileInputStream(f);
             OutputStream out = cr.openOutputStream(target, "wt")) {
            if (out == null) {
                throw new IllegalStateException("无法写入所选位置");
            }
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        }
    }

    // 分享需要能对外授权的 content Uri，仍走 MediaStore（API 29+）；低版本维持原提示，不再谎称可以导出
    public static Uri shareUri(Context c, Data.Doc d) throws Exception {
        File f = file(c, d);
        if (f == null || !f.isFile()) {
            throw new IllegalStateException("这份档案没有原文件，重新上传后才能分享");
        }
        if (android.os.Build.VERSION.SDK_INT < 29) {
            throw new IllegalStateException("当前系统版本不支持直接分享，请用「另存为」导出后再发");
        }
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Downloads.DISPLAY_NAME, d.name);
        cv.put(MediaStore.Downloads.MIME_TYPE, mime(d.name));
        cv.put(MediaStore.Downloads.IS_PENDING, 1);
        ContentResolver cr = c.getContentResolver();
        Uri target = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        if (target == null) {
            throw new IllegalStateException("无法写入「下载」");
        }
        try (InputStream in = new java.io.FileInputStream(f);
             OutputStream out = cr.openOutputStream(target)) {
            if (out == null) {
                throw new IllegalStateException("无法写入「下载」");
            }
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        ContentValues done = new ContentValues();
        done.put(MediaStore.Downloads.IS_PENDING, 0);
        cr.update(target, done, null, null);
        return target;
    }

    public static String mime(String name) {
        String ext = ext(name);
        if (ext.isEmpty()) {
            return "application/octet-stream";
        }
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.substring(1));
        return m == null ? "application/octet-stream" : m;
    }

    public static boolean isImage(String name) {
        return mime(name).startsWith("image/");
    }

    public static String ext(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.');
        return i <= 0 ? "" : name.substring(i).toLowerCase(Locale.CHINA);
    }

    private static String displayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                String n = cur.getString(0);
                if (n != null && !n.trim().isEmpty()) {
                    return n;
                }
            }
        } catch (Exception e) {
            android.util.Log.w("FileBox", "display name failed", e);
        }
        String last = uri.getLastPathSegment();
        return last == null || last.trim().isEmpty() ? "未命名文件" : last;
    }
}
