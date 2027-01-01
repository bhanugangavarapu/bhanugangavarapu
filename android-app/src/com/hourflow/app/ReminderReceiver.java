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

        if (!isSnooze) {
            AlarmScheduler.scheduleNext(ctx);
        }

        if (!isSnooze && cfg.isPaused(now)) {
            return;
        }
        if (!isSnooze && !AlarmScheduler.isWithinActiveWindow(cfg, now)) {
            return;
        }

        String spoken = cfg.buildSpeechText(now);
        showReminderNotification(ctx, cfg, now, spoken, false);
        TtsHelper.playAlert(ctx, cfg, spoken, false);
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
        ch.setDescription("HourFlow time announcements with repeat voice and snooze actions.");
        ch.enableLights(true);
        ch.setLightColor(Color.parseColor("#38BDF8"));
        ch.enableVibration(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    public static void showReminderNotification(Context ctx, AppConfig cfg, long nowMs, String spokenText, boolean isTest) {
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        String timeLabel = new SimpleDateFormat("h:mm a", Locale.getDefault()).format(new Date(nowMs));
        String title = (isTest ? "Preview • " : "") + timeLabel + " Reminder";
        String body = (spokenText == null || spokenText.trim().isEmpty()) ? cfg.buildSpeechText(nowMs) : spokenText;
        Icon actionIcon = Icon.createWithResource(ctx, R.drawable.ic_stat_hourflow);

        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                ctx, 2001, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        // Repeat Voice action
        Intent repeatIntent = new Intent(ctx, NotificationActionReceiver.class);
        repeatIntent.setAction(NotificationActionReceiver.ACTION_REPEAT_VOICE);
        repeatIntent.putExtra(NotificationActionReceiver.EXTRA_TEXT, body);
        PendingIntent repeatPi = PendingIntent.getBroadcast(
                ctx, 2002, repeatIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Action repeatAction = new Notification.Action.Builder(
                actionIcon, "Repeat", repeatPi).build();

        // Snooze action
        Intent snoozeIntent = new Intent(ctx, NotificationActionReceiver.class);
        snoozeIntent.setAction(NotificationActionReceiver.ACTION_SNOOZE);
        PendingIntent snoozePi = PendingIntent.getBroadcast(
                ctx, 2003, snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Action snoozeAction = new Notification.Action.Builder(
                actionIcon, "Snooze " + cfg.snoozeMinutes + "m", snoozePi).build();

        // Dismiss action
        Intent dismissIntent = new Intent(ctx, NotificationActionReceiver.class);
        dismissIntent.setAction(NotificationActionReceiver.ACTION_DISMISS);
        PendingIntent dismissPi = PendingIntent.getBroadcast(
                ctx, 2004, dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification.Action dismissAction = new Notification.Action.Builder(
                actionIcon, "Dismiss", dismissPi).build();

        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH);

        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(Color.parseColor("#38BDF8"))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .addAction(repeatAction)
                .addAction(snoozeAction)
                .addAction(dismissAction);

        try {
            nm.notify(NOTIF_ID, nb.build());
        } catch (Throwable ignored) {
        }
    }
}
