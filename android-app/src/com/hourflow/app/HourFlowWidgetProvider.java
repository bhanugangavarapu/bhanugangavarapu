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
    public static final String ACTION_WIDGET_SPEAK_NOW = "com.hourflow.app.WIDGET_SPEAK_NOW";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] appWidgetIds) {
        for (int id : appWidgetIds) updateSingle(ctx, mgr, id);
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        AppConfig cfg = AppConfig.load(ctx);
        long now = System.currentTimeMillis();

        if (ACTION_WIDGET_TOGGLE_PAUSE.equals(action)) {
            if (cfg.isPaused(now)) {
                cfg.remindersEnabled = true;
                cfg.pausedUntilMs = 0L;
            } else {
                cfg.pausedUntilMs = now + 60 * 60_000L;
            }
            cfg.save(ctx);
            AlarmScheduler.scheduleNext(ctx);
            updateAll(ctx);
        } else if (ACTION_WIDGET_SPEAK_NOW.equals(action)) {
            TtsHelper.playAlert(ctx, cfg, cfg.buildSpeechText(now, ctx), true);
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
        } catch (Throwable ignored) {}
    }

    private static void updateSingle(Context ctx, AppWidgetManager mgr, int widgetId) {
        AppConfig cfg = AppConfig.load(ctx);
        long now = System.currentTimeMillis();
        boolean paused = cfg.isPaused(now);
        int openTasks = NoteStore.openTaskCount(ctx);
        String taskSuffix = openTasks == 1 ? "1 open task" : openTasks + " open tasks";

        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_hourflow);

        if (paused) {
            rv.setTextViewText(R.id.widget_status, "PAUSED");
            rv.setTextColor(R.id.widget_status, Color.parseColor("#FBBF24"));
            rv.setInt(R.id.widget_status, "setBackgroundResource", R.drawable.widget_pill_paused_bg);
            rv.setTextViewText(R.id.widget_btn_pause, "Resume");
            rv.setTextViewText(R.id.widget_next_label, "REMINDERS PAUSED");
            rv.setViewVisibility(R.id.widget_chronometer, View.GONE);
            String resumeInfo = cfg.pausedUntilMs > now
                    ? "Resumes " + new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(cfg.pausedUntilMs))
                    : "Tap Resume";
            rv.setTextViewText(R.id.widget_next_time, resumeInfo + " • " + taskSuffix);
        } else {
            rv.setTextViewText(R.id.widget_status, "ACTIVE");
            rv.setTextColor(R.id.widget_status, Color.parseColor("#7DD3FC"));
            rv.setInt(R.id.widget_status, "setBackgroundResource", R.drawable.widget_pill_bg);
            rv.setTextViewText(R.id.widget_btn_pause, "Pause 1h");
            rv.setTextViewText(R.id.widget_next_label, "NEXT REMINDER IN");
            rv.setViewVisibility(R.id.widget_chronometer, View.VISIBLE);

            long nextMs = cfg.nextAlarmMs;
            if (nextMs <= now) nextMs = AlarmScheduler.computeNextTriggerMs(cfg, now);
            long delta = Math.max(1000L, nextMs - now);
            rv.setChronometer(R.id.widget_chronometer, SystemClock.elapsedRealtime() + delta, null, true);
            rv.setChronometerCountDown(R.id.widget_chronometer, true);

            String nextStr = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(nextMs));
            rv.setTextViewText(R.id.widget_next_time, "At " + nextStr + " • " + taskSuffix);
        }

        Intent pauseIntent = new Intent(ctx, HourFlowWidgetProvider.class);
        pauseIntent.setAction(ACTION_WIDGET_TOGGLE_PAUSE);
        rv.setOnClickPendingIntent(R.id.widget_btn_pause, PendingIntent.getBroadcast(
                ctx, 3001, pauseIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent speakIntent = new Intent(ctx, HourFlowWidgetProvider.class);
        speakIntent.setAction(ACTION_WIDGET_SPEAK_NOW);
        rv.setOnClickPendingIntent(R.id.widget_btn_speak, PendingIntent.getBroadcast(
                ctx, 3002, speakIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent noteIntent = new Intent(ctx, MainActivity.class);
        noteIntent.setAction(MainActivity.ACTION_NEW_NOTE);
        noteIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.widget_btn_note, PendingIntent.getActivity(
                ctx, 3004, noteIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent recIntent = new Intent(ctx, MainActivity.class);
        recIntent.setAction(MainActivity.ACTION_START_RECORD);
        recIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.widget_btn_rec, PendingIntent.getActivity(
                ctx, 3005, recIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
                ctx, 3003, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        mgr.updateAppWidget(widgetId, rv);
    }
}
