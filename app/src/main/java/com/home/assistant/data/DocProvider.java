package com.home.assistant.data;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 最小 ContentProvider：给「系统预览 / 分享 / 水印导出」提供 content:// URI。
 * 项目无 AndroidX，不能走 androidx FileProvider；Uri.fromFile 在 API 24+ 会抛 FileUriExposedException。
 * 路径约定：content://<authority>/<files 相对路径>；缓存临时文件用 /cache/<文件名>。
 */
public final class DocProvider extends ContentProvider {

    private static final String AUTHORITY = "com.home.assistant.docprovider";

    /** 档案原文件（相对 filesDir）的 content URI。 */
    public static Uri uriFor(String rel) {
        return Uri.parse("content://" + AUTHORITY + "/" + (rel == null ? "" : rel));
    }

    /** 缓存目录临时文件（水印图等）的 content URI。 */
    public static Uri uriForCache(String name) {
        return Uri.parse("content://" + AUTHORITY + "/cache/" + name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolve(uri);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    /** 把 URI 解析成 filesDir/cacheDir 下的文件；canonical 后必须仍以这两个目录开头，防 ../ 穿越。 */
    private File resolve(Uri uri) throws FileNotFoundException {
        String p = uri.getPath();
        if (p == null) {
            throw new FileNotFoundException("空路径");
        }
        File root;
        String rel;
        if (p.startsWith("/cache/")) {
            root = getContext().getCacheDir();
            rel = p.substring("/cache/".length());
        } else {
            root = getContext().getFilesDir();
            rel = p.startsWith("/") ? p.substring(1) : p;
        }
        File f = new File(root, rel);
        try {
            String canon = f.getCanonicalPath();
            String rootCanon = root.getCanonicalPath();
            if (!canon.equals(rootCanon) && !canon.startsWith(rootCanon + File.separator)) {
                throw new FileNotFoundException("越界路径");
            }
        } catch (java.io.IOException e) {
            throw new FileNotFoundException("路径解析失败");
        }
        return f;
    }

    @Override
    public String getType(Uri uri) {
        String p = uri.getPath();
        if (p != null && p.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (p != null && (p.endsWith(".png") || p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".webp"))) {
            return "image/*";
        }
        return "application/octet-stream";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            File f = resolve(uri);
            MatrixCursor c = new MatrixCursor(projection != null && projection.length > 0
                    ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            Object[] row = new Object[c.getColumnCount()];
            for (int i = 0; i < c.getColumnCount(); i++) {
                String col = c.getColumnName(i);
                if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                    row[i] = f.getName();
                } else if (OpenableColumns.SIZE.equals(col)) {
                    row[i] = f.length();
                }
            }
            c.addRow(row);
            return c;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
