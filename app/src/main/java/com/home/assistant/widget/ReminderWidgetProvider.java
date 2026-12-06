package com.home.assistant.widget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

import com.home.assistant.R;
import com.home.assistant.data.Data;
import com.home.assistant.data.WidgetData;
import com.home.assistant.ui.activity.HomeActivity;

import java.util.Calendar;
import java.util.List;

/** 桌面小组件：3 种规格（2×2 今日 / 2×4 今日+未来7天 / 4×4 大号），每日 00:05 刷新、点击进提醒 Tab。 */
public class ReminderWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "com.home.assistant.widget.REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        int layout = layoutFor(getClass());
        RemoteViews v = build(c, layout);
        for (int id : ids) {
            m.updateAppWidget(id, v);
        }
        scheduleDaily(c);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        if (ACTION_REFRESH.equals(a) || AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(a)) {
            refreshAll(c);
            scheduleDaily(c);
        } else {
            super.onReceive(c, i);
        }
    }

    @Override
    public void onEnabled(Context c) {
        scheduleDaily(c);
    }

    /** 数据变更后立即刷新一次（Store.save 调用）。 */
    public static void broadcastRefresh(Context c) {
        c.sendBroadcast(new Intent(c, ReminderWidgetProvider.class).setAction(ACTION_REFRESH));
    }

    static int layoutFor(Class<?> clz) {
        if (clz == ReminderWidgetProvider2x4.class) {
            return R.layout.widget_2x4;
        }
        if (clz == ReminderWidgetProvider4x4.class) {
            return R.layout.widget_4x4;
        }
        return R.layout.widget_2x2;
    }

    private static void refreshAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        render(c, m, R.layout.widget_2x2, new ComponentName(c, ReminderWidgetProvider.class));
        render(c, m, R.layout.widget_2x4, new ComponentName(c, ReminderWidgetProvider2x4.class));
        render(c, m, R.layout.widget_4x4, new ComponentName(c, ReminderWidgetProvider4x4.class));
    }

    private static void render(Context c, AppWidgetManager m, int layout, ComponentName cn) {
        int[] ids = m.getAppWidgetIds(cn);
        if (ids.length == 0) {
            return;
        }
        RemoteViews v = build(c, layout);
        for (int id : ids) {
            m.updateAppWidget(id, v);
        }
    }

    static RemoteViews build(Context c, int layout) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        List<WidgetData.Row> today = WidgetData.today(c);
        List<WidgetData.Row> fut = WidgetData.future7(c);
        String todayTitle = "今天 · " + Data.month() + "月" + Data.day() + "日";

        if (layout == R.layout.widget_2x2) {
            v.setTextViewText(R.id.w_title, todayTitle);
            fill(v, today, new int[]{R.id.w_r1, R.id.w_r2}, R.id.w_more, "今天没有提醒", 0);
        } else if (layout == R.layout.widget_2x4) {
            v.setTextViewText(R.id.w_title_left, todayTitle);
            fill(v, today, new int[]{R.id.w_l1, R.id.w_l2}, R.id.w_l_more, "今天没有提醒", 0);
            fill(v, fut, new int[]{R.id.w_r1, R.id.w_r2, R.id.w_r3}, R.id.w_r_more, "未来 7 天没有提醒", 2);
        } else {
            v.setTextViewText(R.id.w_title_top, todayTitle);
            fill(v, today, new int[]{R.id.w_t1, R.id.w_t2, R.id.w_t3}, R.id.w_t_more, "今天没有提醒", 0);
            fill(v, fut, new int[]{R.id.w_b1, R.id.w_b2, R.id.w_b3, R.id.w_b4}, R.id.w_b_more, "未来 7 天没有提醒", 1);
        }

        Intent open = new Intent(c, HomeActivity.class).putExtra("tab", 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        v.setOnClickPendingIntent(R.id.w_root, pi);
        return v;
    }

    /** mode 0=HH:mm 标题（今天）、1=M/d HH:mm 标题（未来 4×4）、2=M/d 标题（未来 2×4 右栏窄）。 */
    private static void fill(RemoteViews v, List<WidgetData.Row> rows, int[] rowIds, int moreId, String empty, int mode) {
        if (rows.isEmpty()) {
            v.setTextViewText(rowIds[0], empty);
            for (int i = 1; i < rowIds.length; i++) {
                v.setTextViewText(rowIds[i], "");
            }
            v.setViewVisibility(moreId, View.GONE);
            return;
        }
        int shown = Math.min(rows.size(), rowIds.length);
        for (int i = 0; i < shown; i++) {
            v.setTextViewText(rowIds[i], fmt(rows.get(i), mode));
        }
        for (int i = shown; i < rowIds.length; i++) {
            v.setTextViewText(rowIds[i], "");
        }
        int hidden = rows.size() - shown;
        if (hidden > 0) {
            v.setTextViewText(moreId, "还有 " + hidden + " 条");
            v.setViewVisibility(moreId, View.VISIBLE);
        } else {
            v.setViewVisibility(moreId, View.GONE);
        }
    }

    private static String fmt(WidgetData.Row r, int mode) {
        switch (mode) {
            case 1:
                return r.m + "/" + r.d + " " + r.time + "  " + r.title;
            case 2:
                return r.m + "/" + r.d + "  " + r.title;
            default:
                return r.time + "  " + r.title;
        }
    }

    private static void scheduleDaily(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 5);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_YEAR, 1);
        Intent i = new Intent(c, WidgetTickReceiver.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
    }
}
