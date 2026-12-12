package com.home.assistant.data;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.home.assistant.data.friend.FriendCode;
import com.home.assistant.data.friend.FriendHttpTransport;
import com.home.assistant.data.friend.FriendMerge;
import com.home.assistant.data.friend.FriendSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 「与好友同步」会话状态机（P1，不带文件）：
 * idle → scanning → connecting → code → preview → syncing → done / failed。
 *
 * 两台都点「开始」；发起方建组并在 8787 起 HTTP 服务（组主 192.168.49.1），加入方发现后连接、
 * 输入 6 位码；握手成功后先 dry-run 出一份清单预览，确认才开始真正 push/pull。
 * 传输与数据都可注入（{@link FriendSession}），模拟器不支持 P2P，协议层用单机测试覆盖。
 */
public final class FriendSyncManager {
    /** 局域网发现超时：找不到就降级 Wi-Fi Direct。 */
    private static final long LAN_TIMEOUT_MS = 10_000L;
    public static final int REQ_PERMISSION = 4130;

    public enum State { IDLE, SCANNING, CONNECTING, CODE, PREVIEW, SYNCING, DONE, FAILED }

    public interface Listener {
        void onFriendSyncChanged();
    }

    /** 给 UI 的一帧只读快照。 */
    public static final class Snapshot {
        public State state = State.IDLE;
        public boolean host;
        public boolean lan;      // 当前是否走「同一 Wi-Fi 局域网直连」
        public String lanNote = "";   // 承载方式切换的说明（降级后保留几秒）
        public String message = "";
        public String code = "";
        public String peerName = "";
        public int send;
        public int receive;
        public int conflicts;
        public int deleted;
        public int triesLeft = FriendCode.MAX_TRIES;
        public boolean needPermission;
        public String permissionLabel = "";
        public List<FriendP2p.Peer> peers = new ArrayList<>();
        public String error = "";
        public String stage = "";
        public long lastSyncAt;
        /** S39.1：同名成员合并名单（preview 页必须显示）。 */
        public List<String> memberMerges = new ArrayList<>();
    }

    private static FriendSyncManager instance;

    public static synchronized FriendSyncManager get() {
        if (instance == null) {
            instance = new FriendSyncManager();
        }
        return instance;
    }

    /** 是否有好友同步会话正在进行（供云同步互斥判断）。 */
    public static boolean active() {
        FriendSyncManager m = instance;
        if (m == null || !m.busy) {
            return false;
        }
        return m.snap.state == State.SCANNING || m.snap.state == State.CONNECTING
                || m.snap.state == State.CODE || m.snap.state == State.PREVIEW
                || m.snap.state == State.SYNCING;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Snapshot snap = new Snapshot();

    private Activity activity;
    private FriendP2p p2p;
    private FriendServer server;
    private FriendSession.Client client;
    private FriendHttpTransport transport;
    private FriendSyncAdapter adapter;
    private FriendCode codeObj;
    private boolean busy;
    private boolean lanMode;
    private boolean pendingHost;
    private String hostIp = "";
    private String myAddress = "";
    private List<FriendP2p.Peer> hostPeers = new ArrayList<>();

    private FriendSyncManager() {
    }

    /* ---------------- 对外 ---------------- */

    public Snapshot snapshot() {
        return snap;
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public String missingPermission(Context c) {
        return FriendP2p.missingPermission(c);
    }

    public String permissionLabel() {
        return FriendP2p.permissionLabel();
    }

    /** 发起方：建组 → 起服务 → 显示 6 位码 → 等对方连。 */
    public void startHost(Activity a) {
        pendingHost = true;
        begin(a);
    }

    /** 加入方：搜索 → 选设备 → 输码。 */
    public void startJoin(Activity a) {
        pendingHost = false;
        begin(a);
    }

    private void begin(Activity a) {
        if (busy) {
            return;
        }
        activity = a;
        // 注：好友同步页返回即取消会话，实际 UI 走不到「好友同步中再点立即同步」的反向守卫；
        // 这里的正向守卫（云端同步进行中禁止发起好友同步）是可达且必须保留的。
        if (AutoSync.isBusy()) {
            fail("云端同步正在跑，等它结束再试好友同步");
            return;
        }
        if (!FriendP2p.supported(a)) {
            fail("这台设备不支持 Wi-Fi Direct，可改用云端同步");
            return;
        }
        if (android.os.Build.VERSION.SDK_INT < 33 && !locationEnabled(a)) {
            fail("需要打开系统定位（Wi-Fi Direct 发现依赖定位服务）后再试");
            return;
        }
        adapter = new FriendSyncAdapter(a);
        String[] missing = FriendP2p.missingPermissions(a);
        if (missing.length > 0) {
            snap.state = State.IDLE;
            snap.needPermission = true;
            snap.permissionLabel = FriendP2p.permissionLabel();
            snap.message = "需要「" + snap.permissionLabel + "」权限才能发现另一台手机";
            snap.error = "";
            notifyChanged();
            a.requestPermissions(missing, REQ_PERMISSION);
            return;
        }
        busy = true;
        snap.needPermission = false;
        snap.error = "";
        // 同局域网优先：已连 Wi-Fi 且未强制走 Wi-Fi Direct 时，先用 NSD/UDP 找对方（10s 超时再降级 P2P）
        lanMode = FriendLan.onWifi(a) && !FriendPrefs.forceP2p(a);
        if (lanMode) {
            proceedLan();
        } else if (pendingHost) {
            proceedHost();
        } else {
            proceedJoin();
        }
    }

    private android.net.ConnectivityManager.NetworkCallback lanNetCb;

    /** 监听 Wi-Fi 断连：LAN 同步中途掉网 → 中止本次同步并回滚（不落盘半份）。 */
    private void watchLanNetwork() {
        stopLanNetworkWatch();
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    activity.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                return;
            }
            lanNetCb = new android.net.ConnectivityManager.NetworkCallback() {
                @Override
                public void onLost(android.net.Network network) {
                    main.post(() -> {
                        if (lanMode && busy && !FriendLan.onWifi(activity)) {
                            fail("网络已断开，本次同步未完成（数据未改动）");
                        }
                    });
                }
            };
            android.net.NetworkRequest req = new android.net.NetworkRequest.Builder()
                    .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                    .build();
            cm.registerNetworkCallback(req, lanNetCb);
        } catch (Exception ignore) {
        }
    }

    private void stopLanNetworkWatch() {
        try {
            if (lanNetCb != null) {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                        activity.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    cm.unregisterNetworkCallback(lanNetCb);
                }
            }
        } catch (Exception ignore) {
        }
        lanNetCb = null;
    }

    /** 局域网分支：host 起服务并广播；join 先发现，找不到 10 秒后降级 Wi-Fi Direct。 */
    private void proceedLan() {
        snap.lan = true;
        snap.lanNote = "正在同一 Wi-Fi 下寻找…";
        watchLanNetwork();
        if (pendingHost) {
            snap.host = true;
            snap.triesLeft = FriendCode.MAX_TRIES;
            snap.peers = new ArrayList<>();
            codeObj = FriendCode.generate(System.currentTimeMillis());
            snap.code = codeObj.code();
            setState(State.CODE, "同一局域网 · 等待对方加入并输入确认码…");
            startHostServer();
            FriendLan.registerService(activity, FriendPrefs.deviceId(activity));
            FriendLan.startBeacon(activity);
        } else {
            setState(State.SCANNING, "正在同一 Wi-Fi 下寻找…");
            final FriendLan.FoundListener cb = found -> post(() -> {
                if (transport != null) {
                    return;   // 已经连上第一台
                }
                hostIp = found.host;
                transport = new FriendHttpTransport(hostIp, FriendP2p.PORT);
                FriendLan.stopAll(activity);
                setState(State.CODE, "输入对方屏幕上的 6 位确认码");
            });
            FriendLan.discoverNsd(activity, cb);
            FriendLan.listenUdp(activity, cb);
            main.postDelayed(() -> {
                if (transport == null) {
                    // 降级前必须清干净：停掉掉线监听并复位 lanMode，
                    // 否则 Wi-Fi Direct 会话中普通 Wi-Fi 一波动，onLost 仍会误中止正在进行的同步。
                    toastUser("同一 Wi-Fi 下没找到对方，改用 Wi-Fi Direct 继续…");
                    snap.lanNote = "已从局域网切换到 Wi-Fi Direct";
                    stopLanNetworkWatch();
                    lanMode = false;
                    snap.lan = false;
                    FriendLan.stopAll(activity);
                    // 取舍（P3-②）：join 降级后对端 host 仍停在 LAN 等待，这里不做远端通知（没有可用通道），
                    // 用户可在 host 侧取消重试；host 的 NSD/UDP 广播保持运行，join 下次发起仍能在 LAN 找到它。
                    proceedJoin();
                }
            }, LAN_TIMEOUT_MS);
        }
    }

    private static boolean locationEnabled(android.content.Context c) {
        try {
            android.location.LocationManager lm =
                    (android.location.LocationManager) c.getSystemService(android.content.Context.LOCATION_SERVICE);
            if (lm == null) {
                return true;
            }
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                return lm.isLocationEnabled();
            }
            return lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER);
        } catch (Exception e) {
            return true;
        }
    }

    private void proceedHost() {
        snap.host = true;
        snap.triesLeft = FriendCode.MAX_TRIES;
        snap.peers = new ArrayList<>();
        codeObj = FriendCode.generate(System.currentTimeMillis());
        snap.code = codeObj.code();
        setState(State.SCANNING, "正在建立 Wi-Fi Direct 组…");
        p2p = new FriendP2p(activity);
        p2p.start(new FriendP2p.Listener() {
            @Override
            public void onSelf(String address) {
                myAddress = address == null ? "" : address;
                post(() -> onHostPeers(hostPeers));
            }

            @Override
            public void onPeers(List<FriendP2p.Peer> peers) {
                post(() -> onHostPeers(peers));
            }

            @Override
            public void onGroup(boolean isOwner, String ip) {
                if (!isOwner) {
                    fail("对方先成了组主，请退回重试");
                    return;
                }
                hostIp = ip == null || ip.isEmpty() ? FriendP2p.GO_IP : ip;
                startHostServer();
            }

            @Override
            public void onP2pError(String message) {
                fail(message);
            }
        });
        p2p.createGroup();
        // 两台都点「发起」时也要能互相看见：建组后继续搜索，按 P2P 设备地址字典序决定谁让位
        p2p.discover();
    }

    /** 发起方在等待阶段发现另一台也在发起：地址大的一方自动收组、改为加入地址小的一方。 */
    private void onHostPeers(List<FriendP2p.Peer> peers) {
        hostPeers = peers == null ? new ArrayList<>() : peers;
        if (!snap.host || !snap.peerName.isEmpty()) {
            return;
        }
        if (snap.state != State.SCANNING && snap.state != State.CODE) {
            return;
        }
        if (myAddress.isEmpty()) {
            return;
        }
        // 两台都点「发起」：P2P 地址大的一方主动收组、改为加入地址小的一方（地址小者留任组主）
        for (FriendP2p.Peer p : hostPeers) {
            if (p.address != null && !p.address.isEmpty() && p.address.compareTo(myAddress) < 0) {
                switchToJoin(p);
                return;
            }
        }
    }

    /** 让位：先等自己的 removeGroup 回调（异步），再连到地址更小的那一方，避免撞 BUSY。 */
    private void switchToJoin(FriendP2p.Peer peer) {
        FriendP2p old = p2p;
        p2p = null;
        try {
            if (server != null) {
                server.close();
                server = null;
            }
            if (client != null) {
                client.close();
                client = null;
            }
        } catch (Exception ignore) {
        }
        snap.host = false;
        snap.peers = new ArrayList<>();
        setState(State.CONNECTING, "两台都在发起，按 P2P 地址自动改由本机加入…");
        Runnable go = () -> post(() -> {
            if (!busy || activity == null) {
                return;
            }
            p2p = new FriendP2p(activity);
            p2p.start(joinListener());
            p2p.connect(peer);
        });
        if (old != null) {
            old.stop(go);
        } else {
            go.run();
        }
    }

    private FriendP2p.Listener joinListener() {
        return new FriendP2p.Listener() {
            @Override
            public void onSelf(String address) {
                myAddress = address == null ? "" : address;
            }

            @Override
            public void onPeers(List<FriendP2p.Peer> peers) {
                post(() -> {
                    snap.peers = peers == null ? new ArrayList<>() : peers;
                    if (snap.state == State.SCANNING) {
                        if (lanMode) {
                            snap.message = "正在同一 Wi-Fi 下寻找…";   // LAN 阶段不说 Wi-Fi Direct 的话
                        } else {
                            snap.message = snap.peers.isEmpty()
                                    ? "暂时没发现设备，确认两台手机都点了开始"
                                    : "选择要同步的手机";
                        }
                    }
                    notifyChanged();
                });
            }

            @Override
            public void onGroup(boolean isOwner, String ip) {
                post(() -> {
                    hostIp = isOwner || ip == null || ip.isEmpty() ? FriendP2p.GO_IP : ip;
                    transport = new FriendHttpTransport(hostIp, FriendP2p.PORT);
                    setState(State.CODE, "输入对方屏幕上的 6 位确认码");
                });
            }

            @Override
            public void onP2pError(String message) {
                post(() -> fail(message));
            }
        };
    }

    private void startHostServer() {
        FriendSession.Host host = new FriendSession.Host(FriendPrefs.deviceId(activity),
                FriendPrefs.deviceName(activity), codeObj, adapter, new FriendSession.HostListener() {
            @Override
            public void onAuthed(String peer) {
                post(() -> {
                    snap.peerName = peer;
                    FriendPrefs.setPeerName(activity, peer);
                    setState(State.CODE, peer + " 已连接，等待对方输入确认码…");
                });
            }

            @Override
            public void onPreview(FriendMerge.Stats stats) {
                post(() -> {
                    snap.send = stats.localWon;
                    snap.receive = stats.remoteWon;
                    snap.conflicts = stats.conflicts;
                    snap.memberMerges = new ArrayList<>(stats.mergedMembers);
                    setState(State.PREVIEW, "对方清单已到，正在同步…");
                });
            }

            @Override
            public void onPushed(FriendMerge.Stats stats) {
                post(() -> {
                    snap.deleted = stats.deleted;
                    setState(State.SYNCING, "正在写入本机…");
                });
            }

            @Override
            public void onCommitted() {
                post(() -> {
                    snap.lastSyncAt = FriendPrefs.lastSyncAt(activity);
                    finish(true);
                });
            }

            @Override
            public void onCancelled() {
                post(() -> {
                    rollbackAdapter();
                    teardownNetwork();
                    busy = false;
                    setState(State.IDLE, "对方取消了这次同步");
                });
            }

            @Override
            public void onClosed(String reason) {
                if ("code_locked".equals(reason)) {
                    post(() -> fail("确认码错误次数过多，本次已作废"));
                } else if ("commit_timeout".equals(reason)) {
                    post(() -> fail("对方长时间没有确认，已回滚，本机数据未改动"));
                }
            }
        });
        server = new FriendServer(activity, host);
        try {
            server.start();
            setState(State.CODE, "等待对方加入并输入确认码…");
        } catch (Exception e) {
            server = null;
            if (lanMode) {
                // 端口被占用：LAN 起不了服务就降级走 Wi-Fi Direct（而不是直接失败）
                post(() -> {
                    toastUser("端口被占用，改用 Wi-Fi Direct…");
                    snap.lanNote = "已从局域网切换到 Wi-Fi Direct";
                    stopLanNetworkWatch();
                    lanMode = false;
                    snap.lan = false;
                    FriendLan.stopAll(activity);
                    proceedHost();
                });
            } else {
                fail("端口被占用（8787 被其它程序占用），请关闭后重试，或改用云端同步");
            }
        }
    }

    private void proceedJoin() {
        snap.host = false;
        snap.peers = new ArrayList<>();
        setState(State.SCANNING, "正在搜索附近手机…");
        p2p = new FriendP2p(activity);
        p2p.start(joinListener());
        p2p.discover();
    }

    /** 加入方选了某台设备。 */
    public void choosePeer(FriendP2p.Peer peer) {
        if (snap.state != State.SCANNING || snap.host || p2p == null) {
            return;
        }
        setState(State.CONNECTING, "正在连接「" + peer.name + "」…");
        p2p.connect(peer);
    }

    /** 加入方输入 6 位码。 */
    public void submitCode(String six) {
        if (snap.state != State.CODE || snap.host || transport == null) {
            return;
        }
        final String code = six == null ? "" : six.trim();
        if (!code.matches("\\d{6}")) {
            snap.message = "请输入 6 位数字确认码";
            notifyChanged();
            return;
        }
        setState(State.SYNCING, "正在验证确认码并比对清单…");
        new Thread(() -> {
            try {
                FriendSession.Client c = new FriendSession.Client(transport,
                        FriendPrefs.deviceId(activity), FriendPrefs.deviceName(activity), code,
                        adapter, stage -> post(() -> {
                            snap.stage = stage;
                            notifyChanged();
                        }));
                client = c;
                c.connect();
                Map<String, Object> pv = c.preview();
                post(() -> {
                    snap.send = (int) com.home.assistant.data.friend.FJson.num(pv, "send");
                    snap.receive = (int) com.home.assistant.data.friend.FJson.num(pv, "receive");
                    snap.conflicts = (int) com.home.assistant.data.friend.FJson.num(pv, "conflicts");
                    snap.memberMerges = strings(pv.get("memberMerges"));
                    setState(State.PREVIEW, "确认后开始同步");
                });
            } catch (FriendSession.SyncException e) {
                post(() -> onClientError(e));
            } catch (Exception e) {
                post(() -> fail("连接失败：" + friendly(e)));
            }
        }, "friend-sync-connect").start();
    }

    private void onClientError(FriendSession.SyncException e) {
        if ("bad_code".equals(e.code)) {
            snap.triesLeft = Math.max(0, snap.triesLeft - 1);
            if (snap.triesLeft <= 0) {
                fail("确认码错误次数过多，本次已作废");
            } else {
                setState(State.CODE, "确认码不对，还可以再试 " + snap.triesLeft + " 次");
            }
            return;
        }
        if ("code_locked".equals(e.code)) {
            fail("确认码错误次数过多，本次已作废");
            return;
        }
        fail(e.getMessage());
    }

    /** 加入方确认开始同步。 */
    public void confirmSync() {
        if (snap.state != State.PREVIEW || snap.host || client == null) {
            return;
        }
        setState(State.SYNCING, "正在同步记录…");
        new Thread(() -> {
            try {
                FriendSession.Outcome out = client.sync();
                post(() -> {
                    snap.send = out.send;
                    snap.receive = out.receive;
                    snap.conflicts = out.conflicts;
                    snap.deleted = out.deleted;
                    snap.lastSyncAt = FriendPrefs.lastSyncAt(activity);
                    finish(true);
                });
            } catch (Exception e) {
                post(() -> fail("同步失败：" + friendly(e)));
            }
        }, "friend-sync-push").start();
    }

    public void cancel() {
        try {
            if (client != null) {
                client.cancel();
                client = null;
            }
        } catch (Exception ignore) {
        }
        rollbackAdapter();
        teardownNetwork();
        busy = false;
        setState(State.IDLE, "已取消，本机数据没有改动");
    }

    /** 完成/失败后回到 idle。 */
    public void reset() {
        teardownNetwork();
        busy = false;
        activity = null;
        snap.state = State.IDLE;
        snap.host = false;
        snap.message = "";
        snap.error = "";
        snap.code = "";
        snap.peerName = "";
        snap.send = 0;
        snap.receive = 0;
        snap.conflicts = 0;
        snap.deleted = 0;
        snap.triesLeft = FriendCode.MAX_TRIES;
        snap.peers = new ArrayList<>();
        snap.needPermission = false;
        snap.stage = "";
        snap.memberMerges = new ArrayList<>();
        notifyChanged();
    }

    /**
     * 页面从后台/系统设置回来：权限已经被授予就不再让用户点第二次，
     * 自动接着上次被打断的动作继续（发起→建组 / 加入→搜索）。
     */
    public void onPageResume(android.app.Activity a) {
        if (a == null || busy) {
            return;
        }
        boolean missing = FriendP2p.missingPermissions(a).length > 0;
        if (missing) {
            if (snap.state == State.IDLE && !snap.needPermission) {
                snap.needPermission = true;
                snap.permissionLabel = FriendP2p.permissionLabel();
                snap.message = "需要「" + snap.permissionLabel + "」权限才能发现另一台手机";
                notifyChanged();
            }
            return;
        }
        if (snap.needPermission) {
            // 权限已授予：清掉警示并自动继续（pendingHost 保留着上次的「发起/加入」）
            snap.needPermission = false;
            begin(a);
        }
    }

    public void onPermissionResult(boolean granted) {
        if (granted) {
            snap.needPermission = false;
            begin(activity);
        } else {
            snap.needPermission = true;
            snap.permissionLabel = FriendP2p.permissionLabel();
            snap.state = State.IDLE;
            snap.message = "需要「" + snap.permissionLabel + "」权限才能发现另一台手机";
            notifyChanged();
        }
    }

    /* ---------------- 内部 ---------------- */

    private void finish(boolean ok) {
        teardownNetwork();
        busy = false;
        activity = null;
        if (ok) {
            setState(State.DONE, "同步完成");
        } else {
            fail("同步没有完成");
        }
    }

    /** 一句话提示：toast 不依赖页面渲染时序，降级这类「同一帧被覆盖」的提示必须用它。 */
    private void toastUser(String message) {
        try {
            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception ignore) {
        }
    }

    private void fail(String message) {
        // 失败前可能已经 push 合并进了内存：回滚到会话开始时的快照，避免留下半份改动
        rollbackAdapter();
        teardownNetwork();
        busy = false;
        snap.lan = false;
        snap.error = message == null ? "同步失败" : message;
        setState(State.FAILED, snap.error);
    }

    /** 取消/失败时把内存里可能已合并的记录回滚到会话开始前（commit 成功前一律不落盘）。 */
    private void rollbackAdapter() {
        try {
            if (adapter != null) {
                adapter.rollback();
            }
        } catch (Exception ignore) {
        }
    }

    private void teardownNetwork() {
        stopLanNetworkWatch();
        lanMode = false;   // 会话结束/失败/取消都复位，避免下一次 P2P 会话被 LAN 掉线回调误判
        try {
            if (server != null) {
                server.close();
            }
        } catch (Exception ignore) {
        }
        try {
            if (client != null) {
                client.close();
            }
        } catch (Exception ignore) {
        }
        server = null;
        client = null;
        transport = null;
        try {
            if (p2p != null) {
                p2p.stop();
            }
        } catch (Exception ignore) {
        }
        p2p = null;
    }

    private void setState(State s, String message) {
        snap.state = s;
        snap.message = message == null ? "" : message;
        notifyChanged();
    }

    private void notifyChanged() {
        for (Listener l : listeners) {
            try {
                l.onFriendSyncChanged();
            } catch (Exception ignore) {
            }
        }
    }

    private void post(Runnable r) {
        main.post(r);
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        for (Object x : com.home.assistant.data.friend.FJson.asList(o)) {
            out.add(String.valueOf(x));
        }
        return out;
    }

    private static String friendly(Exception e) {
        String m = e == null ? null : e.getMessage();
        return m == null || m.isEmpty() ? "网络错误" : m;
    }
}
