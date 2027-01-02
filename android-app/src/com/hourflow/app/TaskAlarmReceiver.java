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

public class TaskAlarmReceiver extends BroadcastReceiver {
    public static final String ACTION_TASK_ALARM = "com.hourflow.app.ACTION_TASK_ALARM";
    public static final String EXTRA_NOTE_ID = "extra_note_id";
    public static final String TASK_CHANNEL_ID = "hourflow_task_alarms_v1";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        String noteId = intent.getStringExtra(EXTRA_NOTE_ID);
        NoteItem item = NoteStore.getById(ctx, noteId);
        if (item == null || item.isDeleted || item.isArchived || NoteItem.STATUS_DONE.equals(item.status)) {
            return;
        }
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Icon icon = Icon.createWithResource(ctx, R.drawable.ic_stat_hourflow);
        String title = NoteItem.priorityLabel(item.priority) + " Priority Task";
        String body = item.displayTitle();
        if (item.dueAtMs > 0L) body += " • Due " + NoteItem.formatShortDue(item.dueAtMs);

        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setAction(MainActivity.ACTION_OPEN_NOTE_ID);
        openIntent.putExtra(EXTRA_NOTE_ID, item.id);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentPi = PendingIntent.getActivity(
                ctx, item.reminderAlarmId + 1, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent doneIntent = new Intent(ctx, NotificationActionReceiver.class);
        doneIntent.setAction(NotificationActionReceiver.ACTION_TASK_DONE);
        doneIntent.putExtra(EXTRA_NOTE_ID, item.id);
        PendingIntent donePi = PendingIntent.getBroadcast(
                ctx, item.reminderAlarmId + 2, doneIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent snoozeIntent = new Intent(ctx, NotificationActionReceiver.class);
        snoozeIntent.setAction(NotificationActionReceiver.ACTION_TASK_SNOOZE_1H);
        snoozeIntent.putExtra(EXTRA_NOTE_ID, item.id);
        PendingIntent snoozePi = PendingIntent.getBroadcast(
                ctx, item.reminderAlarmId + 3, snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(ctx, TASK_CHANNEL_ID)
                : new Notification.Builder(ctx).setPriority(Notification.PRIORITY_HIGH);

        nb.setSmallIcon(R.drawable.ic_stat_hourflow)
                .setColor(NoteItem.priorityColor(item.priority))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(contentPi)
                .addAction(new Notification.Action.Builder(icon, "Mark Done", donePi).build())
                .addAction(new Notification.Action.Builder(icon, "Snooze 1h", snoozePi).build());

        try {
            nm.notify(item.reminderAlarmId, nb.build());
        } catch (Throwable ignored) {}

        AppConfig cfg = AppConfig.load(ctx);
        if (cfg.chimeEnabled || cfg.vibrateEnabled || cfg.ttsEnabled) {
            String spoken = cfg.ttsEnabled ? ("Task reminder: " + item.displayTitle()) : "";
            AnnouncementService.startSafely(ctx, spoken, System.currentTimeMillis(), false,
                    item.reminderAlarmId, true, title);
        }
    }

    public static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                TASK_CHANNEL_ID,
                "Task Follow-Up Reminders",
                NotificationManager.IMPORTANCE_HIGH
        );
        ch.setDescription("Standalone alarms for actionable tasks with Mark Done and Snooze actions.");
        ch.enableLights(true);
        ch.setLightColor(Color.parseColor("#FB7185"));
        ch.enableVibration(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }
}
