package com.hourflow.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class HourFlowWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET_TOGGLE_PAUSE = "com.hourflow.app.WIDGET_TOGGLE_PAUSE";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            updateSingle(ctx, mgr, id);
        }
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (intent != null && ACTION_WIDGET_TOGGLE_PAUSE.equals(intent.getAction())) {
            AppConfig cfg = AppConfig.load(ctx);
            long now = System.currentTimeMillis();
            if (cfg.isPaused(now)) {
                cfg.remindersEnabled = true;
                cfg.pausedUntilMs = 0L;
            } else {
                cfg.pausedUntilMs = now + 60 * 60_000L; // pause 1 hour from widget
            }
            cfg.save(ctx);
            AlarmScheduler.scheduleNext(ctx);
            updateAll(ctx);
        }
    }

    public static void updateAll(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            ComponentName cn = new ComponentName(ctx, HourFlowWidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids != null) {
                for (int id : ids) updateSingle(ctx, mgr, id);
            }
        } catch (Exception ignored) {
        }
    }

    private static void updateSingle(Context ctx, AppWidgetManager mgr, int widgetId) {
        AppConfig cfg = AppConfig.load(ctx);
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);
        int todayCount = DataStore.countToday(ctx);

        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_hourflow);

        if (paused) {
            rv.setTextViewText(R.id.widget_status, "PAUSED");
            rv.setTextColor(R.id.widget_status, Color.parseColor("#FBBF24"));
            rv.setInt(R.id.widget_status, "setBackgroundResource", R.drawable.widget_pill_paused_bg);
            rv.setTextViewText(R.id.widget_btn_pause, "Resume");
            rv.setTextViewText(R.id.widget_next_label, "REMINDERS PAUSED");
            rv.setViewVisibility(R.id.widget_chronometer, View.GONE);
            String resumeInfo = cfg.pausedUntilMs > now
                    ? "Resumes at " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(cfg.pausedUntilMs))
                    : "Tap Resume to restart";
            rv.setTextViewText(R.id.widget_next_time, resumeInfo + " • " + todayCount + " today");
        } else {
            rv.setTextViewText(R.id.widget_status, "ACTIVE");
            rv.setTextColor(R.id.widget_status, Color.parseColor("#7DD3FC"));
            rv.setInt(R.id.widget_status, "setBackgroundResource", R.drawable.widget_pill_bg);
            rv.setTextViewText(R.id.widget_btn_pause, "Pause 1h");
            rv.setTextViewText(R.id.widget_next_label, "NEXT CHECK-IN IN");
            rv.setViewVisibility(R.id.widget_chronometer, View.VISIBLE);

            long nextMs = cfg.nextAlarmMs;
            if (nextMs <= now) {
                nextMs = AlarmScheduler.computeNextTriggerMs(cfg, now);
            }
            long delta = Math.max(1000L, nextMs - now);
            rv.setChronometer(R.id.widget_chronometer, SystemClock.elapsedRealtime() + delta, null, true);
            rv.setChronometerCountDown(R.id.widget_chronometer, true);

            String nextStr = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(nextMs));
            rv.setTextViewText(R.id.widget_next_time, "At " + nextStr + " • " + todayCount + " logged today");
        }

        // Toggle Pause intent
        Intent pauseIntent = new Intent(ctx, HourFlowWidgetProvider.class);
        pauseIntent.setAction(ACTION_WIDGET_TOGGLE_PAUSE);
        PendingIntent pausePi = PendingIntent.getBroadcast(
                ctx, 3001, pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        rv.setOnClickPendingIntent(R.id.widget_btn_pause, pausePi);

        // Open Check-in modal intent
        Intent logIntent = new Intent(ctx, MainActivity.class);
        logIntent.setAction(MainActivity.ACTION_OPEN_CHECKIN);
        logIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent logPi = PendingIntent.getActivity(
                ctx, 3002, logIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        rv.setOnClickPendingIntent(R.id.widget_btn_log, logPi);

        // Root opens app
        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(
                ctx, 3003, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        rv.setOnClickPendingIntent(R.id.widget_root, openPi);

        mgr.updateAppWidget(widgetId, rv);
    }
}
