package com.home.assistant.data;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/**
 * Wi-Fi Direct 传输层封装：发现、建组、连接、组信息。
 * 权限：33+ NEARBY_WIFI_DEVICES；26–32 ACCESS_FINE_LOCATION（系统要求开定位服务才能发现）。
 * 模拟器不支持 P2P，本类只在真机生效；协议/合并逻辑都在纯 Java 层，可单机测试。
 */
public final class FriendP2p {
    public static final int PORT = 8787;
    /** P2P 组主地址（组网后客户端连它）。 */
    public static final String GO_IP = "192.168.49.1";

    public static final class Peer {
        public String name = "";
        public String address = "";

        @Override
        public String toString() {
            return name;
        }
    }

    public interface Listener {
        /** 本机 P2P 设备地址（两台都点发起时按地址字典序决定谁让位）。 */
        void onSelf(String address);

        void onPeers(List<Peer> peers);

        void onGroup(boolean isOwner, String hostIp);

        void onP2pError(String message);
    }

    private final Activity activity;
    private final WifiP2pManager manager;
    private WifiP2pManager.Channel channel;
    private Listener listener;
    private BroadcastReceiver receiver;
    private boolean registered;

    public FriendP2p(Activity activity) {
        this.activity = activity;
        this.manager = (WifiP2pManager) activity.getSystemService(Context.WIFI_P2P_SERVICE);
    }

    /** 当前缺哪些运行时权限；空数组表示齐全。26–32 同时要 fine + coarse（只申 fine 会被 lint 判 CoarseFineLocation）。 */
    public static String[] missingPermissions(Context c) {
        if (Build.VERSION.SDK_INT >= 33) {
            if (c.checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)
                    == PackageManager.PERMISSION_GRANTED) {
                return new String[0];
            }
            return new String[]{Manifest.permission.NEARBY_WIFI_DEVICES};
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            out.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        if (c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            out.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        return out.toArray(new String[0]);
    }

    /** 是否有缺权限（返回第一个，便于提示文案）。 */
    public static String missingPermission(Context c) {
        String[] all = missingPermissions(c);
        return all.length == 0 ? null : all[0];
    }

    public static String permissionLabel() {
        return Build.VERSION.SDK_INT >= 33 ? "附近设备" : "位置信息";
    }

    public static boolean supported(Context c) {
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT);
    }

    public boolean ready() {
        return manager != null;
    }

    public void start(Listener l) {
        this.listener = l;
        if (manager == null) {
            error("这台设备不支持 Wi-Fi Direct");
            return;
        }
        channel = manager.initialize(activity, activity.getMainLooper(), () -> {
        });
        if (channel == null) {
            error("Wi-Fi Direct 初始化失败");
            return;
        }

        IntentFilter f = new IntentFilter();
        f.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
        f.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
        f.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        f.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION);
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                handle(intent);
            }
        };
        if (Build.VERSION.SDK_INT >= 33) {
            activity.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            activity.registerReceiver(receiver, f);
        }
        registered = true;
    }

    private void handle(Intent intent) {
        if (intent == null || intent.getAction() == null || manager == null || channel == null) {
            return;
        }
        switch (intent.getAction()) {
            case WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION:
                requestPeers();
                break;
            case WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION: {
                WifiP2pDevice self = intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE);
                if (self != null && listener != null) {
                    listener.onSelf(self.deviceAddress);
                }
                break;
            }
            case WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION:
                manager.requestConnectionInfo(channel, info -> {
                    if (info != null && info.groupFormed && listener != null) {
                        String ip = info.groupOwnerAddress == null ? "" : info.groupOwnerAddress.getHostAddress();
                        listener.onGroup(info.isGroupOwner, ip);
                    }
                });
                break;
            default:
                break;
        }
    }

    private void requestPeers() {
        if (missingPermission(activity) != null) {
            return;
        }
        try {
            manager.requestPeers(channel, this::deliverPeers);
        } catch (SecurityException e) {
            error("缺少 Wi-Fi Direct 权限");
        }
    }

    private void deliverPeers(WifiP2pDeviceList list) {
        if (listener == null || list == null) {
            return;
        }
        List<Peer> out = new ArrayList<>();
        for (WifiP2pDevice d : list.getDeviceList()) {
            Peer p = new Peer();
            p.name = d.deviceName == null || d.deviceName.isEmpty() ? d.deviceAddress : d.deviceName;
            p.address = d.deviceAddress;
            out.add(p);
        }
        listener.onPeers(out);
    }

    public void discover() {
        if (!permitted()) {
            return;
        }
        try {
            manager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                }

                @Override
                public void onFailure(int reason) {
                    error(reasonText(reason, "搜索失败"));
                }
            });
        } catch (SecurityException e) {
            error("缺少 Wi-Fi Direct 权限");
        }
    }

    /** 组主：建组并成为 GO（随后在 8787 起 HTTP 服务）。 */
    public void createGroup() {
        if (!permitted()) {
            return;
        }
        try {
            manager.createGroup(channel, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                }

                @Override
                public void onFailure(int reason) {
                    error(reasonText(reason, "建组失败"));
                }
            });
        } catch (SecurityException e) {
            error("缺少 Wi-Fi Direct 权限");
        }
    }

    /** 加入方：连接选中的设备。最近刚 removeGroup 时系统会短暂 BUSY，按 1s/3s 重试两次。 */
    public void connect(Peer peer) {
        connect(peer, 0);
    }

    private void connect(final Peer peer, final int attempt) {
        if (!permitted() || peer == null) {
            return;
        }
        try {
            WifiP2pConfig config = new WifiP2pConfig();
            config.deviceAddress = peer.address;
            config.groupOwnerIntent = 0; // 尽量让对方当组主
            manager.connect(channel, config, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                }

                @Override
                public void onFailure(int reason) {
                    if (reason == WifiP2pManager.BUSY && attempt < 2) {
                        long delay = attempt == 0 ? 1000L : 3000L;
                        new android.os.Handler(android.os.Looper.getMainLooper())
                                .postDelayed(() -> connect(peer, attempt + 1), delay);
                    } else {
                        error(reasonText(reason, "连接失败"));
                    }
                }
            });
        } catch (SecurityException e) {
            error("缺少 Wi-Fi Direct 权限");
        }
    }

    private boolean permitted() {
        if (missingPermission(activity) != null) {
            error("缺少「" + permissionLabel() + "」权限");
            return false;
        }
        if (channel == null || manager == null) {
            error("Wi-Fi Direct 未初始化");
            return false;
        }
        return true;
    }

    public void stop() {
        stop(null);
    }

    /** 收组并等 removeGroup 回调后再执行 after（让位时立即 connect 会撞 BUSY）。 */
    public void stop(Runnable after) {
        final Runnable done = after;
        final boolean[] fired = {false};
        Runnable cleanup = () -> {
            if (fired[0]) {
                return;
            }
            fired[0] = true;
            if (registered && receiver != null) {
                try {
                    activity.unregisterReceiver(receiver);
                } catch (Exception ignore) {
                }
                registered = false;
            }
            receiver = null;
            channel = null;
            if (done != null) {
                done.run();
            }
        };
        try {
            if (manager != null && channel != null) {
                manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
                    @Override
                    public void onSuccess() {
                        cleanup.run();
                    }

                    @Override
                    public void onFailure(int reason) {
                        cleanup.run();
                    }
                });
                return;
            }
        } catch (Exception ignore) {
        }
        cleanup.run();
    }

    private void error(String message) {
        if (listener != null) {
            listener.onP2pError(message);
        }
    }

    private static String reasonText(int reason, String prefix) {
        switch (reason) {
            case WifiP2pManager.P2P_UNSUPPORTED:
                return prefix + "：这台设备不支持 Wi-Fi Direct";
            case WifiP2pManager.BUSY:
                return prefix + "：Wi-Fi 忙，稍后再试";
            case WifiP2pManager.ERROR:
                return prefix + "：系统内部错误（可稍后重试，或改用云端同步）";
            default:
                return prefix + "（错误码 " + reason + "）";
        }
    }
}
