package com.home.assistant.data;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.home.assistant.R;

/**
 * 提醒的本地通知：渠道、权限、排期、发送全在这里，别处不要再碰 AlarmManager。
 *
 * 排期策略：全量只维护「最近一条」——每次重算所有提醒的下一次触发时刻，取最早的一条，
 * 先 cancel 旧闹钟再 setAndAllowWhileIdle 排新的。用非精确闹钟是刻意的取舍：
 * SCHEDULE_EXACT_ALARM 在 Android 12+ 要单独申请，家庭提醒不需要卡到秒。
 * 代价是系统可能推迟几分钟（省电模式下更久），查杀/重启后闹钟丢失也不会自动重排。
 */
public final class Notify {
    public static final String CHANNEL = "reminders";
    /** 运行时申请通知权限的 requestCode，和页面的 43xx 不重叠。 */
    public static final int REQ_NOTIFICATIONS = 4100;
    /** 提醒正文最多显示这么多字，再长就折行由 BigText 承接。 */
    private static final int TEXT_MAX = 120;
    private static final int ALARM = 7100;
    private static final int NOTIFICATION_ID = 7100;
    private static final String PREFS = "notify_state";
    private static final String KEY_ASKED = "asked";
    /** 每条提醒最后一次已投递的触发时刻，防同一次触发被投递两遍（键 = 前缀 + 提醒 id，同名不同条各记各的）。 */
    private static final String KEY_DONE = "done:";
    /** 通知 id = 基数 + 提醒 id：每条提醒一个稳定 id，同一时刻多条各自一条通知，不会互相覆盖。 */

    private Notify() {
    }

    /* ---------------- 权限 ---------------- */

    /** 通知现在能不能真的弹出来：系统级开关 + API 33 起的运行时授权都算。 */
    public static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return nm != null && nm.areNotificationsEnabled();
    }

    /** 设置页那一行右侧的值；被拒时这句话本身就是重新开启的入口。 */
    public static String statusText(Context c) {
        return allowed(c) ? "已允许 · 本机提醒" : "未允许 · 点此重新开启";
    }

    /**
     * 申请通知权限。返回 true 表示已经允许；false 表示已经弹了系统对话框或把用户送到系统设置，
     * 调用方不要弹第二个提示，等 onResume 再刷新界面。
     */
    public static boolean ask(Activity a) {
        if (allowed(a)) {
            return true;
        }
        // API 33+ 第一次走系统运行时对话框；已经拒绝过（或系统只给「不再询问」的结果）就直接去设置页，
        // 重复 requestPermissions 在「不再询问」状态下不会再弹，用户会以为按钮坏了。
        if (Build.VERSION.SDK_INT >= 33 && !prefs(a).getBoolean(KEY_ASKED, false)) {
            prefs(a).edit().putBoolean(KEY_ASKED, true).apply();
            a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            return false;
        }
        openSettings(a);
        return false;
    }

    /**
     * 首装 / 首次有东西要排期时主动问一次通知权限（需求 §5：首次启动 API 33+ 在首次排期时弹系统弹窗）。
     * 只主动问一次：已授予、已经问过（含拒绝）、或当前没有任何会触发的提醒，都不再打扰。
     * 拒绝后不影响使用，重开入口仍在设置页「提醒通知」与提醒页横条（走 {@link #ask}）。
     */
    public static void askOnFirstRun(Activity a) {
        if (Build.VERSION.SDK_INT < 33 || allowed(a)) {
            return;
        }
        if (prefs(a).getBoolean(KEY_ASKED, false)) {
            return;
        }
        if (!hasPending()) {
            return;
        }
        requestOnce(a);
    }

    /** 清空数据时重置「已问过通知权限」标记，下次可重新申请。 */
    public static void clearAsked(Context c) {
        prefs(c).edit().remove(KEY_ASKED).apply();
    }

    /**
     * B5d：保存提醒后补一次申请。首装空档案首次进入时没有待排期提醒、不会问，
     * 用户刚建的第一条提醒建完就该问一次，否则要等下次启动才弹（那条提醒可能永远不响）。
     * 仍然只主动问一次：已授权或 asked 已置位都不再弹，避免每次保存都弹。
     */
    public static void askAfterSave(Activity a) {
        if (Build.VERSION.SDK_INT < 33 || allowed(a)) {
            return;
        }
        if (prefs(a).getBoolean(KEY_ASKED, false)) {
            return;
        }
        requestOnce(a);
    }

    /** 只弹一次的系统权限请求：先落 asked 标记，再 request，调用方负责判重。 */
    private static void requestOnce(Activity a) {
        prefs(a).edit().putBoolean(KEY_ASKED, true).apply();
        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
    }

    /** 是否还有会触发的提醒（不重复且已过期的不算），首次启动据此决定要不要弹权限框。 */
    public static boolean hasPending() {
        long now = System.currentTimeMillis();
        for (Data.Reminder r : Data.REMINDERS) {
            if (nextAt(r, now) > 0) {
                return true;
            }
        }
        return false;
    }

    /** 跳系统的本 App 通知设置；个别定制系统没有这一页时退到应用详情。 */
    public static void openSettings(Context c) {
        if (!(c instanceof Activity)) {
            return;
        }
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (ActivityNotFoundException e) {
            try {
                c.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (ActivityNotFoundException ignored) {
                android.util.Log.w("Notify", "no notification settings screen");
            }
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* ---------------- 渠道 ---------------- */

    /** minSdk 26 起渠道一定存在，不用版本分支；重复建同名渠道是幂等的。 */
    public static void ensureChannel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(CHANNEL, "家庭提醒", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("账单到期、家庭提醒与生日，到点在本机通知");
        ch.enableVibration(true);
        nm.createNotificationChannel(ch);
    }

    /* ---------------- 排期 ---------------- */

    /** 重算并只保留最近一条闹钟。保存后、启动时、通知触发后都调这里。 */
    public static void reschedule(Context c) {
        ensureChannel(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long at = Long.MAX_VALUE;
        for (Data.Reminder r : Data.REMINDERS) {
            long t = nextAt(r, now);
            if (t > 0 && t < at) {
                at = t;
            }
        }
        // PendingIntent 的相等判断不看 extras，所以同一个 requestCode 就能取消掉上一条。
        am.cancel(intent(c, null, 0));
        if (at == Long.MAX_VALUE) {
            return;
        }
        try {
            // 把「本次闹钟预定触发的时刻」带过去：真触发时可能被系统推迟 1~2 分钟，
            // 靠它才能算出这段时间里有哪些提醒到点了，而不是按「现在」重算把同刻的漏掉。
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(c, null, at));
        } catch (SecurityException e) {
            // 极少数定制系统连非精确闹钟也拦，退化成本次运行内不排期，界面仍可用。
            android.util.Log.w("Notify", "schedule failed", e);
        }
    }

    private static PendingIntent intent(Context c, String title, long at) {
        Intent i = new Intent(c, NotifyReceiver.class).setAction(NotifyReceiver.ACTION_FIRE);
        if (title != null) {
            i.putExtra(NotifyReceiver.EXTRA_TITLE, title);
        }
        if (at > 0) {
            i.putExtra(NotifyReceiver.EXTRA_AT, at);
        }
        return PendingIntent.getBroadcast(c, ALARM, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * 这条提醒的下一次触发时刻（毫秒）；0 表示不再触发。
     * 重复展开（每天/每周/每月/每年/自定义 N 天·周·月·年）与月末钳制统一收在 {@link Data#nextOccurrence}，
     * 与日历打点 {@link Data#firesOn} 共用同一套规则，这里只做转发，别处不要再写一份排期逻辑。
     */
    public static long nextAt(Data.Reminder r, long now) {
        return Data.nextOccurrence(r, now);
    }

    /* ---------------- 发送 ---------------- */

    /**
     * 闹钟到点：把「从预定时刻到现在」之间到点的提醒**逐条**投递，再统一重算下一条。
     *
     * 原来只取「现在之后最早的一条」，同刻第二条会被按「现在」重算成已过期而静默丢掉；
     * 现在以闹钟的预定时刻为窗口起点，窗口内每条各发一条通知（通知 id = 基数 + 提醒 id，互不覆盖），
     * 并按「提醒 id + 触发时刻」记账，同一条同一时刻不会投两遍（同名不同条各记各的）。
     * 窗口也可能是系统把非精确闹钟推迟 1~2 分钟后撑开的：这段里到点的提醒一起补上，不跳过。
     */
    public static void fire(Context c, String title, long scheduledFor) {
        // 进程被系统回收后闹钟仍会到点，这时内存里没有 Data，先补一次读盘。
        if (Data.REMINDERS.isEmpty()) {
            Store.load(c);
        }
        long now = System.currentTimeMillis();
        long from = scheduledFor > 0 && scheduledFor <= now ? scheduledFor : now;
        for (Data.Reminder r : Data.REMINDERS) {
            long at = nextAt(r, from - 1);
            if (at <= 0 || at > now) {
                continue;
            }
            if (deliveredAt(c, r.id) == at) {
                continue;
            }
            // 先记账再发：系统重投、进程重启都不会让同一次触发发两遍
            markDelivered(c, r.id, at);
            if (allowed(c)) {
                String body = r.note != null && !r.note.isEmpty() ? r.note : "到点了，点开看看";
                // 提前提醒：标题带「（提前 N 天）」说明为什么比日期早响
                String notifTitle = r.aheadIdx > 0 ? r.title + "（提前 " + r.aheadIdx + " 天）" : r.title;
                post(c, notifTitle, body, idOf(r.id));
            }
        }
        reschedule(c);
    }

    /** 记账键用提醒的稳定 id：同名不同条也各记各的，不会互相顶掉。 */
    private static long deliveredAt(Context c, int id) {
        return prefs(c).getLong(KEY_DONE + id, 0L);
    }

    private static void markDelivered(Context c, int id, long at) {
        prefs(c).edit().putLong(KEY_DONE + id, at).apply();
    }

    /** 通知 id = 基数 + 提醒 id：每条提醒一个稳定 id，重发复用自身、不同提醒不会撞号。 */
    private static int idOf(int reminderId) {
        return NOTIFICATION_ID + Math.max(1, reminderId);
    }

    private static void post(Context c, String title, String text, int id) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        String body = text.length() > TEXT_MAX ? text.substring(0, TEXT_MAX) + "…" : text;
        Notification.Builder b = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify_bell)
                // 提醒标题里的「自定义提醒 · 」是内部前缀（识别/去重用），通知栏只展示用户语义
                .setContentTitle(title == null ? "" : title.replaceFirst("^自定义提醒 · ", ""))
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis());
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open != null) {
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            b.setContentIntent(PendingIntent.getActivity(c, NOTIFICATION_ID, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        nm.notify(id, b.build());
    }
}
