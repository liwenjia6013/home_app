package com.home.assistant.data.friend;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 好友同步的 HTTP 传输（组主在 192.168.49.1:8787 起服务，客户端直连）。
 * 只用 JDK 的 HttpURLConnection：connect 10s / read 60s，HTTP/1.1 + JSON。
 */
public final class FriendHttpTransport implements FriendSession.Transport {
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 60_000;

    private final String base;

    public FriendHttpTransport(String host, int port) {
        this.base = "http://" + host + ":" + port;
    }

    @Override
    public String post(String path, String body) throws Exception {
        return call("POST", path, body);
    }

    @Override
    public String get(String path) throws Exception {
        return call("GET", path, null);
    }

    private String call(String method, String path, String body) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(base + path).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Connection", "close");
            conn.setUseCaches(false);
            if (body != null) {
                conn.setDoOutput(true);
                byte[] raw = body.getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(raw.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(raw);
                }
            }
            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = readAll(in);
            if (code >= 500) {
                throw new java.io.IOException("服务端错误 " + code);
            }
            return text;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) {
            return "";
        }
        try (InputStream is = in) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    @Override
    public void close() {
    }
}
