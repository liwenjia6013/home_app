package com.home.assistant.widget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 每日 00:05 刷新小组件，并重排下一天；日期/时区变化兜底。 */
public class WidgetTickReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        ReminderWidgetProvider.broadcastRefresh(context);
    }
}
