package com.home.assistant.data;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 同步 HTTP 客户端：login / push / pull / status / files。
 * 纯系统 SDK，HttpURLConnection；JWT 走 Authorization: Bearer。
 * 返回统一为 JSONObject；网络/鉴权错误抛 {@link SyncException}（区分 401 以便重登）。
 */
public final class SyncClient {
    public static final class SyncException extends Exception {
        public final int code;   // HTTP 状态码；-1 = 网络错误
        /** 非 2xx 时的响应体（云端 409 会把 data.errors[] 放在这里），可能为 null。 */
        public final JSONObject body;

        public SyncException(String msg, int code) {
            this(msg, code, null);
        }

        public SyncException(String msg, int code, JSONObject body) {
            super(msg);
            this.code = code;
            this.body = body;
        }
    }

    private static final int TIMEOUT = 20000;

    private SyncClient() {
    }

    public static String login(String server, String username, String password) throws Exception {
        JSONObject body = new JSONObject().put("username", username).put("password", password);
        try {
            JSONObject resp = request(server, "/auth/login", "POST", body, null);
            return resp.optString("token", "");
        } catch (SyncException e) {
            if (e.code == 401) {
                // 登录接口的 401 = 凭据错误，不是登录态失效
                throw new SyncException("账号或密码错误", 401);
            }
            throw e;
        }
    }

    public static JSONObject push(String server, String token, JSONObject body) throws Exception {
        return request(server, "/sync/push", "POST", body, token);
    }

    public static JSONObject pull(String server, String token, JSONObject body) throws Exception {
        return request(server, "/sync/pull", "POST", body, token);
    }

    public static JSONObject status(String server, String token) throws Exception {
        return request(server, "/sync/status", "GET", null, token);
    }

    /** 上传文件，返回 sha256。 */
    public static String uploadFile(String server, String token, File f, String filename) throws Exception {
        String url = normalize(server) + "/api/v1/files";
        String boundary = "----Sync" + UUID.randomUUID().toString().replace("-", "");
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("PUT");
        conn.setConnectTimeout(TIMEOUT);
        conn.setReadTimeout(60000);
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        try (OutputStream out = conn.getOutputStream()) {
            out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(("Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        }
        JSONObject resp = readJson(conn);
        JSONObject data = resp == null ? null : resp.optJSONObject("data");
        return data == null ? "" : data.optString("sha256", "");
    }

    /** 下载文件到目标目录，返回写入的 File；文件名沿用原 doc 名。 */
    public static File downloadFile(String server, String token, String sha256, File destDir, String filename) throws Exception {
        String url = normalize(server) + "/api/v1/files/" + sha256;
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(TIMEOUT);
        conn.setReadTimeout(60000);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        int code = conn.getResponseCode();
        if (code != 200) {
            throw new SyncException("下载失败 " + code, code);
        }
        destDir.mkdirs();
        File out = new File(destDir, filename);
        try (InputStream in = conn.getInputStream(); OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
            }
        }
        return out;
    }

    private static String normalize(String server) {
        String s = server == null ? "" : server.trim();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static JSONObject request(String server, String path, String method, JSONObject body, String token) throws Exception {
        String url = normalize(server) + "/api/v1" + path;
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(TIMEOUT);
        conn.setReadTimeout(TIMEOUT);
        conn.setRequestProperty("Content-Type", "application/json");
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        if (body != null) {
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
        }
        return readJson(conn);
    }

    private static JSONObject readJson(HttpURLConnection conn) throws Exception {
        int code;
        try {
            code = conn.getResponseCode();
        } catch (Exception e) {
            throw new SyncException("无法连接服务器", -1);
        }
        String raw = readAll(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
        JSONObject resp = null;
        if (raw != null && !raw.trim().isEmpty()) {
            try {
                resp = new JSONObject(raw);
            } catch (Exception ignore) {
                // 非 JSON（如纯 token 响应）→ 包一层
            }
        }
        if (resp == null) {
            resp = new JSONObject();
            try {
                resp.put("raw", raw == null ? "" : raw);
            } catch (Exception ignore) {
            }
        }
        if (code == 401) {
            throw new SyncException("登录已失效", 401);
        }
        if (code >= 400) {
            String msg = resp.optString("message", resp.optString("detail", "请求失败 " + code));
            // 409 的删除失败原因在 data.errors[].reason 里，把响应体带出去交给上层解析
            throw new SyncException(msg, code, resp);
        }
        return resp;
    }

    private static String readAll(InputStream in) {
        if (in == null) {
            return "";
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }
}
