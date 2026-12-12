package com.home.assistant.data;

import com.home.assistant.data.friend.FJson;
import com.home.assistant.data.friend.FriendSession;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 好友同步组主侧的极简 HTTP/1.1 服务：监听 0.0.0.0:8787，只接受 P2P 网段（192.168.49.0/24）来源。
 * 每个连接一次请求、Connection: close；业务全部委托给 {@link FriendSession.Host}。
 */
public final class FriendServer {
    private static final int MAX_BODY_BYTES = 4 * 1024 * 1024;

    private final FriendSession.Host host;
    private final android.content.Context ctx;
    private volatile ServerSocket serverSocket;
    private volatile boolean running;
    private Thread thread;

    public FriendServer(android.content.Context context, FriendSession.Host host) {
        this.ctx = context == null ? null : context.getApplicationContext();
        this.host = host;
    }

    public void start() throws IOException {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(FriendP2p.PORT));
        serverSocket = ss;
        running = true;
        thread = new Thread(this::loop, "friend-sync-server");
        thread.setDaemon(true);
        thread.start();
    }

    public void close() {
        running = false;
        try {
            if (serverSocket != null) {
                serverSocket.close();
            }
        } catch (Exception ignore) {
        }
        serverSocket = null;
    }

    private void loop() {
        while (running) {
            Socket s = null;
            try {
                s = serverSocket.accept();
                handle(s);
            } catch (Exception ignore) {
                // 关服务/超时/单个连接异常都不影响后续
            } finally {
                if (s != null) {
                    try {
                        s.close();
                    } catch (Exception ignore) {
                    }
                }
            }
        }
    }

    private void handle(Socket socket) throws Exception {
        String ip = socket.getInetAddress() == null ? "" : socket.getInetAddress().getHostAddress();
        // 来源 allowlist：同一 Wi-Fi 子网（局域网直连）或 Wi-Fi Direct 组网段（192.168.49.*）
        if (ctx == null || !FriendLan.isTrustedSource(ctx, ip)) {
            write(socket, 403, FJson.write(FJson.obj("err", "forbidden", "message", "只接受同一局域网或 Wi-Fi Direct 组内设备")));
            return;
        }
        socket.setSoTimeout(15_000);
        InputStream in = new BufferedInputStream(socket.getInputStream());
        String head = readHead(in);
        if (head == null || head.isEmpty()) {
            return;
        }
        String[] lines = head.split("\r\n");
        String[] requestLine = lines[0].split(" ");
        if (requestLine.length < 2) {
            write(socket, 400, FJson.write(FJson.obj("err", "bad_request", "message", "请求行不完整")));
            return;
        }
        String method = requestLine[0];
        String path = requestLine[1];
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int idx = lines[i].indexOf(':');
            if (idx > 0) {
                headers.put(lines[i].substring(0, idx).trim().toLowerCase(),
                        lines[i].substring(idx + 1).trim());
            }
        }
        int len = 0;
        try {
            len = Integer.parseInt(headers.getOrDefault("content-length", "0"));
        } catch (NumberFormatException ignore) {
        }
        // 未认证的 peer 也能先发 Content-Length：超过 4MB 直接拒绝，避免 new byte[len] 被撑爆
        if (len > MAX_BODY_BYTES || len < 0) {
            write(socket, 413, FJson.write(FJson.obj("err", "too_large", "message", "请求体超过 4MB 上限")));
            return;
        }
        String body = readBody(in, len);
        try {
            String resp = host.handle(method, path, body);
            write(socket, 200, resp == null ? "{}" : resp);
        } catch (FriendSession.SyncException e) {
            write(socket, 400, FJson.write(FJson.obj("err", e.code, "message", e.getMessage())));
        } catch (SecurityException e) {
            write(socket, 400, FJson.write(FJson.obj("err", "crypto", "message", "解密失败")));
        } catch (Exception e) {
            write(socket, 500, FJson.write(FJson.obj("err", "internal", "message", String.valueOf(e.getMessage()))));
        }
    }

    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        int state = 0;
        while (state < 4) {
            int b = in.read();
            if (b < 0) {
                return bos.size() == 0 ? null : bos.toString("UTF-8");
            }
            bos.write(b);
            if ((state == 0 || state == 2) && b == '\r') {
                state++;
            } else if ((state == 1 || state == 3) && b == '\n') {
                state++;
            } else {
                state = b == '\r' ? 1 : 0;
            }
            if (bos.size() > 64 * 1024) {
                return null;
            }
        }
        String s = bos.toString("UTF-8");
        return s.substring(0, s.length() - 4);
    }

    private static String readBody(InputStream in, int len) throws IOException {
        if (len <= 0) {
            return "";
        }
        byte[] buf = new byte[len];
        int read = 0;
        while (read < len) {
            int n = in.read(buf, read, len - read);
            if (n < 0) {
                break;
            }
            read += n;
        }
        return new String(buf, 0, read, StandardCharsets.UTF_8);
    }

    private static void write(Socket s, int code, String body) throws IOException {
        byte[] raw = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : "Error") + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + raw.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(raw);
        out.flush();
    }
}
