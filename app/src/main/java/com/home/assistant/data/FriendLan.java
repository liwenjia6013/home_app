package com.home.assistant.data;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 局域网（同一 Wi-Fi）承载层：发现 + 本机地址 + 来源校验。
 * 发现顺序：NSD/mDNS 主路径（家用路由器常禁 mDNS 或开 AP 隔离）→ UDP 广播兜底 → OS 手动输 IP。
 * 只做「找得到对方 + 判断来源可信」，真正的握手/清单/传输仍复用 8787 上的 FriendServer / FriendHttpTransport。
 */
public final class FriendLan {
    private static final String TAG = "FriendLan";
    private static final String SERVICE_TYPE = "_homesync._tcp";
    private static final int UDP_PORT = 8788;          // 局域网发现广播端口（与 8787 数据端口分开）
    private static final long BEACON_MS = 1500L;

    private FriendLan() {
    }

    /** 发现结果：对方 IP + 设备名 + 是否来自 mDNS。 */
    public static final class Found {
        public final String host;
        public final String name;
        public final boolean mdns;

        Found(String host, String name, boolean mdns) {
            this.host = host;
            this.name = name == null ? "" : name;
            this.mdns = mdns;
        }
    }

    /** 发现回调（都在后台线程回调，调用方自行切主线程）。 */
    public interface FoundListener {
        void onFound(Found peer);
    }

    // ---------------- 网络状态 ----------------

    /** 是否已连 Wi-Fi（局域网直连的前提）。
     *  说明：用 getActiveNetwork；VPN 激活时活动网络是 VPN，这里会返回 false → 不走 LAN（偏安全，保持不改）。 */
    public static boolean onWifi(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return false;
        }
        Network n = cm.getActiveNetwork();
        NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    /** 本机 Wi-Fi 的 IPv4 地址（拿不到返回 ""）。 */
    public static String localIp(Context c) {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                String name = ni.getName() == null ? "" : ni.getName().toLowerCase(Locale.ROOT);
                if (!name.startsWith("wlan") && !name.startsWith("ap")) {
                    continue;
                }
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    String ip = a.getHostAddress();
                    if (ip != null && ip.contains(".") && !ip.startsWith("127.")) {
                        return ip;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "localIp failed", e);
        }
        return "";
    }

    /** 来源是否可信：同一 /24 子网，或 Wi-Fi Direct 组网段。 */
    public static boolean isTrustedSource(Context c, String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        if (ip.startsWith("192.168.49.")) {
            return true;   // Wi-Fi Direct 组网段
        }
        // 按本机接口的掩码算子网（兼容 /16、/24 等，不再写死 /24）
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress addr = ia.getAddress();
                    if (addr == null || addr.getAddress().length != 4) {
                        continue;
                    }
                    if (sameSubnet(addr.getAddress(), InetAddress.getByName(ip).getAddress(), ia.getNetworkPrefixLength())) {
                        return true;
                    }
                }
            }
        } catch (Exception ignore) {
        }
        return false;
    }


    /** 两个 IPv4 是否在同一子网（按前缀长度逐位比较）。 */
    private static boolean sameSubnet(byte[] a, byte[] b, int prefix) {
        if (a == null || b == null || a.length != 4 || b.length != 4 || prefix < 0 || prefix > 32) {
            return false;
        }
        int full = prefix / 8;
        for (int i = 0; i < full; i++) {
            if (a[i] != b[i]) {
                return false;
            }
        }
        int rest = prefix % 8;
        if (rest == 0) {
            return true;
        }
        int mask = (0xFF << (8 - rest)) & 0xFF;
        return (a[full] & mask) == (b[full] & mask);
    }

    // ---------------- NSD（mDNS） ----------------

    private static NsdManager.RegistrationListener regListener;
    private static NsdManager.DiscoveryListener disListener;

    /** 注册服务，让同 Wi-Fi 的另一台设备能通过 NSD 找到本机。 */
    public static void registerService(Context c, String deviceName) {
        final NsdManager nm = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        if (nm == null) {
            return;
        }
        unregisterService(c);
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName("homesync-" + (deviceName == null || deviceName.isEmpty() ? "device" : deviceName));
        info.setServiceType(SERVICE_TYPE);
        info.setPort(FriendP2p.PORT);
        regListener = new NsdManager.RegistrationListener() {
            @Override
            public void onServiceRegistered(NsdServiceInfo i) {
                Log.i(TAG, "nsd registered " + i.getServiceName());
            }

            @Override
            public void onRegistrationFailed(NsdServiceInfo i, int err) {
                Log.w(TAG, "nsd register failed " + err);
            }

            @Override
            public void onServiceUnregistered(NsdServiceInfo i) {
            }

            @Override
            public void onUnregistrationFailed(NsdServiceInfo i, int err) {
            }
        };
        try {
            nm.registerService(info, NsdManager.PROTOCOL_DNS_SD, regListener);
        } catch (Exception e) {
            Log.w(TAG, "registerService", e);
        }
    }

    public static void unregisterService(Context c) {
        NsdManager nm = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        if (nm == null || regListener == null) {
            return;
        }
        try {
            nm.unregisterService(regListener);
        } catch (Exception ignore) {
        }
        regListener = null;
    }

    /** NSD 发现（主路径）。找到一台就回调一次，调用方自己去重。 */
    public static void discoverNsd(Context c, final FoundListener cb) {
        final NsdManager nm = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        if (nm == null) {
            return;
        }
        stopNsdDiscovery(c);
        disListener = new NsdManager.DiscoveryListener() {
            @Override
            public void onStartDiscoveryFailed(String type, int err) {
                Log.w(TAG, "nsd discovery start failed " + err);
            }

            @Override
            public void onStopDiscoveryFailed(String type, int err) {
            }

            @Override
            public void onDiscoveryStarted(String type) {
            }

            @Override
            public void onDiscoveryStopped(String type) {
            }

            @Override
            public void onServiceFound(NsdServiceInfo info) {
                if (info.getServiceType() == null || !info.getServiceType().startsWith(SERVICE_TYPE)) {
                    return;
                }
                try {
                    nm.resolveService(info, new NsdManager.ResolveListener() {
                        @Override
                        public void onResolveFailed(NsdServiceInfo i, int err) {
                        }

                        @Override
                        public void onServiceResolved(NsdServiceInfo r) {
                            if (r.getHost() == null) {
                                return;
                            }
                            String ip = r.getHost().getHostAddress();
                            if (ip != null && !ip.equals(localIp(c))) {
                                cb.onFound(new Found(ip, r.getServiceName(), true));
                            }
                        }
                    });
                } catch (Exception ignore) {
                }
            }

            @Override
            public void onServiceLost(NsdServiceInfo info) {
            }
        };
        try {
            nm.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, disListener);
        } catch (Exception e) {
            Log.w(TAG, "discoverNsd", e);
        }
    }

    public static void stopNsdDiscovery(Context c) {
        NsdManager nm = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        if (nm == null || disListener == null) {
            return;
        }
        try {
            nm.stopServiceDiscovery(disListener);
        } catch (Exception ignore) {
        }
        disListener = null;
    }

    // ---------------- UDP 广播兜底 ----------------

    private static volatile boolean beaconing;
    private static volatile boolean listening;

    /** 周期性广播「我在这里」（UDP 兜底：路由器禁 mDNS 时仍能发现）。 */
    public static void startBeacon(final Context c) {
        if (beaconing) {
            return;
        }
        beaconing = true;
        new Thread(() -> {
            DatagramSocket s = null;
            try {
                s = new DatagramSocket();
                s.setBroadcast(true);
                String me = "HOMESYNC|" + localIp(c) + "|" + FriendP2p.PORT + "|" + FriendPrefs.deviceId(c);
                byte[] buf = me.getBytes(StandardCharsets.UTF_8);
                while (beaconing) {
                    try {
                        s.send(new DatagramPacket(buf, buf.length, InetAddress.getByName("255.255.255.255"), UDP_PORT));
                    } catch (Exception ignore) {
                    }
                    Thread.sleep(BEACON_MS);
                }
            } catch (Exception e) {
                Log.w(TAG, "beacon", e);
            } finally {
                beaconing = false;
                if (s != null) {
                    s.close();
                }
            }
        }, "friend-lan-beacon").start();
    }

    public static void stopBeacon() {
        beaconing = false;
    }

    /** 监听局域网广播（兜底发现）。 */
    public static void listenUdp(final Context c, final FoundListener cb) {
        if (listening) {
            return;
        }
        listening = true;
        new Thread(() -> {
            DatagramSocket s = null;
            try {
                s = new DatagramSocket(null);
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(UDP_PORT));
                s.setSoTimeout(1000);
                byte[] buf = new byte[256];
                String self = localIp(c);
                while (listening) {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    try {
                        s.receive(p);
                    } catch (Exception e) {
                        continue;   // 超时继续
                    }
                    String txt = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8);
                    String[] parts = txt.split("\\|");
                    if (parts.length < 3 || !"HOMESYNC".equals(parts[0])) {
                        continue;
                    }
                    String ip = parts[1];
                    String devId = parts.length > 3 ? parts[3] : "";
                    if (ip == null || ip.isEmpty() || ip.equals(self)) {
                        continue;
                    }
                    if (!devId.isEmpty() && devId.equals(FriendPrefs.deviceId(c))) {
                        continue;   // 自己发的广播
                    }
                    cb.onFound(new Found(ip, "附近设备", false));
                }
            } catch (Exception e) {
                Log.w(TAG, "udp listen", e);
            } finally {
                listening = false;
                if (s != null) {
                    s.close();
                }
            }
        }, "friend-lan-udp").start();
    }

    public static void stopListen() {
        listening = false;
    }

    /** 停止所有局域网发现/广播（结束或降级时调用）。 */
    public static void stopAll(Context c) {
        stopBeacon();
        stopListen();
        stopNsdDiscovery(c);
        unregisterService(c);
    }

    /** 过滤掉重复 host。 */
    public static List<Found> dedupe(List<Found> list) {
        List<Found> out = new ArrayList<>();
        for (Found f : list) {
            boolean dup = false;
            for (Found o : out) {
                if (o.host.equals(f.host)) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                out.add(f);
            }
        }
        return out;
    }
}
