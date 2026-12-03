package com.home.assistant.data;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 闹钟到点的接收器：只做转发，排期和发通知都在 Notify 里。
 * 不 export，只由本 App 的 PendingIntent 触发。
 */
public class NotifyReceiver extends BroadcastReceiver {
    public static final String ACTION_FIRE = "com.home.assistant.action.REMIND";
    public static final String EXTRA_TITLE = "reminder_title";
    /** 本次闹钟预定触发的时刻：投递窗口的起点，用于补上被系统推迟期间到点的提醒。 */
    public static final String EXTRA_AT = "reminder_at";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_FIRE.equals(intent.getAction())) {
            return;
        }
        Notify.fire(context, intent.getStringExtra(EXTRA_TITLE), intent.getLongExtra(EXTRA_AT, 0L));
    }
}
