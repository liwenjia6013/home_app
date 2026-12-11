package com.home.assistant.data;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

/**
 * 自动同步调度（零第三方库，不用 WorkManager）。
 * 触发：①App 进前台（距上次成功 ≥30s）；②本地保存后 5s 去抖。
 * 约束：总开关默认关；仅 Wi-Fi 开关默认开（非 Wi-Fi 不自动同步）；同步中再触发只排队一次、不并发；
 * 后台/进程被杀不触发；失败按 15s/60s/5min 退避重试最多 3 次，仅首次失败提示一次，401 立即停止。
 */
public final class AutoSync {
    private static final long FOREGROUND_GAP_MS = 30_000L;
    private static final long DEBOUNCE_MS = 5_000L;
    private static final long[] BACKOFF_MS = {15_000L, 60_000L, 300_000L};

    private static Context lastCtx;
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final Runnable DEBOUNCE = () -> fire(lastCtx, "save");

    private static volatile boolean running;
    private static volatile boolean queued;
    private static int failStreak;
    private static boolean toastShown;

    private AutoSync() {
    }

    /** App 进前台：距上次成功 ≥30s 才触发。 */
    public static void onForeground(Context c) {
        lastCtx = c.getApplicationContext();
        if (!enabled(lastCtx)) {
            return;
        }
        long last = SyncPrefs.lastSyncAt(lastCtx);
        if (last > 0 && System.currentTimeMillis() - last < FOREGROUND_GAP_MS) {
            return;
        }
        fire(lastCtx, "foreground");
    }

    /** 本地保存后：5s 去抖再触发（连续多次保存只跑一次）。 */
    public static void onDataChanged(Context c) {
        lastCtx = c.getApplicationContext();
        // 双保险①：同步过程自己会写盘，running 期间不排下一轮，避免「同步→save→再同步」死循环
        if (running) {
            return;
        }
        // 双保险②：刚成功同步过就跳过（与进前台同一 30s 门槛）
        if (recentSuccess(lastCtx)) {
            return;
        }
        if (!enabled(lastCtx)) {
            return;
        }
        H.removeCallbacks(DEBOUNCE);
        H.postDelayed(DEBOUNCE, DEBOUNCE_MS);
    }

    private static boolean recentSuccess(Context c) {
        long last = SyncPrefs.lastSyncAt(c);
        return last > 0 && System.currentTimeMillis() - last < FOREGROUND_GAP_MS;
    }

    /** 是否有云同步在跑（手动或自动）：好友同步用它做全局互斥。 */
    public static boolean isBusy() {
        return running;
    }

    /** 手动同步开始：占位，避免自动同步插队并发。 */
    public static void markManualBusy() {
        running = true;
    }

    /** 手动同步结束：释放占位，若有排队则补跑一次。 */
    public static void markManualDone() {
        running = false;
        if (queued) {
            queued = false;
            fire(lastCtx, "queued");
        }
    }

    /** 手动同步成功后清除自动同步的行内失败提示。 */
    public static void clearState(Context c) {
        SyncPrefs.setAutoState(c, "", 0);
        failStreak = 0;
    }

    /** 设置页显示用：最近一次自动同步的行内状态（空串=正常）。 */
    public static String state(Context c) {
        return SyncPrefs.autoState(c);
    }

    private static boolean enabled(Context c) {
        if (!SyncPrefs.autoSync(c) || SyncPrefs.server(c).isEmpty() || SyncPrefs.username(c).isEmpty()) {
            return false;
        }
        return !SyncPrefs.wifiOnly(c) || onWifi(c);
    }

    private static boolean onWifi(Context c) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) {
            return false;
        }
        Network n = cm.getActiveNetwork();
        NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
        return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    private static void fire(final Context c, String why) {
        if (c == null || !enabled(c)) {
            return;
        }
        // 好友同步与云同步共用 Store：好友同步进行中，自动同步直接让路（结束后的保存会再触发）
        if (FriendSyncManager.active()) {
            queued = true;
            return;
        }
        if (running) {
            queued = true;  // 同步中再触发：只排队一次，不并发
            return;
        }
        // queued 补跑要绕过「刚成功过」门槛（规格：结束后补跑一次）；其余触发仍受 30s 节流防死循环
        if (!"queued".equals(why) && recentSuccess(c)) {
            return;
        }
        running = true;
        H.removeCallbacks(DEBOUNCE);
        android.util.Log.i("AutoSync", "start " + why);
        SyncEngine.sync(c, (ok, msg) -> H.post(() -> {
            running = false;
            if (ok) {
                failStreak = 0;
                toastShown = false;
                boolean partial = msg != null
                        && (msg.contains("部分失败") || msg.contains("删除未同步") || msg.contains("同步未完成"));
                if (partial) {
                    // 部分失败：数据有改动但没全成功，行内要留着提示，不能当「正常」清掉
                    SyncPrefs.setAutoState(c, msg, System.currentTimeMillis());
                } else {
                    SyncPrefs.setAutoState(c, "", 0);
                }
            } else {
                boolean auth = msg != null && msg.contains("登录已失效");
                SyncPrefs.setAutoState(c, auth
                        ? "登录已失效，自动同步已停止，请重新登录"
                        : (msg == null || msg.isEmpty() ? "同步失败" : msg), System.currentTimeMillis());
                if (auth) {
                    failStreak = 0;  // 401：停止重试，只留行内状态
                    toastShown = true;
                } else if (failStreak < BACKOFF_MS.length) {
                    long delay = BACKOFF_MS[failStreak];
                    failStreak++;
                    H.postDelayed(() -> fire(c, "retry"), delay);
                }
                toastShown = true;  // 同一次失败只提示一次（由设置页读 state 显示）
            }
            if (queued) {
                queued = false;
                fire(c, "queued");
            }
        }));
    }
}
