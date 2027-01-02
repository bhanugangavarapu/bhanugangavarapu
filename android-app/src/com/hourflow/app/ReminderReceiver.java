package com.hourflow.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ReminderReceiver extends BroadcastReceiver {
    public static final String CHANNEL_ID = "hourflow_reminders_v2";
    public static final int NOTIF_ID = 4201;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent != null ? intent.getAction() : "";
        boolean isSnooze = AlarmScheduler.ACTION_SNOOZE_FIRE.equals(action);
        AppConfig cfg = AppConfig.load(ctx);
        long now = System.currentTimeMillis();

        if (!isSnooze) AlarmScheduler.scheduleNext(ctx);
        if (!isSnooze && cfg.isPaused(now)) return;
        if (!isSnooze && !AlarmScheduler.isWithinActiveWindow(cfg, now)) return;

        String spoken = cfg.buildSpeechText(now, ctx);
        showReminderNotification(ctx, cfg, now, spoken, false);
        // Run chime + personal clip / TTS inside a foreground service so locked-screen Doze never kills audio
        AnnouncementService.startSafely(ctx, spoken, now, false, NOTIF_ID, false, null);
        HourFlowWidgetProvider.updateAll(ctx);
    }

    public static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "Spoken Time Reminders",
                NotificationManager.IMPORTANCE_HIGH
        );
        ch.setDescription("HourFlow time announcements with repeat voice, quick note, and snooze actions.");
        ch.enableLights(true);
        ch.setLightColor(Color.parseColor("#38BDF8"));
        ch.enableVibration(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    public static Notification buildMinimalForegroundNotification(Context ctx, String title, String body, String channelId) {
        if (TaskAlarmReceiver.TASK_CHANNEL_ID.equals(channelId)) {
            TaskAlarmReceiver.ensureChannel(ctx);
        } else {
            ensureChannel(ctx);
        }
        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, channelId)
                : new Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH);
        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(Color.parseColor("#38BDF8"))
                .setContentTitle(title == null || title.isEmpty() ? "HourFlow Reminder" : title)
                .setContentText(body == null ? "" : body)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true);
        return nb.build();
    }

    public static Notification buildReminderNotification(Context ctx, AppConfig cfg, long nowMs, String spokenText, boolean isTest) {
        ensureChannel(ctx);
        String timeLabel = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(nowMs));
        String title = (isTest ? "Preview • " : "") + timeLabel + " Reminder";
        String body = (spokenText == null || spokenText.trim().isEmpty()) ? cfg.buildSpeechText(nowMs, ctx) : spokenText;
        Icon actionIcon = Icon.createWithResource(ctx, R.drawable.ic_stat_hourflow);

        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                ctx, 2001, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent noteIntent = new Intent(ctx, MainActivity.class);
        noteIntent.setAction(MainActivity.ACTION_NEW_NOTE);
        noteIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent notePi = PendingIntent.getActivity(
                ctx, 2005, noteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent diaryIntent = new Intent(ctx, MainActivity.class);
        diaryIntent.setAction(MainActivity.ACTION_OPEN_DIARY);
        long prevHourMs = Math.max(0L, nowMs - 3600_000L);
        java.util.Calendar pCal = java.util.Calendar.getInstance();
        pCal.setTimeInMillis(prevHourMs);
        diaryIntent.putExtra(MainActivity.EXTRA_DIARY_DATE, DiaryBlock.keyFromCalendar(pCal));
        diaryIntent.putExtra(MainActivity.EXTRA_DIARY_SLOT, pCal.get(java.util.Calendar.HOUR_OF_DAY) * 4);
        diaryIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent diaryPi = PendingIntent.getActivity(
                ctx, 2006, diaryIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent snoozeIntent = new Intent(ctx, NotificationActionReceiver.class);
        snoozeIntent.setAction(NotificationActionReceiver.ACTION_SNOOZE);
        PendingIntent snoozePi = PendingIntent.getBroadcast(
                ctx, 2003, snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH);

        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(Color.parseColor("#38BDF8"))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .addAction(new Notification.Action.Builder(actionIcon, "Log Hour", diaryPi).build())
                .addAction(new Notification.Action.Builder(actionIcon, "+ Note", notePi).build())
                .addAction(new Notification.Action.Builder(actionIcon, "Snooze " + cfg.snoozeMinutes + "m", snoozePi).build());
        return nb.build();
    }

    public static void showReminderNotification(Context ctx, AppConfig cfg, long nowMs, String spokenText, boolean isTest) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        try {
            nm.notify(NOTIF_ID, buildReminderNotification(ctx, cfg, nowMs, spokenText, isTest));
        } catch (Throwable ignored) {}
    }
}
